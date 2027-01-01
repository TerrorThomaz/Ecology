package io.github.terrorthomaz.ecology.land;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Tells wild land from places where someone has built something. */
public final class Nature {
    private static final Set<Block> ALSO_NATURAL = Set.of(Blocks.GRAVEL, Blocks.CLAY, Blocks.SANDSTONE, Blocks.RED_SANDSTONE,
            Blocks.CALCITE, Blocks.SNOW_BLOCK, Blocks.POWDER_SNOW, Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE,
            Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM, Blocks.BROWN_MUSHROOM_BLOCK,
            Blocks.RED_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM, Blocks.BEE_NEST, Blocks.PUMPKIN, Blocks.SWEET_BERRY_BUSH,
            Blocks.LILY_PAD, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING, Blocks.KELP, Blocks.KELP_PLANT, Blocks.COAL_ORE,
            Blocks.IRON_ORE, Blocks.COPPER_ORE, Blocks.EMERALD_ORE);

    private Nature() {
    }

    /** Unknown blocks count as built, because leaving wild land alone does no harm. */
    public static boolean isNatural(BlockState block) {
        // Minecraft marks leaves that a player has placed.
        if (block.is(BlockTags.LEAVES)) {
            return !block.getValue(LeavesBlock.PERSISTENT);
        }
        return block.isAir() || block.is(BlockTags.REPLACEABLE) || block.is(BlockTags.SUBSTRATE_OVERWORLD)
                || block.is(BlockTags.SAND) || block.is(BlockTags.BASE_STONE_OVERWORLD) || block.is(BlockTags.TERRACOTTA)
                || block.is(BlockTags.OVERWORLD_NATURAL_LOGS) || block.is(BlockTags.SAPLINGS) || block.is(BlockTags.FLOWERS)
                || ALSO_NATURAL.contains(block.getBlock());
    }

    /** Whether everything around a block is wild. Land that is not loaded does not count as wild. */
    static boolean isWild(ServerLevel level, BlockPos centre, int radius, int above) {
        BlockPos from = centre.offset(-radius, -1, -radius);
        BlockPos to = centre.offset(radius, above, radius);
        return isReady(level, centre, radius)
                && BlockPos.betweenClosedStream(from, to).allMatch(pos -> isNatural(level.getBlockState(pos)));
    }

    /** Whether all the land within this distance is loaded. */
    public static boolean isReady(ServerLevel level, BlockPos centre, int radius) {
        return ChunkPos.rangeClosed(ChunkPos.containing(centre.offset(-radius, 0, -radius)),
                ChunkPos.containing(centre.offset(radius, 0, radius))).allMatch(
                chunk -> level.getChunkSource().getChunkNow(chunk.x(), chunk.z()) != null);
    }

    public static boolean isReady(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }
}
