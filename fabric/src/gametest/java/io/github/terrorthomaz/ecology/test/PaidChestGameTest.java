package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.beekeeping.Beekeepers;
import io.github.terrorthomaz.ecology.core.beekeeping.BeeGoods;
import io.github.terrorthomaz.ecology.core.beekeeping.Larder;
import io.github.terrorthomaz.ecology.villager.Helper;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Checks that villagers sell through a copper chest, and that only golems with a hat help them. */
public final class PaidChestGameTest {
    private static final int APART = 80;
    private static final String WORKING_HOURS = "ecology_test:working_hours";
    private static final BlockPos STATION = new BlockPos(2, 1, 4);
    private static final BlockPos COPPER = STATION.north();
    private static final BlockPos ORDINARY = STATION.south();

    @GameTest(maxTicks = 1_200, padding = APART, environment = WORKING_HOURS)
    public void aGolemWithAHatBringsWhatIsPaidFor(GameTestHelper helper) {
        meadow(helper);
        CopperGolem golem = golem(helper, COPPER);
        ChestBlockEntity goods = chest(helper, COPPER);
        goods.setItem(0, new ItemStack(Items.EMERALD, 2));
        Villager villager = beekeeper(helper, STATION.east(6));
        // Otherwise the villager could have brought them itself.
        boolean[] carried = new boolean[1];
        helper.onEachTick(() -> carried[0] |= golem.getMainHandItem().is(Items.HONEYCOMB));
        helper.succeedWhen(() -> {
            helper.assertTrue(Helper.of(golem) != null && Helper.of(golem).job().equals("beekeeper"), "it should have a hat");
            helper.assertTrue(goods.countItem(Items.HONEYCOMB) == 6, "there should be six honeycombs for two emeralds");
            helper.assertTrue(goods.countItem(Items.EMERALD) == 0, "the payment should be gone");
            helper.assertTrue(carried[0], "the golem should have carried them");
            helper.assertTrue(golem.getMainHandItem().isEmpty(), "it should have nothing left");
            helper.assertTrue(Beekeepers.larder(villager).count(BeeGoods.HONEYCOMB) == 3, "the stock should shrink");
        });
    }

    @GameTest(maxTicks = 1_200, padding = APART, environment = WORKING_HOURS)
    public void withoutAGolemTheVillagerBringsItItself(GameTestHelper helper) {
        meadow(helper);
        helper.setBlock(COPPER, Blocks.COPPER_CHEST.weathering().unaffected());
        helper.setBlock(ORDINARY, Blocks.CHEST);
        ChestBlockEntity payment = chest(helper, ORDINARY);
        payment.setItem(5, new ItemStack(Items.EMERALD, 3));
        payment.setItem(6, new ItemStack(Items.GLASS_BOTTLE, 2));
        beekeeper(helper, STATION.east(6));
        ChestBlockEntity goods = chest(helper, COPPER);
        helper.succeedWhen(() -> {
            helper.assertTrue(goods.countItem(Items.HONEY_BOTTLE) == 2, "there should be honey for both bottles");
            helper.assertTrue(goods.countItem(Items.HONEYCOMB) == 3, "there should be honeycombs for the last emerald");
            helper.assertTrue(payment.isEmpty(), "everything should be paid");
        });
    }

