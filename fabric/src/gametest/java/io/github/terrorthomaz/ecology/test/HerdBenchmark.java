package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Herd;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.HerdWorld;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Measures how herds scale on a real server: {@code ./gradlew :fabric:runBenchmark}.
 *
 * <p>Crowding (more animals in one place) and spreading out (more places) are measured apart.
 * {@code -Decology.benchmark=soak} follows a herd of each species for three in-game days instead,
 * or for as many as {@code -PbenchmarkDays} says. {@code dry} does the same far away from any water.
 */
public final class HerdBenchmark implements ModInitializer {
    private static final int SETTLE_TICKS = 400;
    private static final int MEASURE_TICKS = 1_200;
    private static final int APART = 4_000;

    private record Scenario(String name, int players, boolean apart, int animals) {
    }

    private static final List<Scenario> SCENARIOS = List.of(
            // The first round only warms up Java, and its result is thrown away.
            new Scenario("warm-up", 1, false, 200),
            new Scenario("crowding", 1, false, 50),
            new Scenario("crowding", 1, false, 200),
            new Scenario("crowding", 1, false, 800),
            new Scenario("together", 4, false, 200),
            new Scenario("spread out", 4, true, 200),
            new Scenario("worst case", 4, true, 800),
            new Scenario("with wolves", 4, true, 800));

    private final List<Entity> animals = new ArrayList<>();
    private final List<ServerPlayer> players = new ArrayList<>();
    /** Starts the animals where they cannot see any water. */
    private boolean dry;
    private int scenario = -1;
    private int ticks;
    private boolean loading;
    private long tickStarted;
    private long serverNanos;
    private long ecologyNanos;
    private long worstEcologyNanos;
    private long decisions;
    private int overBudget;

