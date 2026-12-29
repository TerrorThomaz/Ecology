package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.mining.Miners;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;

/**
 * Puts villagers in small rooms at several depths of a natural world, to see what they dig up and whether they survive:
 * {@code ./gradlew :fabric:runBenchmark -Pbenchmark=miners -PbenchmarkDays=2}.
 */
public final class MinerBenchmark implements ModInitializer {
    private static final int DAY = 24_000;
    private static final int DAYS = Integer.getInteger("ecology.benchmark.days", 3);
    private static final int APART = 64;
    private static final int PER_DEPTH = 3;
    private static final int[] DEPTHS = {-54, -16, 16, 40};

    private final List<BlockPos> stations = new ArrayList<>();
    private final List<Villager> miners = new ArrayList<>();
    private int ticks = -200;

    @Override
    public void onInitialize() {
        if ("miners".equals(System.getProperty("ecology.benchmark"))) {
            ServerTickEvents.END_SERVER_TICK.register(this::tick);
        }
    }

    private void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ticks++;
        if (ticks == -199) {
            TestPlayer.join(level, "visitor", APART * 1.5, HerdBenchmark.ground(level, APART * 1.5, APART), APART);
        }
        if (ticks == 0) {
            for (int i = 0; i < DEPTHS.length * PER_DEPTH; i++) {
                settle(level, new BlockPos(APART * (i / PER_DEPTH), DEPTHS[i / PER_DEPTH], APART * (i % PER_DEPTH)));
            }
            server.tickRateManager().requestGameToSprint(DAYS * DAY + 1);
        }
        if (ticks > 0 && ticks % DAY == 0) {
            IntStream.range(0, miners.size()).forEach(i -> report(stations.get(i), miners.get(i)));
        }
        if (ticks == DAYS * DAY) {
            server.halt(false);
        }
    }

    /** A station in the middle of a room of five by five blocks. */
    private void settle(ServerLevel level, BlockPos station) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos room = station.offset(x, 0, z);
                level.setBlockAndUpdate(room.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(room, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(room.above(), Blocks.AIR.defaultBlockState());
            }
        }
        level.setBlockAndUpdate(station, Miners.STATION.defaultBlockState());
        level.setBlockAndUpdate(station.above(), Blocks.TORCH.defaultBlockState());
        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        villager.setPos(station.getX() + 1.5, station.getY(), station.getZ() + 0.5);
        level.addFreshEntity(villager);
        stations.add(station);
        miners.add(villager);
    }

    private void report(BlockPos station, Villager villager) {
        Stock stock = Miners.stock(villager);
        EcologyMod.LOGGER.info("[miners] day {}, height {}, {} {} at {}: {}", ticks / DAY, station.getY(),
                villager.isAlive() ? "alive" : "dead",
                villager.getVillagerData().profession().getRegisteredName(), villager.blockPosition().subtract(station).toShortString(),
                stock.save());
    }
}
