package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.core.mining.Stock;
import io.github.terrorthomaz.ecology.mining.Miners;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Checks that a villager really becomes a miner, digs on the level of its station and sells only what it found. */
public final class MinerGameTest {
    private static final int APART = 80;
    private static final String WORKING_HOURS = "ecology_test:working_hours";
    private static final BlockPos STATION = new BlockPos(2, 1, 4);
    /** The first block that is not open yet. */
    private static final BlockPos FACE = STATION.east(3);

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aVillagerBecomesAMinerAndSellsTheIronItDigs(GameTestHelper helper) {
        mountain(helper);
        for (int i = 0; i < 4; i++) {
            helper.setBlock(FACE.offset(i, 1, 0), Blocks.IRON_ORE);
        }
        helper.setBlock(FACE.offset(0, 0, 1), Blocks.COAL_ORE);
        Villager villager = villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Miners.PROFESSION), "it should be a miner");
            helper.assertBlockPresent(Blocks.AIR, FACE);
            helper.assertBlockPresent(Blocks.AIR, FACE.offset(0, 0, 1));
            helper.assertTrue(Miners.stock(villager).count("minecraft:raw_iron") >= 3, "it should keep the iron");
            helper.assertTrue(Miners.stock(villager).count("minecraft:coal") > 0, "it should take the coal from the wall");
            helper.assertTrue(offer(villager, Items.RAW_IRON) != null, "it should sell the iron");
            helper.assertTrue(offer(villager, Items.DIAMOND) == null, "it found no diamonds");
            helper.assertBlockPresent(Blocks.STONE, FACE.offset(0, -1, 0));
        });
    }

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aMinerLightsItsMine(GameTestHelper helper) {
        mountain(helper);
        villager(helper);
        helper.succeedWhen(() -> helper.assertBlockPresent(Blocks.TORCH, STATION.east(4)));
    }

    @GameTest(maxTicks = 700, padding = APART, environment = WORKING_HOURS)
    public void aMinerStaysAwayFromLava(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(FACE.east(), Blocks.LAVA);
        staysWhole(helper, Blocks.STONE);
    }

    @GameTest(maxTicks = 700, padding = APART, environment = WORKING_HOURS)
    public void aMinerStaysAwayFromAHouse(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(FACE.east(2), Blocks.OAK_PLANKS);
        staysWhole(helper, Blocks.STONE);
    }

    @GameTest(maxTicks = 700, padding = APART, environment = WORKING_HOURS)
    public void aMinerDoesNotDigThroughAWall(GameTestHelper helper) {
        mountain(helper);
        helper.setBlock(FACE, Blocks.STONE_BRICKS);
        helper.setBlock(FACE.above(), Blocks.STONE_BRICKS);
        staysWhole(helper, Blocks.STONE_BRICKS);
    }

    @GameTest(maxTicks = 700, padding = APART, environment = "ecology_test:no_griefing")
    public void aMinerDoesNotDigWithoutMobGriefing(GameTestHelper helper) {
        mountain(helper);
        staysWhole(helper, Blocks.STONE);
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

    private static void staysWhole(GameTestHelper helper, Block block) {
        Villager villager = villager(helper);
        helper.runAfterDelay(600, () -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Miners.PROFESSION), "it should be a miner");
            helper.assertBlockPresent(block, FACE);
            helper.assertBlockPresent(block, FACE.above());
            helper.assertTrue(Miners.stock(villager).forSale().isEmpty(), "there should be nothing for sale");
            helper.succeed();
        });
    }

    private static MerchantOffer offer(Villager villager, Item item) {
        return villager.getOffers().stream().filter(offer -> offer.getResult().is(item)).findFirst().orElse(null);
    }

    private static Villager villager(GameTestHelper helper) {
        return helper.spawn(EntityTypes.VILLAGER, STATION.east());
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
