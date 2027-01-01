package io.github.terrorthomaz.ecology.mining;

import io.github.terrorthomaz.ecology.core.mining.Rock;
import io.github.terrorthomaz.ecology.land.Nature;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Answers a miner's questions with real blocks. */
record LevelRock(ServerLevel level) implements Rock {
    /** What people put in a mine. It is never dug up, but unlike a house it does not stop the digging next to it. */
    private static final Set<Block> CAMP = Set.of(Miners.STATION, Blocks.TORCH, Blocks.WALL_TORCH, Blocks.LANTERN,
            Blocks.LADDER, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.CRAFTING_TABLE, Blocks.FURNACE);
    /** Rock of special caves that Minecraft does not count as plain stone. */
    private static final Set<Block> CAVE_ROCK = Set.of(Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.DRIPSTONE_BLOCK,
            Blocks.SULFUR, Blocks.CINNABAR);
    /** Too pretty to dig, but nobody built it. */
    private static final Set<Block> CAVE_GROWTH = Set.of(Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST,
            Blocks.SMALL_AMETHYST_BUD, Blocks.MEDIUM_AMETHYST_BUD, Blocks.LARGE_AMETHYST_BUD, Blocks.AMETHYST_CLUSTER,
            Blocks.POINTED_DRIPSTONE, Blocks.SULFUR_SPIKE, Blocks.MOSS_BLOCK, Blocks.OBSIDIAN, Blocks.MAGMA_BLOCK, Blocks.BEDROCK);
    /** What breaks into something else. */
    private static final Map<Block, Item> GIVES = Map.ofEntries(
            Map.entry(Blocks.STONE, Items.COBBLESTONE), Map.entry(Blocks.DEEPSLATE, Items.COBBLED_DEEPSLATE),
            Map.entry(Blocks.COAL_ORE, Items.COAL), Map.entry(Blocks.DEEPSLATE_COAL_ORE, Items.COAL),
            Map.entry(Blocks.COPPER_ORE, Items.RAW_COPPER), Map.entry(Blocks.DEEPSLATE_COPPER_ORE, Items.RAW_COPPER),
            Map.entry(Blocks.IRON_ORE, Items.RAW_IRON), Map.entry(Blocks.DEEPSLATE_IRON_ORE, Items.RAW_IRON),
            Map.entry(Blocks.GOLD_ORE, Items.RAW_GOLD), Map.entry(Blocks.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD),
            Map.entry(Blocks.REDSTONE_ORE, Items.REDSTONE), Map.entry(Blocks.DEEPSLATE_REDSTONE_ORE, Items.REDSTONE),
            Map.entry(Blocks.LAPIS_ORE, Items.LAPIS_LAZULI), Map.entry(Blocks.DEEPSLATE_LAPIS_ORE, Items.LAPIS_LAZULI),
            Map.entry(Blocks.DIAMOND_ORE, Items.DIAMOND), Map.entry(Blocks.DEEPSLATE_DIAMOND_ORE, Items.DIAMOND));
    /** Miners stay this far from anything built. */
    private static final int FROM_BUILDINGS = 2;
    /** Earth and gravel nearer to the surface than this are left alone, so that no meadow is dug up. */
    private static final int UNDER_SURFACE = 4;
    private static final int LIT = 8;

    @Override
    public Kind at(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!Nature.isReady(level, pos)) {
            return Kind.CLOSED;
        }
        BlockState block = level.getBlockState(pos);
        if (block.is(BlockTags.MOB_INTERACTABLE_DOORS)
                || block.getFluidState().isEmpty() && block.getCollisionShape(level, pos).isEmpty()) {
            return Kind.OPEN;
        }
        boolean isOre = isOre(block);
        boolean canDig = isOre || isRock(block) || isEarth(block) && isDeep(pos);
        return canDig ? isOre ? Kind.ORE : Kind.ROCK : Kind.CLOSED;
    }

    @Override
    public String gives(int x, int y, int z) {
        Block block = level.getBlockState(new BlockPos(x, y, z)).getBlock();
        return BuiltInRegistries.ITEM.getKey(GIVES.getOrDefault(block, block.asItem())).toString();
    }

    static boolean isOre(BlockState block) {
        return block.is(BlockTags.ORES);
    }

    private static boolean isRock(BlockState block) {
        return block.is(BlockTags.BASE_STONE_OVERWORLD) || CAVE_ROCK.contains(block.getBlock());
    }

    private static boolean isEarth(BlockState block) {
        return block.is(Blocks.DIRT) || block.is(Blocks.GRAVEL) || block.is(Blocks.CLAY);
    }

    private boolean isDeep(BlockPos pos) {
        return pos.getY() + UNDER_SURFACE <= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
    }

    /** No water or lava behind it, no gravel on top of ore in the ceiling, and nobody's house next to it. */
    @Override
    public boolean isSafe(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!Nature.isReady(level, pos, FROM_BUILDINGS)) {
            return false;
        }
        boolean isOre = isOre(level.getBlockState(pos));
        for (Direction side : Direction.values()) {
            BlockState next = level.getBlockState(pos.relative(side));
            if (!next.getFluidState().isEmpty() || isOre && side == Direction.UP && next.getBlock() instanceof FallingBlock) {
                return false;
            }
        }
        return isAwayFromBuildings(pos);
    }

    private boolean isAwayFromBuildings(BlockPos pos) {
        BlockPos from = pos.offset(-FROM_BUILDINGS, -FROM_BUILDINGS, -FROM_BUILDINGS);
        BlockPos to = pos.offset(FROM_BUILDINGS, FROM_BUILDINGS, FROM_BUILDINGS);
        return BlockPos.betweenClosedStream(from, to).allMatch(near -> belongsInMine(level.getBlockState(near)));
    }

    private static boolean belongsInMine(BlockState block) {
        return Nature.isNatural(block) || isRock(block) || isOre(block)
                || CAVE_GROWTH.contains(block.getBlock()) || CAMP.contains(block.getBlock())
                || block.is(BlockTags.RAILS) || block.is(BlockTags.COPPER_CHESTS)
                || block.is(BlockTags.BEDS) || block.is(BlockTags.MOB_INTERACTABLE_DOORS);
    }

    @Override
    public boolean hasFloor(int x, int y, int z) {
        BlockPos floor = new BlockPos(x, y - 1, z);
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    @Override
    public boolean isDark(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        // Under the sky or in a house it is up to the players where torches go.
        return Nature.isReady(level, pos, FROM_BUILDINGS) && level.getBrightness(LightLayer.BLOCK, pos) < LIT && level.getBrightness(LightLayer.SKY, pos) == 0
                && isAwayFromBuildings(pos);
    }
}
