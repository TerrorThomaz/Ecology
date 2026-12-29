package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.corpse.HarvestTools;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Checks that a killed cow keeps its leather and meat until a player cuts them out. */
public final class CorpseGameTest {
    /** Far enough apart that animals from two tests do not become one herd. */
    private static final int APART = 80;
    /** How often the game repeats a click while the button is held. */
    private static final int CLICK = 4;

    @GameTest(maxTicks = 100, padding = APART)
    public void aKilledCowStaysAndDropsNothing(GameTestHelper helper) {
        floor(helper);
        Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(3, 1, 3));
        kill(helper, cow);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(!cow.isRemoved() && cow.isDeadOrDying(), "the corpse should still be there");
            helper.assertTrue(dropped(helper, null) == 0, "nothing should be dropped yet");
            helper.assertTrue(EcologyMod.herds().find(cow) == null, "a corpse is not part of a herd");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aCalfLeavesNothing(GameTestHelper helper) {
        floor(helper);
        Cow calf = helper.spawn(EntityTypes.COW, new BlockPos(3, 1, 3));
        calf.setBaby(true);
        kill(helper, calf);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(calf.isRemoved(), "a calf has nothing to harvest, so it should disappear");
            helper.succeed();
        });
    }

    /** Loads the corpse from saved data, so this also covers a corpse that comes back with its chunk. */
    @GameTest(maxTicks = 400, padding = APART)
    public void theKnifeTakesTheLeatherAndTheBladeTheMeat(GameTestHelper helper) {
        floor(helper);
        Cow cow = savedCorpse(helper, Long.MAX_VALUE);
        helper.assertTrue(EcologyMod.herds().find(cow) == null, "a corpse is not part of a herd");
        ServerPlayer player = join(helper, "butcher");
        ItemStack knife = new ItemStack(HarvestTools.SKINNING_KNIFE);
        ItemStack blade = new ItemStack(HarvestTools.BUTCHER_BLADE);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick == 60) {
                helper.assertTrue(!cow.isRemoved() && dropped(helper, null) == 0, "shears should not harvest anything");
                player.setItemInHand(InteractionHand.MAIN_HAND, knife);
            }
            if (tick == 160) {
                helper.assertTrue(!cow.isRemoved() && harvested(helper, player, Items.BEEF) == 0, "the knife should leave the meat");
                helper.assertTrue(harvested(helper, player, Items.LEATHER) == 2, "the knife should take all the leather");
                player.setItemInHand(InteractionHand.MAIN_HAND, blade);
            }
            click(helper, player, cow);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(cow.isRemoved(), "the empty corpse should disappear");
            helper.assertTrue(harvested(helper, player, Items.BEEF) == 3, "all the meat should come out");
            helper.assertTrue(knife.getDamageValue() == 2 && blade.getDamageValue() == 3, "a tool should wear by one per piece");
            leave(player);
        });
    }

    /** Also covers a player with a tool in each hand. */
    @GameTest(maxTicks = 400, padding = APART)
    public void aCowGivesThreeOrFourOfEach(GameTestHelper helper) {
        floor(helper);
        Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(3, 1, 3));
        kill(helper, cow);
        ServerPlayer player = join(helper, "farmhand");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(HarvestTools.SKINNING_KNIFE));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(HarvestTools.BUTCHER_BLADE));
        helper.onEachTick(() -> click(helper, player, cow));
        helper.succeedWhen(() -> {
            helper.assertTrue(cow.isRemoved(), "the empty corpse should disappear");
            int leather = harvested(helper, player, Items.LEATHER);
            int beef = harvested(helper, player, Items.BEEF);
            helper.assertTrue(leather == 3 || leather == 4, "a cow should give 3 or 4 leather, not " + leather);
            helper.assertTrue(beef == 3 || beef == 4, "a cow should give 3 or 4 beef, not " + beef);
            leave(player);
        });
    }

    @GameTest
    public void theToolsCanBeCrafted(GameTestHelper helper) {
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        ItemStack stick = new ItemStack(Items.STICK);
        assertCrafts(helper, HarvestTools.SKINNING_KNIFE, CraftingInput.of(1, 2, List.of(iron, stick)));
        assertCrafts(helper, HarvestTools.BUTCHER_BLADE, CraftingInput.of(2, 2, List.of(iron, iron, ItemStack.EMPTY, stick)));
        helper.succeed();
    }

    private static void assertCrafts(GameTestHelper helper, Item tool, CraftingInput input) {
        var recipe = helper.getLevel().getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel());
        helper.assertTrue(recipe.isPresent() && recipe.get().value().assemble(input).is(tool), "should craft " + tool);
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void anOldCorpseRotsAway(GameTestHelper helper) {
        floor(helper);
        Cow cow = savedCorpse(helper, 0);
        helper.succeedWhen(() -> {
            helper.assertTrue(cow.isRemoved(), "the corpse should be gone");
            helper.assertTrue(dropped(helper, null) == 0, "and its pieces with it");
        });
    }

    @GameTest(maxTicks = 200, padding = APART)
    public void whatIsInTheCorpseIsSaved(GameTestHelper helper) {
        floor(helper);
        Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(3, 1, 3));
        kill(helper, cow);
        // The command reads what Minecraft would write to disk. A grown cow always has meat. Only its id finds a dead cow.
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(run(helper, "execute if data entity " + cow.getStringUUID()
                    + " \"fabric:attachments\".\"ecology:corpse\".pieces[{id:\"minecraft:beef\"}]"), "the meat should be saved");
            helper.succeed();
        });
    }

    private static ServerPlayer join(GameTestHelper helper, String name) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 5));
        ServerPlayer player = TestPlayer.join(helper.getLevel(), name, at.getX(), at.getY(), at.getZ());
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.connection.onDisconnect(new DisconnectionDetails(Component.literal("done")));
    }

    /** What the server does while a player holds the use button. */
    private static void click(GameTestHelper helper, ServerPlayer player, Cow cow) {
        if (helper.getTick() % CLICK == 0 && !cow.isRemoved()) {
            UseEntityCallback.EVENT.invoker().interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, cow, null);
        }
    }

    private static void kill(GameTestHelper helper, Cow cow) {
        cow.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 100);
    }

    private static Cow savedCorpse(GameTestHelper helper, long rotsAt) {
        helper.assertTrue(run(helper, "summon cow ~ ~ ~ {Health:0f,\"fabric:attachments\":{\"ecology:corpse\":{pieces:["
                + "{id:\"minecraft:leather\",count:2},{id:\"minecraft:beef\",count:3}],rots_at:" + rotsAt + "L}}}"), "summon should work");
        return helper.getLevel().getEntitiesOfClass(Cow.class, around(helper)).getFirst();
    }

    private static int harvested(GameTestHelper helper, ServerPlayer player, Item item) {
        return dropped(helper, item) + player.getInventory().countItem(item);
    }

    /** How much of this lies on the ground, or of anything when it is null. */
    private static int dropped(GameTestHelper helper, Item item) {
        List<ItemEntity> found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around(helper));
        return found.stream().map(ItemEntity::getItem).filter(stack -> item == null || stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static AABB around(GameTestHelper helper) {
        return AABB.ofSize(helper.absoluteVec(new Vec3(3.5, 1, 3.5)), 16, 8, 16);
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static boolean run(GameTestHelper helper, String command) {
        var worked = new AtomicBoolean();
        var server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack()
                .withLevel(helper.getLevel())
                .withPosition(helper.absoluteVec(new Vec3(3.5, 1, 3.5)))
                .withCallback((success, result) -> worked.set(success)), command);
        return worked.get();
    }
}