    @GameTest(maxTicks = 1_000, padding = APART, environment = WORKING_HOURS)
    public void nothingIsPaidWhenTheChestIsFull(GameTestHelper helper) {
        meadow(helper);
        golem(helper, COPPER);
        ChestBlockEntity goods = chest(helper, COPPER);
        for (int slot = 0; slot < goods.getContainerSize(); slot++) {
            goods.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        helper.setBlock(ORDINARY, Blocks.CHEST);
        chest(helper, ORDINARY).setItem(0, new ItemStack(Items.EMERALD, 3));
        Villager villager = beekeeper(helper, STATION.east(6));
        helper.runAfterDelay(800, () -> {
            helper.assertTrue(chest(helper, ORDINARY).countItem(Items.EMERALD) == 3, "it should not take the payment");
            helper.assertTrue(Beekeepers.larder(villager).count(BeeGoods.HONEYCOMB) == 9, "it should keep its stock");
            helper.succeed();
        });
    }

    /** What golems do in Minecraft, right next to a workstation with a villager and a payment. */
    @GameTest(maxTicks = 1_600, padding = APART, environment = WORKING_HOURS)
    public void anOrdinaryGolemStillSortsChests(GameTestHelper helper) {
        meadow(helper);
        BlockPos far = STATION.offset(0, 0, -4);
        CopperGolem golem = golem(helper, far);
        chest(helper, far).setItem(0, new ItemStack(Items.IRON_INGOT, 20));
        BlockPos storage = far.east(5);
        helper.setBlock(storage, Blocks.CHEST);
        beekeeper(helper, STATION.east(6));
        helper.succeedWhen(() -> {
            helper.assertTrue(Helper.of(golem) == null, "it should have no hat");
            helper.assertTrue(chest(helper, storage).countItem(Items.IRON_INGOT) == 20, "it should bring all the iron to the chest");
        });
    }

    @GameTest(maxTicks = 2_400, padding = APART, environment = WORKING_HOURS)
    public void aGolemWithoutItsWorkplaceBecomesOrdinaryAgain(GameTestHelper helper) {
        meadow(helper);
        CopperGolem golem = golem(helper, COPPER);
        chest(helper, COPPER).setItem(0, new ItemStack(Items.IRON_INGOT, 5));
        BlockPos storage = COPPER.east(5);
        helper.setBlock(storage, Blocks.CHEST);
        helper.runAfterDelay(600, () -> {
            helper.assertTrue(Helper.of(golem) != null, "it should have a hat");
            helper.assertTrue(chest(helper, COPPER).countItem(Items.IRON_INGOT) == 5, "it should not sort chests now");
            helper.assertTrue(golem.blockPosition().closerThan(helper.absolutePos(STATION), 12), "it should stay around");
            helper.setBlock(STATION, Blocks.AIR);
            helper.succeedWhen(() -> {
                helper.assertTrue(Helper.of(golem) == null, "it should lose its hat");
                helper.assertTrue(chest(helper, storage).countItem(Items.IRON_INGOT) == 5, "it should sort chests again");
            });
        });
    }

    private static ChestBlockEntity chest(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockEntity(pos, ChestBlockEntity.class);
    }

    /** Builds one the way a player does. The copper block turns into a copper chest. */
    private static CopperGolem golem(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, Blocks.COPPER_BLOCK.weathering().unaffected());
        helper.setBlock(pos.above(), Blocks.CARVED_PUMPKIN);
        return helper.getEntities(EntityTypes.COPPER_GOLEM).getFirst();
    }

    /** With nine honeycombs and three portions of honey, and no hives to get more. */
    private static Villager beekeeper(GameTestHelper helper, BlockPos pos) {
        Villager villager = helper.spawn(EntityTypes.VILLAGER, pos);
        villager.setVillagerData(villager.getVillagerData().withProfession(helper.getLevel().registryAccess(), Beekeepers.PROFESSION));
        // Its brain still belongs to a villager without a job, and would forget the station.
        villager.refreshBrain(helper.getLevel());
        villager.getBrain().setMemory(MemoryModuleType.JOB_SITE,
                GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(STATION)));
        Larder larder = Beekeepers.larder(villager);
        for (int i = 0; i < 3; i++) {
            larder.harvest(BeeGoods.HONEYCOMB);
            larder.harvest(BeeGoods.HONEY);
        }
        // They go up for sale after work, or when somebody talks to it.
        UseEntityCallback.EVENT.invoker().interact(helper.makeMockPlayer(GameType.SURVIVAL), helper.getLevel(),
                InteractionHand.MAIN_HAND, villager, null);
        return villager;
    }

    private static void meadow(GameTestHelper helper) {
        for (int x = -4; x <= 14; x++) {
            for (int z = -6; z <= 14; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                for (int y = 1; y <= 4; y++) {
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
