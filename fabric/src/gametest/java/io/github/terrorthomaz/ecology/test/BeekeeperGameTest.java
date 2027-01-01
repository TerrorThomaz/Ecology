package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.beekeeping.Beekeepers;
import io.github.terrorthomaz.ecology.core.beekeeping.BeeGoods;
import io.github.terrorthomaz.ecology.core.beekeeping.Larder;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.phys.Vec3;

/** Checks that a villager really becomes a beekeeper, empties full hives and sells only what the bees made. */
public final class BeekeeperGameTest {
    private static final int APART = 80;
    private static final String WORKING_HOURS = "ecology_test:working_hours";
    private static final BlockPos STATION = new BlockPos(2, 1, 4);
    private static final BlockPos HIVE = new BlockPos(9, 1, 4);
    private static final int FULL = BeehiveBlock.MAX_HONEY_LEVELS;

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aVillagerBecomesABeekeeperAndEmptiesAFullHive(GameTestHelper helper) {
        meadow(helper);
        hive(helper, HIVE, FULL);
        BlockPos almostFull = HIVE.north(3);
        hive(helper, almostFull, FULL - 1);
        Villager villager = villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Beekeepers.PROFESSION), "it should be a beekeeper");
            helper.assertTrue(honey(helper, HIVE) == 0, "it should empty the full hive");
            helper.assertTrue(honey(helper, almostFull) == FULL - 1, "it should leave the other hive to the bees");
            helper.assertTrue(Beekeepers.larder(villager).count(BeeGoods.HONEYCOMB) == 3, "a hive should give three honeycombs");
            helper.assertTrue(offer(villager, Items.HONEYCOMB) != null, "it should sell the honeycombs");
            helper.assertTrue(offer(villager, Items.HONEY_BOTTLE) == null, "it has no honey yet");
        });
    }

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void theBeesStayInTheirHive(GameTestHelper helper) {
        meadow(helper);
        hive(helper, HIVE, FULL);
        BeehiveBlockEntity bees = helper.getBlockEntity(HIVE, BeehiveBlockEntity.class);
        for (int i = 0; i < 3; i++) {
            // They have only just come in, so without a disturbance they stay for the whole test.
            bees.storeBee(BeehiveBlockEntity.Occupant.create(-10_000));
        }
        villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(honey(helper, HIVE) == 0, "it should empty the hive");
            helper.assertTrue(bees.getOccupantCount() == 3, "the bees should stay inside");
        });
    }

    /** The usual way to build it. The villager must not walk into the fire. */
    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aHiveAboveACampfireIsEmptiedToo(GameTestHelper helper) {
        meadow(helper);
        helper.setBlock(HIVE, Blocks.CAMPFIRE);
        hive(helper, HIVE.above(), FULL);
        Villager villager = villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(honey(helper, HIVE.above()) == 0, "it should empty the hive");
            helper.assertTrue(villager.getHealth() == villager.getMaxHealth(), "it should not burn itself");
        });
    }

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aHiveOutOfReachDoesNotStopTheOthers(GameTestHelper helper) {
        meadow(helper);
        BlockPos high = STATION.offset(3, 6, 0);
        hive(helper, high, FULL);
        BlockPos fenced = STATION.offset(0, 0, 5);
        for (BlockPos pos : BlockPos.betweenClosed(fenced.offset(-2, 0, -2), fenced.offset(2, 1, 2))) {
            helper.setBlock(pos, Math.abs(pos.getX() - fenced.getX()) == 2 || Math.abs(pos.getZ() - fenced.getZ()) == 2
                    ? Blocks.OAK_PLANKS : Blocks.AIR);
        }
        hive(helper, fenced, FULL);
        hive(helper, HIVE, FULL);
        villager(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(honey(helper, HIVE) == 0, "it should empty the hive that it can reach");
            helper.assertTrue(honey(helper, high) == FULL && honey(helper, fenced) == FULL, "it cannot reach these");
        });
    }

    @GameTest(maxTicks = 2_000, padding = APART, environment = "ecology_test:no_griefing")
    public void aBeekeeperRestsWithoutMobGriefing(GameTestHelper helper) {
        meadow(helper);
        hive(helper, HIVE, FULL);
        Villager villager = villager(helper);
        helper.runAfterDelay(1_800, () -> {
            helper.assertTrue(villager.getVillagerData().profession().is(Beekeepers.PROFESSION), "it should be a beekeeper");
            helper.assertTrue(honey(helper, HIVE) == FULL, "it should leave the hive alone");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void honeyCostsABottleAndWhatIsSoldIsGone(GameTestHelper helper) {
        helper.getLevel().getServer().getCommands().performPrefixedCommand(
                helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput()
                        .withPosition(helper.absoluteVec(new Vec3(3.5, 1, 3.5))),
                "summon minecraft:villager ~ ~ ~ {Xp:1,VillagerData:{type:\"minecraft:plains\",profession:\"ecology:beekeeper\",level:1},"
                        + "\"fabric:attachments\":{\"ecology:beekeeper_stock\":{honeycombs:7,honey:1}}}");
        Villager villager = helper.getEntities(EntityTypes.VILLAGER).getFirst();
        MerchantOffer honey = offer(villager, Items.HONEY_BOTTLE);
        helper.assertTrue(honey != null && honey.getCostB().is(Items.GLASS_BOTTLE), "honey should cost an empty bottle");
        MerchantOffer wax = offer(villager, Items.HONEYCOMB);
        helper.assertTrue(wax != null && wax.getMaxUses() == 2 && wax.getCostB().isEmpty(), "seven honeycombs should be two sales");
        villager.notifyTrade(wax);
        villager.notifyTrade(wax);
        villager.notifyTrade(honey);
        villager.restock();
        helper.assertTrue(wax.isOutOfStock() && honey.isOutOfStock(), "a beekeeper should not get more by waiting");
        Larder larder = Beekeepers.larder(villager);
        helper.assertTrue(larder.count(BeeGoods.HONEYCOMB) == 1 && larder.count(BeeGoods.HONEY) == 0, "the stock should shrink");
        helper.succeed();
    }

    private static MerchantOffer offer(Villager villager, Item item) {
        return villager.getOffers().stream().filter(offer -> offer.getResult().is(item)).findFirst().orElse(null);
    }

    private static Villager villager(GameTestHelper helper) {
        return helper.spawn(EntityTypes.VILLAGER, STATION.east());
    }

    private static void hive(GameTestHelper helper, BlockPos pos, int honey) {
        helper.setBlock(pos, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL, honey));
    }

    private static int honey(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos).getValue(BeehiveBlock.HONEY_LEVEL);
    }

    private static void meadow(GameTestHelper helper) {
        for (int x = -4; x <= 16; x++) {
            for (int z = -6; z <= 14; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                for (int y = 1; y <= 8; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
        helper.setBlock(STATION, Beekeepers.STATION);
        // They walk out of the land that a test keeps active, and would stand still there.
        ChunkPos middle = ChunkPos.containing(helper.absolutePos(STATION));
        ChunkPos.rangeClosed(middle, 1).forEach(chunk -> helper.getLevel().setChunkForced(chunk.x(), chunk.z(), true));
    }
}
