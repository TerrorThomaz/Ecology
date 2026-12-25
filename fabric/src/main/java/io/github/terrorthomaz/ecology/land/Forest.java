package io.github.terrorthomaz.ecology.land;

import io.github.terrorthomaz.ecology.core.land.RegionBudget;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Lets grown trees drop a seed now and then. Minecraft does the growing. */
final class Forest {
    /** Trees that need four saplings to grow are left out. */
    private static final Map<Block, Block> SEEDS = Map.ofEntries(
            Map.entry(Blocks.OAK_LEAVES, Blocks.OAK_SAPLING), Map.entry(Blocks.SPRUCE_LEAVES, Blocks.SPRUCE_SAPLING),
            Map.entry(Blocks.BIRCH_LEAVES, Blocks.BIRCH_SAPLING), Map.entry(Blocks.JUNGLE_LEAVES, Blocks.JUNGLE_SAPLING),
            Map.entry(Blocks.ACACIA_LEAVES, Blocks.ACACIA_SAPLING), Map.entry(Blocks.CHERRY_LEAVES, Blocks.CHERRY_SAPLING),
            Map.entry(Blocks.RED_POPLAR_LEAVES, Blocks.POPLAR_SAPLING),
            Map.entry(Blocks.ORANGE_POPLAR_LEAVES, Blocks.POPLAR_SAPLING),
            Map.entry(Blocks.YELLOW_POPLAR_LEAVES, Blocks.POPLAR_SAPLING));
    private static final int AROUND_PLAYER = 96;
    private static final int NEAREST = 4;
    private static final int FARTHEST = 10;
    /** Room for the crown. */
    private static final int ROOM = 3;
    /** A tree may not grow into a house, so it keeps this much distance from anything built. */
    static final int FROM_BUILDINGS = 7;
    static final int TREE_HEIGHT = 12;

    private final RegionBudget budget;

    Forest(int treesPerDay) {
        budget = new RegionBudget(treesPerDay);
    }

    /** Tries one random place near a player. Returns where a young tree took root, or null, which is usual. */
    BlockPos spread(ServerLevel level, ServerPlayer player, long now) {
        RandomSource random = level.getRandom();
        BlockPos under = player.blockPosition().offset(random.nextInt(2 * AROUND_PLAYER) - AROUND_PLAYER, 0,
                random.nextInt(2 * AROUND_PLAYER) - AROUND_PLAYER);
        return Nature.isReady(level, under) && budget.hasLeft(under.getX(), under.getZ(), now)
                ? seed(level, under, now) : null;
    }

    /** Drops a seed from the tree whose crown covers this column. */
    BlockPos seed(ServerLevel level, BlockPos under, long now) {
        BlockState crown = level.getBlockState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, under).below());
        Block sapling = SEEDS.get(crown.getBlock());
        if (sapling == null || crown.getValue(LeavesBlock.PERSISTENT)) {
            return null;
        }
        RandomSource random = level.getRandom();
        double angle = random.nextDouble() * 2 * Math.PI;
        double distance = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
        BlockPos column = under.offset((int) Math.round(distance * Math.cos(angle)), 0, (int) Math.round(distance * Math.sin(angle)));
        if (!Nature.isReady(level, column) || !budget.hasLeft(column.getX(), column.getZ(), now)) {
            return null;
        }
        BlockPos place = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        BlockState plant = level.getBlockState(place);
        boolean free = plant.isAir() || plant.is(BlockTags.EDIBLE_FOR_SHEEP);
        if (!free || !level.getBlockState(place.below()).is(Blocks.GRASS_BLOCK)
                || !Nature.isWild(level, place, FROM_BUILDINGS, TREE_HEIGHT) || !hasRoom(level, place)) {
            return null;
        }
        level.setBlockAndUpdate(place, sapling.defaultBlockState());
        budget.use(place.getX(), place.getZ());
        return place;
    }

    private static boolean hasRoom(ServerLevel level, BlockPos place) {
        return BlockPos.betweenClosedStream(place.offset(-ROOM, 0, -ROOM), place.offset(ROOM, 6, ROOM))
                .map(level::getBlockState)
                .noneMatch(block -> block.is(BlockTags.LEAVES) || block.is(BlockTags.LOGS) || block.is(BlockTags.SAPLINGS));
    }
}
