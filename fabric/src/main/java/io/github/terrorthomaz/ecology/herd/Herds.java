package io.github.terrorthomaz.ecology.herd;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.EcologySettings;
import io.github.terrorthomaz.ecology.core.Feature;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.HerdScheduler;
import io.github.terrorthomaz.ecology.core.herd.HerdWorld;
import io.github.terrorthomaz.ecology.core.herd.KnownWaters;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import io.github.terrorthomaz.ecology.core.herd.Pet;
import io.github.terrorthomaz.ecology.core.herd.Populations;
import io.github.terrorthomaz.ecology.core.herd.Populations.RegionKey;
import io.github.terrorthomaz.ecology.land.LivingLand;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.Level;

/** Connects real animals to the herd rules in the core. */
public final class Herds {
    /** A tenth of a game tick, shared by every herd on the server. */
    private static final long BUDGET_NANOS = 5_000_000;
    /** Used when an animal has no wandering of its own to replace. */
    private static final int DEFAULT_PRIORITY = 6;

    private static final Codec<Needs> NEEDS_CODEC = RecordCodecBuilder.create(needs -> needs.group(
            Codec.FLOAT.fieldOf("hunger").forGetter(Needs::hunger),
            Codec.FLOAT.fieldOf("thirst").forGetter(Needs::thirst),
            Codec.FLOAT.fieldOf("tiredness").forGetter(Needs::tiredness)
    ).apply(needs, Needs::new));
    static final AttachmentType<Needs> NEEDS = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "needs"), NEEDS_CODEC);

    /**
     * Where an animal is counted, and when it can have young again. The dimension is missing in worlds from
     * before 0.8.2.
     */
    private record Life(Optional<RegionKey> region, Optional<ResourceKey<Level>> dimension, long noYoungUntil) {
        static final Life NEW = new Life(Optional.empty(), Optional.empty(), 0);

        /** Every dimension counts for itself, so an animal that came through a portal is not counted here yet. */
        RegionKey regionIn(ServerLevel level) {
            return dimension.isEmpty() || dimension.get().equals(level.dimension()) ? region.orElse(null) : null;
        }
    }

    private static final Codec<RegionKey> REGION_CODEC = RecordCodecBuilder.create(region -> region.group(
            Codec.INT.fieldOf("x").forGetter(RegionKey::x),
            Codec.INT.fieldOf("z").forGetter(RegionKey::z)
    ).apply(region, RegionKey::new));
    private static final Codec<Life> LIFE_CODEC = RecordCodecBuilder.create(life -> life.group(
            REGION_CODEC.optionalFieldOf("region").forGetter(Life::region),
            Level.RESOURCE_KEY_CODEC.optionalFieldOf("dimension").forGetter(Life::dimension),
            Codec.LONG.fieldOf("no_young_until").forGetter(Life::noYoungUntil)
    ).apply(life, Life::new));
    private static final AttachmentType<Life> LIFE = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "life"), LIFE_CODEC);

    private final EcologySettings settings;
    /** Null when it is switched off. */
    private final LivingLand livingLand;
    private final HerdScheduler scheduler = new HerdScheduler(BUDGET_NANOS, System::nanoTime);
    private final Pets pets = new Pets();
    private final Map<ServerLevel, LevelHerds> levels = new LinkedHashMap<>();
    private HerdScheduler.Report lastReport = new HerdScheduler.Report(0, 0, 0);
    private double averageNanos;

    /** The populations are null when they are switched off. */
    private record LevelHerds(HerdWorld world, LevelLand land, Map<PathfinderMob, HerdAnimal> animals, SavedPopulations populations) {
    }

    public Herds(EcologySettings settings, LivingLand livingLand) {
        this.settings = settings;
        this.livingLand = livingLand;
    }

    public void register() {
        ServerEntityEvents.ENTITY_LOAD.register(this::add);
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            Entity.RemovalReason reason = entity.getRemovalReason();
            // Going to another dimension is for good too, as far as this one is concerned.
            remove(entity, level, reason != null && !reason.shouldSave());
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register(
                (victim, source, dealt, taken, blocked) -> hurt(victim, source));
        ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
            // The first hit can also be the last.
            hurt(victim, source);
            died(victim, source);
            HerdAnimal animal = find(victim);
            if (animal != null && source.is(DamageTypes.DROWN)) {
                levels.get(victim.level()).world.drowned(animal);
            }
            // Minecraft keeps the body for a moment, but the others are done with it.
            if (victim.level() instanceof ServerLevel level) {
                remove(victim, level, true);
            }
        });
        if (settings.isEnabled(Feature.NEEDS)) {
            if (settings.isEnabled(Feature.PET_NEEDS)) {
                pets.register();
            }
            new HandFeeding(this).register();
        }
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> levels.clear());
    }

    /** The tamed wolves. Empty when their needs are switched off. */
    public Pets pets() {
        return pets;
    }

    public HerdScheduler.Report lastReport() {
        return lastReport;
    }

    /** The average time per tick over roughly the last hundred ticks. */
    public double averageMillis() {
        return averageNanos / 1_000_000;
    }

    public Collection<HerdWorld> worlds() {
        return levels.values().stream().map(LevelHerds::world).toList();
    }

    /** The herds of one dimension, or null when it has none. */
    HerdWorld world(ServerLevel level) {
        LevelHerds herds = levels.get(level);
        return herds == null ? null : herds.world;
    }

    /** The core's view of a real animal, or null when the ecology does not control it. */
    public HerdAnimal find(Entity entity) {
        LevelHerds herds = entity.level() instanceof ServerLevel level ? levels.get(level) : null;
        return herds == null ? null : herds.animals.get(entity);
    }

    /** Changes what an animal lacks, because it was fed or for tests. */
    public void setNeeds(Entity entity, Needs needs) {
        Pet pet = pets.find(entity);
        if (pet != null) {
            pet.setNeeds(needs);
        } else {
            find(entity).setNeeds(needs);
        }
    }

    /** An animal ate what it found, which also changes the land. */
    void finishedMeal(Mob mob, HerdAnimal animal) {
        animal.finishedMeal();
        if (livingLand != null) {
            livingLand.ate(mob, animal.species() != Species.PIG);
        }
    }

    void charge(long nanos) {
        scheduler.charge(nanos);
    }

    private static Species speciesOf(Entity entity) {
        return switch (entity) {
            case Sheep sheep -> Species.SHEEP;
            case Cow cow -> Species.COW;
            case Pig pig -> Species.PIG;
            case Wolf wolf when !wolf.isTame() -> Species.WOLF;
            default -> null;
        };
    }

    private void add(Entity entity, ServerLevel level) {
        Species species = speciesOf(entity);
        if (species == null || !settings.isEnabled(Feature.HERDING, species)) {
            return;
        }
        // A corpse that comes back with its chunk is not part of a herd.
        if (((LivingEntity) entity).isDeadOrDying()) {
            return;
        }
        // Without hunger wolves have no reason to hunt, so then they stay as Minecraft made them.
        if (species.isPredator() && !(settings.isEnabled(Feature.FOOD_CHAIN, species) && settings.isEnabled(Feature.NEEDS))) {
            return;
        }
        PathfinderMob mob = (PathfinderMob) entity;
        LevelHerds herds = levels.computeIfAbsent(level, this::create);
        HerdAnimal animal = new HerdAnimal(mob.getId(), species, mob.getAttachedOrElse(NEEDS, Needs.START),
                mob.getX(), mob.getY(), mob.getZ());
        Life life = mob.getAttachedOrElse(LIFE, Life.NEW);
        animal.restore(life.regionIn(level), life.noYoungUntil);
        herds.animals.put(mob, animal);
        herds.world.add(animal, level.getServer().getTickCount());
        // Take the place of Minecraft's wandering, which comes after danger, breeding and food.
        int priority = mob.getGoalSelector().getAvailableGoals().stream()
                .filter(goal -> goal.getGoal() instanceof RandomStrollGoal)
                .mapToInt(WrappedGoal::getPriority).min().orElse(DEFAULT_PRIORITY);
        mob.getGoalSelector().removeAllGoals(goal ->
                goal instanceof RandomStrollGoal || goal instanceof HerdGoal || goal instanceof LeaveWaterGoal
                        || goal instanceof TiedGoal || goal instanceof EatBlockGoal);
        LeaveWaterGoal leavingWater = new LeaveWaterGoal(mob, animal, this);
        mob.getGoalSelector().addGoal(priority, leavingWater);
        mob.getGoalSelector().addGoal(priority, new HerdGoal(mob, animal, this, leavingWater));
        if (!species.isPredator() && settings.isEnabled(Feature.NEEDS)) {
            mob.getGoalSelector().addGoal(priority, new TiedGoal(mob, animal, this, herds.land));
        }
        if (mob instanceof Wolf wolf) {
            WildWolves.takeOver(wolf, animal);
        }
    }

    private LevelHerds create(ServerLevel level) {
        boolean needs = settings.isEnabled(Feature.NEEDS);
        SavedPopulations saved = needs && settings.isEnabled(Feature.POPULATIONS) ? SavedPopulations.of(level) : null;
        LevelLand land = new LevelLand(level, livingLand != null);
        HerdWorld world = new HerdWorld(land, needs, level.getSeed(),
                saved == null ? null : saved.populations(),
                saved == null ? new KnownWaters(List.of()) : saved.waters());
        return new LevelHerds(world, land, new LinkedHashMap<>(), saved);
    }

    /** The counts of one dimension, or null when they are off or there have been no animals yet. */
    public Populations populations(ServerLevel level) {
        LevelHerds herds = levels.get(level);
        return herds == null || herds.populations == null ? null : herds.populations.populations();
    }

    private void hurt(LivingEntity victim, DamageSource source) {
        HerdAnimal animal = find(victim);
        Entity attacker = source.getEntity();
        if (animal == null || attacker == null || attacker == victim
                || !settings.isEnabled(Feature.FOOD_CHAIN, animal.species())) {
            return;
        }
        levels.get(victim.level()).world.frighten(animal, attacker.getX(), attacker.getZ(), find(attacker),
                victim.level().getServer().getTickCount());
    }

    private void died(LivingEntity victim, DamageSource source) {
        HerdAnimal hunter = source.getEntity() == null ? null : find(source.getEntity());
        if (hunter == null) {
            return;
        }
        HerdWorld world = levels.get(victim.level()).world;
        HerdAnimal prey = find(victim);
        if (prey != null) {
            world.killed(hunter, prey);
        } else if (WildWolves.isSmallPrey(victim)) {
            world.killed(hunter, WildWolves.SNACK);
        }
    }

    /** Whether a player can feed this kind of animal, in the game window as well. */
    static boolean isGrazer(Entity entity) {
        Species species = speciesOf(entity);
        return species != null && !species.isPredator();
    }

    private static boolean isWild(Entity entity) {
        return !entity.hasCustomName() && !(entity instanceof Mob mob && (mob.isLeashed() || mob.isSaddled()));
    }

    private void remove(Entity entity, ServerLevel level, boolean forGood) {
        LevelHerds herds = levels.get(level);
        HerdAnimal animal = herds == null ? null : herds.animals.remove(entity);
        if (animal != null && forGood) {
            herds.world.died(animal);
        } else if (animal != null) {
            herds.world.remove(animal);
        }
    }

    private void tick(MinecraftServer server) {
        long started = System.nanoTime();
        long now = server.getTickCount();
        if (now % HerdWorld.REFRESH_TICKS == 0) {
            levels.forEach((level, herds) -> refresh(level, herds, now));
        }
        if (livingLand != null) {
            server.getAllLevels().forEach(livingLand::tick);
        }
        lastReport = scheduler.tick(worlds(), now, started);
        levels.forEach((level, herds) -> LifeEvents.carryOut(level, herds.world.takeLifeEvents()));
        averageNanos += (lastReport.nanos() - averageNanos) / 100;
    }

    private void refresh(ServerLevel level, LevelHerds herds, long now) {
        List<Wolf> tamed = herds.animals.keySet().stream()
                .filter(mob -> mob instanceof Wolf wolf && wolf.isTame()).map(Wolf.class::cast).toList();
        for (Wolf wolf : tamed) {
            remove(wolf, level, true);
            wolf.removeAttached(LIFE);
            wolf.getGoalSelector().removeAllGoals(goal -> goal instanceof HerdGoal || goal instanceof LeaveWaterGoal);
            WildWolves.release(wolf);
        }
        List<ServerPlayer> players = level.players();
        herds.animals.forEach((mob, animal) -> {
            double closest = Double.MAX_VALUE;
            for (ServerPlayer player : players) {
                closest = Math.min(closest, player.distanceToSqr(mob));
            }
            boolean onNewBlock = Math.floor(mob.getX()) != Math.floor(animal.x()) || Math.floor(mob.getZ()) != Math.floor(animal.z());
            if (livingLand != null && onNewBlock && animal.wearsTrail()) {
                livingLand.step(mob);
            }
            animal.moveTo(mob.getX(), mob.getY(), mob.getZ(), Math.sqrt(closest));
            animal.setSwimming(mob.isInWater());
            animal.setYoung(mob.isBaby());
            animal.setWeak(mob.getHealth() < mob.getMaxHealth() / 2);
            animal.setMarked(!isWild(mob));
            animal.setMayBeHunted(settings.isEnabled(Feature.FOOD_CHAIN, animal.species()));
            if (mob instanceof Wolf wolf) {
                WildWolves.updateTarget(wolf, animal, this);
            }
            // Kept on the animal itself, so Minecraft saves it with the world.
            if (settings.isEnabled(Feature.NEEDS)) {
                mob.setAttached(NEEDS, animal.needs());
            }
            if (herds.populations != null) {
                mob.setAttached(LIFE, new Life(Optional.ofNullable(animal.region()),
                        Optional.of(level.dimension()), animal.noYoungUntil()));
            }
        });
        if (herds.populations != null) {
            herds.populations.populations().setTime(level.getGameTime());
            herds.populations.setDirty();
        }
        herds.world.refresh(now);
    }
}
