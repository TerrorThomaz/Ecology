package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.land.LivingLand;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.Vec3;

/** Checks how the land changes and recovers, and that it stays away from what players build. */
public final class LandGameTest {
    private static final int APART = 48;
    private static final long DAY = 24_000;
    private static final BlockPos TRAIL = new BlockPos(4, 0, 4);

    @GameTest(maxTicks = 100, padding = APART)
    public void manyStepsMakeATrailThatGrowsOver(GameTestHelper helper) {
        meadow(helper);
        helper.setBlock(TRAIL.above(), Blocks.SHORT_GRASS);
        walk(helper, 8, () -> {
            helper.assertBlockPresent(Blocks.COARSE_DIRT, TRAIL);
            helper.assertBlockPresent(Blocks.AIR, TRAIL.above());
            recover(helper, 1);
            helper.assertBlockPresent(Blocks.COARSE_DIRT, TRAIL);
            recover(helper, 30);
            helper.assertBlockPresent(Blocks.GRASS_BLOCK, TRAIL);
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void noTrailNextToAHouse(GameTestHelper helper) {
        meadow(helper);
        helper.setBlock(TRAIL.offset(3, 1, 0), Blocks.OAK_PLANKS);
        walk(helper, 20, () -> {
            helper.assertBlockPresent(Blocks.GRASS_BLOCK, TRAIL);
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void whatAPlayerPutsOnATrailStays(GameTestHelper helper) {
        meadow(helper);
        walk(helper, 8, () -> {
            helper.setBlock(TRAIL, Blocks.COBBLESTONE);
            recover(helper, 30);
            helper.assertBlockPresent(Blocks.COBBLESTONE, TRAIL);
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void grazedGroundRecoversAfterRest(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, -1, z), Blocks.DIRT);
                helper.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
            }
        }
        Mob sheep = still(helper);
        helper.runAfterDelay(10, () -> {
            land().ate(sheep, true);
            sheep.discard();
            recover(helper, 1);
            helper.assertBlockPresent(Blocks.DIRT, TRAIL);
            // No grass around it that could spread by itself.
            recover(helper, 3);
            helper.assertBlockPresent(Blocks.GRASS_BLOCK, TRAIL);
            helper.succeed();
        });
    }

    /** At the edge of the loaded land it cannot see whether the next block is wild, so it has to wait and not forget. */
    @GameTest(maxTicks = 100, padding = APART)
    public void landAtTheEdgeOfTheLoadedWorldRecoversLater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos far = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO).offset(0, 0, 20_000));
        BlockPos ground = new BlockPos(far.getMinBlockX(), helper.absolutePos(BlockPos.ZERO).getY(), far.getMinBlockZ() + 8);
        // Without telling the blocks next to it, because that would load the next chunk.
        int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(ground, Blocks.DIRT.defaultBlockState(), quietly);
        level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), quietly);
        helper.assertTrue(level.getChunkSource().getChunkNow(far.x() - 1, far.z()) == null, "the next chunk should not be loaded");
        Mob pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
        pig.setPos(Vec3.atBottomCenterOf(ground.above()));
        for (int i = 0; i < 200; i++) {
            // One meal in six leaves dung, which makes grass grow.
            land().ate(pig, false);
        }
        land().recoverAt(level, ground, level.getGameTime() + DAY);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                level.getChunk(far.x() + x, far.z() + z);
            }
        }
        land().recoverAt(level, ground, level.getGameTime() + DAY);
        helper.assertTrue(level.getBlockState(ground).is(Blocks.GRASS_BLOCK), "the grass should grow as soon as the land around is loaded");
        helper.succeed();
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void treesSeedOpenLandAndGrazersEatTheSaplings(GameTestHelper helper) {
        meadow(helper);
        tree(helper, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(seed(helper), "a tree should seed open land");
            BlockPos young = findSapling(helper);
            helper.assertTrue(young != null, "there should be a sapling");
            Mob sheep = helper.spawn(EntityTypes.SHEEP, young);
            sheep.setNoAi(true);
            land().ate(sheep, true);
            helper.assertTrue(findSapling(helper) == null, "the sheep should have eaten it");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void saplingsOfPlayersAreNotEaten(GameTestHelper helper) {
        meadow(helper);
        helper.setBlock(TRAIL.offset(1, 1, 0), Blocks.OAK_SAPLING);
        Mob sheep = still(helper);
        land().ate(sheep, true);
        helper.assertBlockPresent(Blocks.OAK_SAPLING, TRAIL.offset(1, 1, 0));
        helper.succeed();
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void hedgesAndHousesGetNoSaplings(GameTestHelper helper) {
        meadow(helper);
        tree(helper, true);
        helper.runAfterDelay(2, () -> {
            helper.assertFalse(seed(helper), "leaves that a player placed should not seed");
            tree(helper, false);
            for (int x = -12; x <= 20; x += 4) {
                for (int z = -12; z <= 20; z += 4) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.OAK_FENCE);
                }
            }
            helper.assertFalse(seed(helper), "no tree should grow between buildings");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aWildSaplingMakesWayForAHouse(GameTestHelper helper) {
        meadow(helper);
        tree(helper, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(seed(helper), "a tree should seed open land");
            BlockPos young = findSapling(helper);
            helper.setBlock(young.offset(5, 0, 0), Blocks.OAK_PLANKS);
            recover(helper, 0);
            helper.assertTrue(findSapling(helper) == null, "the sapling should be gone");
            helper.assertBlockPresent(Blocks.OAK_PLANKS, young.offset(5, 0, 0));
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aTreeOfTheLandDiesAndLeavesRoom(GameTestHelper helper) {
        oldTree(helper, young -> {
            // Leaves of a neighbour, and a tree nobody remembers planting.
            BlockPos neighbour = young.offset(6, 0, 0);
            growTree(helper, neighbour);
            recover(helper, 41);
            helper.assertBlockPresent(Blocks.OAK_LOG, young);
            helper.assertBlockPresent(Blocks.AIR, young.above(5));
            recover(helper, 45);
            helper.assertBlockPresent(Blocks.AIR, young);
            helper.assertBlockPresent(Blocks.AIR, young.above(4));
            helper.assertBlockPresent(Blocks.OAK_LOG, neighbour);
            helper.assertBlockPresent(Blocks.OAK_LEAVES, neighbour.above(5));
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aTreeWithAHouseNextToItStays(GameTestHelper helper) {
        oldTree(helper, young -> {
            helper.setBlock(young.offset(4, 0, 4), Blocks.OAK_PLANKS);
            assertStays(helper, young);
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aTreeThatAPlayerWorkedOnStays(GameTestHelper helper) {
        oldTree(helper, young -> {
            helper.setBlock(young.offset(1, 0, 0), Blocks.OAK_LOG);
            assertStays(helper, young);
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aTreeFromAPlayersSaplingStays(GameTestHelper helper) {
        meadow(helper);
        growTree(helper, TRAIL.above());
        // Gives the chunk something to remember, so that it is looked at.
        walk(helper, 8, () -> assertStays(helper, TRAIL.above()));
    }

    private static void assertStays(GameTestHelper helper, BlockPos tree) {
        recover(helper, 41);
        recover(helper, 45);
        recover(helper, 100);
        helper.assertBlockPresent(Blocks.OAK_LOG, tree);
        helper.assertBlockPresent(Blocks.OAK_LEAVES, tree.above(5));
        helper.succeed();
    }

    /** Lets the land plant a tree and grows it at once. */
    private static void oldTree(GameTestHelper helper, Consumer<BlockPos> then) {
        meadow(helper);
        tree(helper, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(seed(helper), "a tree should seed open land");
            BlockPos young = findSapling(helper);
            helper.setBlock(TRAIL.above(4), Blocks.AIR);
            growTree(helper, young);
            recover(helper, 0);
            then.accept(young);
        });
    }

    private static void growTree(GameTestHelper helper, BlockPos foot) {
        for (int y = 0; y < 5; y++) {
            helper.setBlock(foot.above(y), Blocks.OAK_LOG);
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                helper.setBlock(foot.offset(x, 5, z), Blocks.OAK_LEAVES.defaultBlockState());
            }
        }
    }

    private static LivingLand land() {
        return EcologyMod.livingLand();
    }

    /** Wild grassland, with room for a tree and its saplings. */
    private static void meadow(GameTestHelper helper) {
        for (int x = -20; x <= 28; x++) {
            for (int z = -20; z <= 28; z++) {
                helper.setBlock(new BlockPos(x, -1, z), Blocks.DIRT);
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                // The invisible walls around a test are not natural either.
                for (int y = 1; y < 16; y++) {
                    if (helper.getBlockState(new BlockPos(x, y, z)).is(Blocks.BARRIER)) {
                        helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                    }
                }
            }
        }
    }

    private static void tree(GameTestHelper helper, boolean placedByPlayer) {
        helper.setBlock(TRAIL.above(4), Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(LeavesBlock.PERSISTENT, placedByPlayer));
    }

    private static boolean seed(GameTestHelper helper) {
        for (int i = 0; i < 50; i++) {
            if (land().seed(helper.getLevel(), helper.absolutePos(TRAIL))) {
                return true;
            }
        }
        return false;
    }

    private static BlockPos findSapling(GameTestHelper helper) {
        for (int x = -10; x <= 18; x++) {
            for (int z = -10; z <= 18; z++) {
                BlockPos pos = new BlockPos(x, 1, z);
                if (helper.getBlockState(pos).is(BlockTags.SAPLINGS)) {
                    return pos;
                }
            }
        }
        return null;
    }

    private static Mob still(GameTestHelper helper) {
        Mob sheep = helper.spawn(EntityTypes.SHEEP, TRAIL.above());
        sheep.getGoalSelector().removeAllGoals(goal -> true);
        return sheep;
    }

    private static void walk(GameTestHelper helper, int steps, Runnable then) {
        Mob sheep = still(helper);
        helper.runAfterDelay(10, () -> {
            for (int i = 0; i < steps; i++) {
                land().step(sheep);
            }
            sheep.discard();
            then.run();
        });
    }

    /** Lets the land around the test catch up as if this many days had passed. */
    private static void recover(GameTestHelper helper, int days) {
        ServerLevel level = helper.getLevel();
        for (int x = -16; x <= 32; x += 16) {
            for (int z = -16; z <= 32; z += 16) {
                land().recoverAt(level, helper.absolutePos(new BlockPos(x, 0, z)), level.getGameTime() + days * DAY);
            }
        }
    }
}
