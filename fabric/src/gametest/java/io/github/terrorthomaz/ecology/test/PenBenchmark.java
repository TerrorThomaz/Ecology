package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Leaves animals alone in fenced fields of 10 by 10 blocks to see how many a field can feed:
 * {@code ./gradlew :fabric:runBenchmark -Pbenchmark=pens}.
 */
public final class PenBenchmark implements ModInitializer {
    private static final int SIZE = 10;
    /** Where the animals without a fence around them are tied. */
    private static final int POST = 3;
    private static final int APART = 40;
    private static final int DAY = 24_000;
    private static final int DAYS = 6;

    private record Kind(EntityType<? extends Mob> type, int animals, boolean water, boolean tied) {
        Kind(EntityType<? extends Mob> type, int animals, boolean water) {
            this(type, animals, water, false);
        }
    }

    private static final List<Kind> KINDS = List.of(
            new Kind(EntityTypes.SHEEP, 4, true), new Kind(EntityTypes.SHEEP, 8, true),
            new Kind(EntityTypes.SHEEP, 16, true), new Kind(EntityTypes.COW, 8, true),
            new Kind(EntityTypes.PIG, 8, true), new Kind(EntityTypes.SHEEP, 4, false),
            new Kind(EntityTypes.SHEEP, 1, true, true), new Kind(EntityTypes.COW, 1, true, true));

    private final List<List<Mob>> pens = new ArrayList<>();
    private int ticks = -200;

    @Override
    public void onInitialize() {
        if ("pens".equals(System.getProperty("ecology.benchmark"))) {
            ServerTickEvents.END_SERVER_TICK.register(this::tick);
        }
    }

    private static BlockPos corner(ServerLevel level, int pen) {
        BlockPos column = new BlockPos(APART * (pen % 3), 0, APART * (pen / 3));
        return column.atY((int) HerdBenchmark.ground(level, column.getX() - 3, column.getZ() - 3));
    }

    private void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ticks++;
        if (ticks == -199) {
            server.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            TestPlayer.join(level, "farmer", APART, HerdBenchmark.ground(level, APART, 25), 25);
            for (int pen = 0; pen < KINDS.size(); pen++) {
                build(level, corner(level, pen), KINDS.get(pen));
            }
        }
        if (ticks == 0) {
            for (int pen = 0; pen < KINDS.size(); pen++) {
                pens.add(populate(level, corner(level, pen), KINDS.get(pen)));
            }
            server.tickRateManager().requestGameToSprint(DAYS * DAY + 1);
        }
        if (ticks > 0 && ticks % DAY == 0) {
            for (int pen = 0; pen < KINDS.size(); pen++) {
                report(level, corner(level, pen), KINDS.get(pen), pens.get(pen));
            }
        }
        if (ticks == DAYS * DAY) {
            server.halt(false);
        }
    }

    private static void build(ServerLevel level, BlockPos corner, Kind kind) {
        for (int x = -1; x <= SIZE; x++) {
            for (int z = -1; z <= SIZE; z++) {
                if (!kind.tied && (x == -1 || z == -1 || x == SIZE || z == SIZE)) {
                    level.setBlockAndUpdate(corner.offset(x, 0, z), Blocks.OAK_FENCE.defaultBlockState());
                }
            }
        }
        if (kind.tied) {
            level.setBlockAndUpdate(corner.offset(POST, 0, POST), Blocks.OAK_FENCE.defaultBlockState());
        }
        if (kind.water) {
            level.setBlockAndUpdate(corner.offset(SIZE / 2, -1, SIZE / 2), Blocks.WATER.defaultBlockState());
        }
    }

    private static List<Mob> populate(ServerLevel level, BlockPos corner, Kind kind) {
        List<Mob> animals = new ArrayList<>();
        for (int i = 0; i < kind.animals; i++) {
            Mob mob = kind.type.create(level, EntitySpawnReason.COMMAND);
            mob.setPos(corner.getX() + 1.5 + i % 4 * 2, corner.getY(), corner.getZ() + 1.5 + i / 4 * 2);
            mob.setPersistenceRequired();
            level.addFreshEntity(mob);
            if (kind.tied) {
                mob.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(level, corner.offset(POST, 0, POST)), true);
            }
            animals.add(mob);
        }
        return animals;
    }

    private void report(ServerLevel level, BlockPos corner, Kind kind, List<Mob> animals) {
        int grass = 0;
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                grass += level.getBlockState(corner.offset(x, -1, z)).is(Blocks.GRASS_BLOCK) ? 1 : 0;
            }
        }
        List<Mob> alive = animals.stream().filter(Entity::isAlive).toList();
        List<HerdAnimal> views = alive.stream().map(EcologyMod.herds()::find).toList();
        EcologyMod.LOGGER.info(String.format(Locale.ROOT,
                "[pens] day %d, %d %s%s, %s: %d alive, average health %.1f, hunger %.2f, thirst %.2f, %d blocks of grass",
                ticks / DAY, kind.animals, kind.type.toShortString(), kind.tied ? " on a leash" : "", kind.water ? "water" : "no water", alive.size(),
                alive.stream().mapToDouble(Mob::getHealth).average().orElse(0),
                views.stream().mapToDouble(animal -> animal.needs().hunger()).average().orElse(0),
                views.stream().mapToDouble(animal -> animal.needs().thirst()).average().orElse(0), grass));
    }
}