    @Override
    public void onInitialize() {
        String mode = System.getProperty("ecology.benchmark");
        if (mode == null || Set.of("farms", "pens", "miners", "beekeepers").contains(mode)) {
            return;
        }
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> say("%d,%s died: %s%s at %s".formatted(
                ticks, entity.getType().toShortString(), source.getMsgId(),
                source.getEntity() == null ? "" : " by " + source.getEntity().getType().toShortString(), entity.blockPosition().toShortString())));
        ServerTickEvents.START_SERVER_TICK.register(server -> tickStarted = System.nanoTime());
        dry = mode.equals("dry");
        ServerTickEvents.END_SERVER_TICK.register(dry || mode.equals("soak") ? this::soak : this::scale);
    }

    private void scale(MinecraftServer server) {
        long serverTick = System.nanoTime() - tickStarted;
        if (scenario < 0) {
            prepare(server);
            next(server);
            return;
        }
        if (loading) {
            if (!areasLoaded(server.overworld())) {
                return;
            }
            loading = false;
            populate(server);
            return;
        }
        ticks++;
        if (ticks > SETTLE_TICKS) {
            var report = EcologyMod.herds().lastReport();
            serverNanos += serverTick;
            ecologyNanos += report.nanos();
            worstEcologyNanos = Math.max(worstEcologyNanos, report.nanos());
            decisions += report.decisions();
            overBudget += report.waiting() > 0 ? 1 : 0;
        }
        if (ticks == SETTLE_TICKS + MEASURE_TICKS) {
            report();
            next(server);
        }
    }

    private void prepare(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.ADVANCE_TIME, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set day");
        say("scenario,players,animals,ecology ms avg,ecology ms worst,server ms avg,turns per tick,ticks over budget,memory MB");
    }

    private void next(MinecraftServer server) {
        animals.forEach(Entity::discard);
        animals.clear();
        players.forEach(player -> server.getPlayerList().remove(player));
        players.clear();
        scenario++;
        if (scenario == SCENARIOS.size()) {
            server.halt(false);
            return;
        }
        ticks = 0;
        serverNanos = ecologyNanos = worstEcologyNanos = decisions = overBudget = 0;

        Scenario now = SCENARIOS.get(scenario);
        ServerLevel level = server.overworld();
        // Fresh grass for every round.
        int home = 1_000 * scenario;
        for (int i = 0; i < now.players; i++) {
            int x = home + (now.apart ? APART * i : 4 * i);
            players.add(TestPlayer.join(level, "player" + i, x, ground(level, x, 0), 0));
        }
        loading = true;
    }

    /** Animals that arrive before their chunks are active would be unloaded again straight away. */
    private boolean areasLoaded(ServerLevel level) {
        for (ServerPlayer player : players) {
            for (int dx = -64; dx <= 64; dx += 16) {
                for (int dz = -64; dz <= 64; dz += 16) {
                    if (!level.isPositionEntityTicking(player.blockPosition().offset(dx, 0, dz))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void populate(MinecraftServer server) {
        Scenario now = SCENARIOS.get(scenario);
        SplittableRandom random = new SplittableRandom(scenario);
        int groups = now.apart ? now.players : 1;
        for (ServerPlayer player : players.subList(0, groups)) {
            spawn(server.overworld(), EntityTypes.SHEEP, random, now.animals / groups, player.getBlockX(), player.getBlockZ());
            if (now.name.equals("with wolves")) {
                int first = animals.size();
                spawn(server.overworld(), EntityTypes.WOLF, random, 6, player.getBlockX(), player.getBlockZ());
                animals.subList(first, animals.size()).forEach(wolf -> EcologyMod.herds().setNeeds(wolf, new Needs(0.9F, 0, 0)));
            }
        }
        server.tickRateManager().requestGameToSprint(SETTLE_TICKS + MEASURE_TICKS + 1);
    }

    /** Puts herds of ten within 40 blocks of a player. */
    private void spawn(ServerLevel level, EntityType<? extends Mob> type, SplittableRandom random, int count, int x, int z) {
        double herdX = 0;
        double herdZ = 0;
        for (int i = 0; i < count; i++) {
            if (i % 10 == 0) {
                herdX = x + random.nextDouble(-40, 40);
                herdZ = z + random.nextDouble(-40, 40);
            }
            Mob animal = type.create(level, EntitySpawnReason.COMMAND);
            // Not in a tree or on a rock, where an animal would be stuck from the start.
            for (int attempt = 0; attempt < 50; attempt++) {
                double sx = herdX + random.nextDouble(-5, 5);
                double sz = herdZ + random.nextDouble(-5, 5);
                animal.setPos(sx, ground(level, sx, sz), sz);
                if (isGrass(level, sx, sz) && level.noCollision(animal)) {
                    break;
                }
            }
            animal.setPersistenceRequired();
            level.addFreshEntity(animal);
            animals.add(animal);
        }
    }

    static boolean isGrass(ServerLevel level, double x, double z) {
        return level.getBlockState(BlockPos.containing(x, ground(level, x, z) - 1, z)).is(Blocks.GRASS_BLOCK);
    }

    /** The first place around the start where sheep, cows and pigs would also appear by themselves. */
    private static BlockPos findMeadow(ServerLevel level, BlockPos start, boolean dry) {
        for (int i = 0; i < (dry ? 4_000 : 400); i++) {
            double distance = 32 * Math.sqrt(i);
            BlockPos place = start.offset((int) (distance * Math.cos(i * 2.399963)), 0,
                    (int) (distance * Math.sin(i * 2.399963)));
            if (dry && !isDry(level, place)) {
                continue;
            }
            int grass = 0;
            for (int dx = -40; dx <= 40; dx += 10) {
                for (int dz = -40; dz <= 40; dz += 10) {
                    grass += isGrass(level, place.getX() + dx, place.getZ() + dz) ? 1 : 0;
                }
            }
            if (grass > 48) {
                return place;
            }
        }
        throw new IllegalStateException("No meadow near the start of this world. Try another -PbenchmarkSeed.");
    }

    /** Whether the map shows no water nearby, and the blocks show none either. */
    private static boolean isDry(ServerLevel level, BlockPos place) {
        for (int dx = -160; dx <= 160; dx += 16) {
            for (int dz = -160; dz <= 160; dz += 16) {
                if (level.getUncachedBiome((place.getX() + dx) >> 2, level.getSeaLevel() >> 2, (place.getZ() + dz) >> 2)
                        .is(BiomeTags.WATER_ON_MAP_OUTLINES)) {
                    return false;
                }
            }
        }
        for (int dx = -140; dx <= 140; dx += 5) {
            for (int dz = -140; dz <= 140; dz += 5) {
                BlockPos column = place.offset(dx, 0, dz);
                double top = ground(level, column.getX(), column.getZ()) - 1;
                if (!level.getFluidState(column.atY((int) top)).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    static double ground(ServerLevel level, double x, double z) {
        BlockPos column = BlockPos.containing(x, 0, z);
        level.getChunk(column);
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).getY();
    }

    private void report() {
        Scenario now = SCENARIOS.get(scenario);
        System.gc();
        long memory = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024);
        long alive = animals.stream().filter(Entity::isAlive).count();
        say(String.format(Locale.ROOT, "%s,%d,%d,%.2f,%.2f,%.2f,%.1f,%d,%d", now.name, now.players, alive,
                ecologyNanos / 1e6 / MEASURE_TICKS, worstEcologyNanos / 1e6, serverNanos / 1e6 / MEASURE_TICKS,
                (double) decisions / MEASURE_TICKS, overBudget, memory));
    }

    private static final int DAYS = Integer.getInteger("ecology.benchmark.days", 3);
    private static final int DAY = 24_000;

    private void soak(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (scenario < 0) {
            scenario = 0;
            server.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set day");
            BlockPos start = findMeadow(level, level.getRespawnData().pos(), dry);
            int x = start.getX();
            int z = start.getZ();
            // One player per species, because their herds go their own way.
            for (Species species : Species.values()) {
                players.add(TestPlayer.join(level, species.key() + "herder", x, ground(level, x, z), z));
            }
            loading = true;
            return;
        }
        if (loading) {
            if (!areasLoaded(level)) {
                return;
            }
            loading = false;
            int x = players.getFirst().getBlockX();
            int z = players.getFirst().getBlockZ();
            SplittableRandom random = new SplittableRandom(5);
            spawn(level, EntityTypes.SHEEP, random, 20, x, z);
            spawn(level, EntityTypes.COW, random, 10, x, z);
            spawn(level, EntityTypes.PIG, random, 6, x, z);
            spawn(level, EntityTypes.WOLF, random, 4, x + 50, z);
            server.tickRateManager().requestGameToSprint(DAYS * DAY + 1);
            say("tick,species,alive,herds,largest herd,activity,x,z,nearest water,hunger,thirst,highest thirst,tiredness");
            return;
        }
        ticks++;
        worstEcologyNanos = Math.max(worstEcologyNanos, EcologyMod.herds().lastReport().nanos());
        if (ticks % 6_000 == 0) {
            sumUp(EcologyMod.herds().worlds().iterator().next());
        }
        if (ticks % 1_000 == 0) {
            HerdWorld world = EcologyMod.herds().worlds().iterator().next();
            for (Species species : Species.values()) {
                follow(level, world, species);
            }
        }
        if (ticks == DAYS * DAY) {
            server.halt(false);
        }
    }

    private void sumUp(HerdWorld world) {
        for (Species species : Species.values()) {
            List<HerdAnimal> all = world.animals().stream().filter(animal -> animal.species() == species).toList();
            say(String.format(Locale.ROOT, "SUMMARY %d %s loaded %d hungry %d thirsty %d worst ms %.1f ms %.2f", ticks, species.key(), all.size(),
                    all.stream().filter(animal -> animal.needs().hunger() > 0.9F).count(),
                    all.stream().filter(animal -> animal.needs().thirst() > 0.9F).count(), worstEcologyNanos / 1e6,
                    EcologyMod.herds().averageMillis()));
        }
        worstEcologyNanos = 0;
        if (EcologyMod.livingLand() != null) {
            say("LAND " + ticks + " " + EcologyMod.livingLand().summary(players.getFirst().level()));
        }
    }

    private void follow(ServerLevel level, HerdWorld world, Species species) {
        List<HerdAnimal> all = world.animals().stream().filter(animal -> animal.species() == species).toList();
        List<Herd> herds = world.herds().stream().filter(herd -> herd.species() == species).toList();
        if (herds.isEmpty()) {
            say(ticks + "," + species.key() + ",0");
            return;
        }
        Herd herd = herds.stream().max(Comparator.comparingInt(Herd::size)).orElseThrow();
        say(String.format(Locale.ROOT, "%d,%s,%d,%d,%d,%s,%.0f,%.0f,%d,%.2f,%.2f,%.2f,%.2f", ticks, species.key(),
                all.size(), herds.size(), herd.size(), herd.activity(), herd.x(), herd.z(), waterDistance(level, herd),
                herd.hunger(), herd.thirst(),
                all.stream().mapToDouble(animal -> animal.needs().thirst()).max().orElse(0), herd.tiredness()));
        // Follow the herd like a player would, so its chunks stay loaded.
        TestPlayer.move(players.get(species.ordinal()), herd.x(), ground(level, herd.x(), herd.z()), herd.z());
    }

    /** Looks at every column, unlike the mod, to tell a dry area from a search that misses water. */
    private static int waterDistance(ServerLevel level, Herd herd) {
        double closest = 999;
        for (int dx = -128; dx <= 128; dx++) {
            for (int dz = -128; dz <= 128; dz++) {
                BlockPos column = BlockPos.containing(herd.x() + dx, 0, herd.z() + dz);
                if (Math.hypot(dx, dz) < closest && level.isLoaded(column) && level.getFluidState(
                        level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below()).isSource()) {
                    closest = Math.hypot(dx, dz);
                }
            }
        }
        return (int) closest;
    }

    private static void say(String line) {
        EcologyMod.LOGGER.info("[benchmark] {}", line);
    }
}
