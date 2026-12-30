package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.beekeeping.Beekeepers;
import io.github.terrorthomaz.ecology.core.beekeeping.BeeGoods;
import io.github.terrorthomaz.ecology.core.beekeeping.Larder;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Compares beekeepers with a redstone farm that empties a hive in the same tick that it is full:
 * {@code ./gradlew :fabric:runBenchmark -Pbenchmark=beekeepers -PbenchmarkDays=3}.
 */
public final class BeekeeperBenchmark implements ModInitializer {
    private static final int DAY = 24_000;
    private static final int DAYS = Integer.getInteger("ecology.benchmark.days", 3);
    /** Too far for bees and villagers to go from one place to the next. */
    private static final int APART = 96;
    private static final int BETWEEN_CUSTOMERS = 200;

    private static final class Farm {
        private final String name;
        private final List<BlockPos> hives = new ArrayList<>();
        /** Null at the redstone farm. */
        private Villager keeper;
        private int harvests;

        Farm(String name) {
            this.name = name;
        }
    }

    private final List<Farm> farms = new ArrayList<>();
    private int ticks = -200;

    @Override
    public void onInitialize() {
        if ("beekeepers".equals(System.getProperty("ecology.benchmark"))) {
            ServerTickEvents.END_SERVER_TICK.register(this::tick);
        }
    }

    private void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ticks++;
        if (ticks == -199) {
            server.setDifficulty(Difficulty.PEACEFUL, true);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            TestPlayer.join(level, "visitor", APART / 2.0, HerdBenchmark.ground(level, APART / 2.0, APART / 2.0), APART / 2.0);
        }
        if (ticks == 0) {
            build(level, new Farm("beekeeper, 1 hive"), 0, 0, 1, true);
            build(level, new Farm("beekeeper, 4 hives"), APART, 0, 4, true);
            build(level, new Farm("beekeeper, 8 hives"), 0, APART, 8, true);
            build(level, new Farm("redstone, 8 hives"), APART, APART, 8, false);
            server.tickRateManager().requestGameToSprint(DAYS * DAY + 1);
        }
        if (ticks > 0) {
            farms.forEach(farm -> collect(level, farm));
        }
        if (ticks > 0 && ticks % DAY == 0) {
            farms.forEach(farm -> EcologyMod.LOGGER.info("[beekeepers] day {}, {}: {} harvests, {}", ticks / DAY, farm.name,
                    farm.harvests, farm.keeper == null ? "no villager" : farm.keeper.isAlive()
                            ? farm.keeper.getVillagerData().profession().getRegisteredName() : "dead"));
        }
        if (ticks == DAYS * DAY) {
            server.halt(false);
        }
    }

    /** A row of hives with three bees each and a strip of flowers in front, and a master beekeeper behind it. */
    private void build(ServerLevel level, Farm farm, int x, int z, int hives, boolean hasKeeper) {
        BlockPos corner = BlockPos.containing(x, HerdBenchmark.ground(level, x, z), z);
        BlockState hive = Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING, Direction.SOUTH);
        for (int i = 0; i < hives; i++) {
            BlockPos pos = corner.offset(i * 2, 0, 0);
            level.setBlockAndUpdate(pos, hive);
            for (int bee = 0; bee < 3; bee++) {
                ((BeehiveBlockEntity) level.getBlockEntity(pos)).storeBee(BeehiveBlockEntity.Occupant.create(0));
            }
            farm.hives.add(pos);
        }
        BlockPos.betweenClosedStream(corner.offset(0, 0, 4), corner.offset(hives * 2, 0, 7))
                .forEach(pos -> level.setBlockAndUpdate(pos, Blocks.POPPY.defaultBlockState()));
        if (hasKeeper) {
            level.setBlockAndUpdate(corner.offset(hives, 0, -4), Beekeepers.STATION.defaultBlockState());
            farm.keeper = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
            farm.keeper.setPos(corner.getX() + hives + 0.5, corner.getY(), corner.getZ() - 2.5);
            farm.keeper.setVillagerData(farm.keeper.getVillagerData().withLevel(5));
            level.addFreshEntity(farm.keeper);
        }
        farms.add(farm);
    }

    private void collect(ServerLevel level, Farm farm) {
        if (farm.keeper == null) {
            for (BlockPos pos : farm.hives) {
                BlockState hive = level.getBlockState(pos);
                if (hive.getValue(BeehiveBlock.HONEY_LEVEL) == BeehiveBlock.MAX_HONEY_LEVELS) {
                    level.setBlockAndUpdate(pos, hive.setValue(BeehiveBlock.HONEY_LEVEL, 0));
                    farm.harvests++;
                }
            }
        } else if (ticks % BETWEEN_CUSTOMERS == 0) {
            // Customers buy everything, so that a full larder never stops the work.
            Larder larder = Beekeepers.larder(farm.keeper);
            for (BeeGoods goods : BeeGoods.values()) {
                int sales = larder.sales(goods);
                IntStream.range(0, sales).forEach(sale -> larder.sold(goods));
                farm.harvests += sales;
            }
        }
    }
}
