package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.mining.Miners;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/** Checks that a villager really becomes a miner, digs on the level of its station and sells only what it found. */
public final class MinerGameTest {
    private static final int APART = 80;
    private static final String WORKING_HOURS = "ecology_test:working_hours";
    private static final String FREE_TIME = "ecology_test:free_time";
    private static final BlockPos STATION = new BlockPos(2, 1, 4);
    /** The first block that is not open yet. */
    private static final BlockPos FACE = STATION.east(3);
    private static final BlockPos HALL = new BlockPos(1, 6, 7);

    @GameTest(maxTicks = 4_000, padding = APART, environment = WORKING_HOURS)
    public void aVillagerBecomesAMinerAndSellsTheDiamondsItDigs(GameTestHelper helper) {
        mountain(helper);
        for (int side = -1; side <= 1; side++) {
            helper.setBlock(FACE.offset(0, 1, side), Blocks.DIAMOND_ORE);
        }
        Villager villager = villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Miners.PROFESSION), "it should be a miner");
            helper.assertBlockPresent(Blocks.AIR, FACE);
            helper.assertTrue(Miners.stock(villager).count("minecraft:diamond") >= 2, "it should keep the diamonds");
            helper.assertTrue(offer(villager, Items.DIAMOND) != null, "it should sell the diamonds");
            helper.assertTrue(offer(villager, Items.RAW_IRON) == null, "it found no iron");
            helper.assertBlockPresent(Blocks.STONE, FACE.below());
        });
    }

    /** The chests stand in the rock next to the table, and the miner has to dig around them. */
    @GameTest(maxTicks = 6_000, padding = APART, environment = WORKING_HOURS)
    public void aMinerBringsDiamondsToTheCopperChest(GameTestHelper helper) {
        mountain(helper);
        for (int side = -1; side <= 1; side++) {
            helper.setBlock(FACE.offset(0, 1, side), Blocks.DIAMOND_ORE);
        }
        BlockPos chest = STATION.north();
        helper.setBlock(chest, Blocks.COPPER_CHEST.weathering().unaffected());
        ChestBlockEntity goods = helper.getBlockEntity(chest, ChestBlockEntity.class);
        helper.setBlock(STATION.south(), Blocks.TRAPPED_CHEST);
        ChestBlockEntity payment = helper.getBlockEntity(STATION.south(), ChestBlockEntity.class);
        payment.setItem(0, new ItemStack(Items.EMERALD, 8));
        villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(goods.countItem(Items.DIAMOND) == 1, "there should be one diamond for eight emeralds");
            helper.assertTrue(payment.isEmpty(), "it should take the payment");
        });
    }

    /** Takes long when the tunnel happens to start with a hall: over 200 blocks before the first torch. */
    @GameTest(maxTicks = 12_000, padding = APART, environment = WORKING_HOURS)
    public void aMinerDigsAWideTunnelAndLightsIt(GameTestHelper helper) {
        mountain(helper);
        villager(helper);
        helper.succeedWhen(() -> {
            // Every place gets its own tunnel, so this looks for the shape and not for certain blocks.
            helper.assertTrue(IntStream.rangeClosed(3, 6).anyMatch(x -> openAcross(helper, x, 1) >= 3
                    && openAcross(helper, x, 2) >= 1), "the tunnel should be wide and high");
            helper.assertTrue(BlockPos.betweenClosedStream(STATION.offset(1, 0, -6), STATION.offset(12, 0, 6))
                    .anyMatch(pos -> helper.getBlockState(pos).is(Blocks.TORCH)), "there should be a torch");
        });
    }

    @GameTest(maxTicks = 2_000, padding = APART, environment = WORKING_HOURS)
    public void aMinerStaysAwayFromLava(GameTestHelper helper) {
        mountain(helper);
        BlockPos lava = FACE.east();
        helper.setBlock(lava, Blocks.LAVA);
        villager(helper);
        helper.runAfterDelay(1_800, () -> {
            helper.assertBlockPresent(Blocks.AIR, STATION.offset(1, 2, 0));
            for (Direction side : Direction.values()) {
                helper.assertBlockPresent(Blocks.STONE, lava.relative(side));
            }
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 2_000, padding = APART, environment = WORKING_HOURS)
    public void aMinerStaysAwayFromAHouse(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(FACE.east(2), Blocks.OAK_PLANKS);
        staysWhole(helper, Blocks.STONE);
    }

    @GameTest(maxTicks = 2_000, padding = APART, environment = WORKING_HOURS)
    public void aMinerDoesNotDigThroughAWall(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(FACE, Blocks.STONE_BRICKS);
        helper.setBlock(FACE.above(), Blocks.STONE_BRICKS);
        staysWhole(helper, Blocks.STONE_BRICKS);
    }

    @GameTest(maxTicks = 2_000, padding = APART, environment = "ecology_test:no_griefing")
    public void aMinerDoesNotDigWithoutMobGriefing(GameTestHelper helper) {
        mountain(helper);
        staysWhole(helper, Blocks.STONE);
        helper.onEachTick(() -> helper.assertBlockPresent(Blocks.STONE, STATION.offset(1, 2, 0)));
    }

    /** Minecraft lets strolls underground end higher up, so without help this miner climbs the stairs and is gone. */
    @GameTest(maxTicks = 3_200, padding = APART, environment = FREE_TIME)
    public void aMinerWithTimeOffStaysOnTheLevelOfItsStation(GameTestHelper helper) {
        mountain(helper);
        stairs(helper);
        Villager villager = miner(helper, STATION.east());
        helper.onEachTick(() -> helper.assertTrue(helper.relativePos(villager.blockPosition()).getY() <= STATION.getY() + 3,
                "it should not climb out of its mine"));
        helper.runAfterDelay(3_000, () -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Miners.PROFESSION), "it should keep its job");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 1_000, padding = APART, environment = FREE_TIME)
    public void aMinerWithTimeOffComesBackToItsStation(GameTestHelper helper) {
        mountain(helper);
        stairs(helper);
        Villager villager = miner(helper, HALL);
        helper.succeedWhen(() -> helper.assertTrue(villager.blockPosition().closerThan(helper.absolutePos(STATION), 4),
                "it should walk back down"));
    }

    @GameTest(maxTicks = 1_200, padding = APART, environment = WORKING_HOURS)
    public void theToolsmithWorksAtAnAnvil(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(STATION, Blocks.DAMAGED_ANVIL);
        Villager villager = villager(helper);
        helper.succeedWhen(() -> helper.assertTrue(
                villager.getVillagerData().profession().is(VillagerProfession.TOOLSMITH), "it should be a toolsmith"));
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void whatIsSoldIsGone(GameTestHelper helper) {
        helper.getLevel().getServer().getCommands().performPrefixedCommand(
                helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput()
                        .withPosition(helper.absoluteVec(new Vec3(3.5, 1, 3.5))),
                "summon minecraft:villager ~ ~ ~ {Xp:1,VillagerData:{type:\"minecraft:plains\",profession:\"ecology:miner\",level:1},"
                        + "\"fabric:attachments\":{\"ecology:miner_stock\":{items:{\"minecraft:raw_iron\":7}}}}");
        Villager villager = helper.getEntities(EntityTypes.VILLAGER).getFirst();
        MerchantOffer iron = offer(villager, Items.RAW_IRON);
        helper.assertTrue(iron != null && iron.getMaxUses() == 2, "seven pieces of iron should be two sales");
        villager.notifyTrade(iron);
        villager.notifyTrade(iron);
        villager.restock();
        helper.assertTrue(iron.isOutOfStock(), "a miner should not get more by waiting");
        helper.assertTrue(Miners.stock(villager).count("minecraft:raw_iron") == 1, "the stock should shrink");
        helper.succeed();
    }

    /** How many blocks are open at this distance from the station, from one side of the tunnel to the other. */
    private static long openAcross(GameTestHelper helper, int x, int height) {
        return BlockPos.betweenClosedStream(STATION.offset(x, height, -6), STATION.offset(x, height, 6))
                .filter(pos -> helper.getBlockState(pos).isAir()).count();
    }

    private static void staysWhole(GameTestHelper helper, Block block) {
        Villager villager = villager(helper);
        helper.runAfterDelay(1_800, () -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Miners.PROFESSION), "it should be a miner");
            helper.assertBlockPresent(block, FACE);
            helper.assertBlockPresent(block, FACE.above());
            helper.succeed();
        });
    }

    private static MerchantOffer offer(Villager villager, Item item) {
        return villager.getOffers().stream().filter(offer -> offer.getResult().is(item)).findFirst().orElse(null);
    }

    private static Villager miner(GameTestHelper helper, BlockPos place) {
        Villager villager = helper.spawn(EntityTypes.VILLAGER, place);
        villager.setVillagerData(villager.getVillagerData().withProfession(helper.getLevel().registryAccess(), Miners.PROFESSION));
        // Its brain still belongs to a villager without a job, and would forget the station.
        villager.refreshBrain(helper.getLevel());
        villager.getBrain().setMemory(MemoryModuleType.JOB_SITE,
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(STATION)));
        return villager;
    }

    /** From the tunnel up and round a corner to a hall. Not farther away, because the land there may stand still. */
    private static void stairs(GameTestHelper helper) {
        for (int step = 0; step <= 2; step++) {
            open(helper, FACE.offset(step, step, 0));
        }
        open(helper, FACE.offset(2, 3, 1));
        open(helper, FACE.offset(2, 4, 2));
        for (int x = 0; x <= 7; x++) {
            open(helper, new BlockPos(x, HALL.getY(), HALL.getZ()));
        }
    }

    private static void open(GameTestHelper helper, BlockPos floor) {
        for (int height = 0; height <= 2; height++) {
            helper.setBlock(floor.above(height), Blocks.AIR);
        }
    }

    private static Villager villager(GameTestHelper helper) {
        Villager villager = helper.spawn(EntityTypes.VILLAGER, STATION.east());
        // The best ones dig fastest.
        villager.setVillagerData(villager.getVillagerData().withLevel(5));
        return villager;
    }

    /** Solid rock with the station in it, and two blocks of tunnel to the east of that. */
    private static void mountain(GameTestHelper helper) {
        for (int x = -4; x <= 20; x++) {
            for (int z = -10; z <= 18; z++) {
                for (int y = -1; y <= 9; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                }
            }
        }
        for (int x = 1; x <= 2; x++) {
            helper.setBlock(STATION.east(x), Blocks.AIR);
            helper.setBlock(STATION.offset(x, 1, 0), Blocks.AIR);
        }
        helper.setBlock(STATION, Miners.STATION);
    }
}
