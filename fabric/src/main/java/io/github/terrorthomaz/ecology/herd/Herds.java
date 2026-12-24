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
import io.github.terrorthomaz.ecology.core.herd.Needs;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;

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
    private static final AttachmentType<Needs> NEEDS = AttachmentRegistry.createPersistent(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "needs"), NEEDS_CODEC);

    private final EcologySettings settings;
    private final HerdScheduler scheduler = new HerdScheduler(BUDGET_NANOS, System::nanoTime);
    private final Map<ServerLevel, LevelHerds> levels = new LinkedHashMap<>();
    private HerdScheduler.Report lastReport = new HerdScheduler.Report(0, 0, 0);
    private double averageNanos;

    private record LevelHerds(HerdWorld world, Map<PathfinderMob, HerdAnimal> animals) {
    }

    public Herds(EcologySettings settings) {
        this.settings = settings;
    }

    public void register() {
        ServerEntityEvents.ENTITY_LOAD.register(this::add);
        ServerEntityEvents.ENTITY_UNLOAD.register(this::remove);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> levels.clear());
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

    void charge(long nanos) {
        scheduler.charge(nanos);
    }

    private static Species speciesOf(Entity entity) {
        return switch (entity) {
            case Sheep sheep -> Species.SHEEP;
            case Cow cow -> Species.COW;
            case Pig pig -> Species.PIG;
            default -> null;
        };
    }

    private void add(Entity entity, ServerLevel level) {
        Species species = speciesOf(entity);
        if (species == null || !settings.isEnabled(Feature.HERDING, species)) {
            return;
        }
        PathfinderMob mob = (PathfinderMob) entity;
        LevelHerds herds = levels.computeIfAbsent(level, key -> new LevelHerds(
                new HerdWorld(new LevelLand(key), settings.isEnabled(Feature.NEEDS), key.getSeed()),
                new LinkedHashMap<>()));
        HerdAnimal animal = new HerdAnimal(mob.getId(), species, mob.getAttachedOrElse(NEEDS, Needs.START),
                mob.getX(), mob.getY(), mob.getZ());
        herds.animals.put(mob, animal);
        herds.world.add(animal, level.getServer().getTickCount());
        // Take the place of Minecraft's wandering, which comes after danger, breeding and food.
        int priority = mob.getGoalSelector().getAvailableGoals().stream()
                .filter(goal -> goal.getGoal() instanceof RandomStrollGoal)
                .mapToInt(WrappedGoal::getPriority).min().orElse(DEFAULT_PRIORITY);
        mob.getGoalSelector().removeAllGoals(goal ->
                goal instanceof RandomStrollGoal || goal instanceof HerdGoal || goal instanceof LeaveWaterGoal || goal instanceof EatBlockGoal);
        mob.getGoalSelector().addGoal(priority, new LeaveWaterGoal(mob, animal, this));
        mob.getGoalSelector().addGoal(priority, new HerdGoal(mob, animal, this));
    }

    private void remove(Entity entity, ServerLevel level) {
        LevelHerds herds = levels.get(level);
        HerdAnimal animal = herds == null ? null : herds.animals.remove(entity);
        if (animal != null) {
            herds.world.remove(animal);
        }
    }

    private void tick(MinecraftServer server) {
        long started = System.nanoTime();
        long now = server.getTickCount();
        if (now % HerdWorld.REFRESH_TICKS == 0) {
            levels.forEach((level, herds) -> refresh(level, herds, now));
        }
        lastReport = scheduler.tick(worlds(), now, started);
        averageNanos += (lastReport.nanos() - averageNanos) / 100;
    }

    private void refresh(ServerLevel level, LevelHerds herds, long now) {
        List<ServerPlayer> players = level.players();
        herds.animals.forEach((mob, animal) -> {
            double closest = Double.MAX_VALUE;
            for (ServerPlayer player : players) {
                closest = Math.min(closest, player.distanceToSqr(mob));
            }
            animal.moveTo(mob.getX(), mob.getY(), mob.getZ(), Math.sqrt(closest));
            animal.setSwimming(mob.isInWater());
            // Kept on the animal itself, so Minecraft saves it with the world.
            if (settings.isEnabled(Feature.NEEDS)) {
                mob.setAttached(NEEDS, animal.needs());
            }
        });
        herds.world.refresh(now);
    }
}
