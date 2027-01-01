package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import io.github.terrorthomaz.ecology.core.herd.Order;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Checks that the herd rules really move, feed and water animals inside Minecraft. */
public final class HerdGameTest {
    /** Far enough apart that animals from two tests do not become one herd. */
    private static final int APART = 80;

    @GameTest(padding = APART)
    public void herdReplacesRandomWandering(GameTestHelper helper) {
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(3, 1, 3));
        helper.assertTrue(EcologyMod.herds().find(sheep) != null, "the herd rules should control the sheep");
        helper.assertTrue(sheep.getGoalSelector().getAvailableGoals().stream()
                .noneMatch(goal -> goal.getGoal() instanceof RandomStrollGoal), "random wandering should be gone");
        helper.succeed();
    }

    @GameTest(maxTicks = 2_000, padding = APART)
    public void hungrySheepEats(GameTestHelper helper) {
        pen(helper);
        HerdAnimal sheep = summon(helper, "sheep", 0.9F, 0);
        helper.succeedWhen(() -> helper.assertTrue(sheep.needs().hunger() < 0.8F,
                "the sheep should eat, hunger: " + sheep.needs().hunger()));
    }

    @GameTest(maxTicks = 2_000, padding = APART)
    public void thirstySheepDrinks(GameTestHelper helper) {
        pen(helper);
        helper.setBlock(new BlockPos(5, 0, 5), Blocks.WATER);
        HerdAnimal sheep = summon(helper, "sheep", 0, 0.9F);
        helper.succeedWhen(() -> helper.assertTrue(sheep.needs().thirst() < 0.2F,
                "the sheep should drink, thirst: " + sheep.needs().thirst()));
    }

    @GameTest(maxTicks = 600, padding = APART)
    public void animalLeavesTheWaterAfterDrinking(GameTestHelper helper) {
        pen(helper);
        for (int x = 1; x < 7; x++) {
            for (int z = 1; z < 5; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.WATER);
            }
        }
        HerdAnimal sheep = summon(helper, "sheep", 0, 0);
        helper.runAfterDelay(20, () -> helper.succeedWhen(() -> helper.assertTrue(
                helper.getLevel().getFluidState(BlockPos.containing(sheep.x(), sheep.y(), sheep.z())).isEmpty()
                        && helper.getLevel().getFluidState(BlockPos.containing(sheep.x(), sheep.y() - 0.5, sheep.z())).isEmpty(),
                "the sheep should stand on land")));
    }

    /** The one that eats is not hurt itself, so only the alarm of the herd can make it stop. */
    @GameTest(maxTicks = 1_000, padding = APART)
    public void dangerInterruptsAMeal(GameTestHelper helper) {
        pen(helper);
        Sheep eating = helper.spawn(EntityTypes.SHEEP, new BlockPos(2, 1, 2));
        Sheep other = helper.spawn(EntityTypes.SHEEP, new BlockPos(5, 1, 5));
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(5, 1, 2));
        wolf.setNoAi(true);
        HerdAnimal animal = EcologyMod.herds().find(eating);
        EcologyMod.herds().setNeeds(eating, new Needs(0.9F, 0, 0));
        AtomicBoolean started = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (animal.order() == Order.EAT && !started.getAndSet(true)) {
                float hunger = animal.needs().hunger();
                helper.runAfterDelay(3, () -> other.hurtServer(helper.getLevel(),
                        helper.getLevel().damageSources().mobAttack(wolf), 0.5F));
                helper.runAfterDelay(60, () -> {
                    helper.assertTrue(animal.needs().hunger() >= hunger, "the sheep should not finish its meal");
                    helper.succeed();
                });
            }
        });
    }

    @GameTest(maxTicks = 2_000, padding = APART)
    public void hungryCowEats(GameTestHelper helper) {
        pen(helper);
        HerdAnimal cow = summon(helper, "cow", 0.9F, 0);
        helper.succeedWhen(() -> helper.assertTrue(cow.needs().hunger() < 0.8F,
                "the cow should eat, hunger: " + cow.needs().hunger()));
    }

    @GameTest(maxTicks = 2_000, padding = APART)
    public void hungryPigDigsForRootsAndLeavesTheGround(GameTestHelper helper) {
        pen(helper);
        HerdAnimal pig = summon(helper, "pig", 0.9F, 0);
        helper.succeedWhen(() -> {
            helper.assertTrue(pig.needs().hunger() < 0.8F, "the pig should eat, hunger: " + pig.needs().hunger());
            for (int x = 1; x < 7; x++) {
                for (int z = 1; z < 7; z++) {
                    helper.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(x, 0, z));
                }
            }
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void watchDescribesTheAnimalInView(GameTestHelper helper) {
        summon(helper, "cow", 0.5F, 0);
        Vec3 at = at(helper);
        ServerPlayer player = TestPlayer.join(helper.getLevel(), "watcher", at.x - 5, at.y, at.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at.add(0, 0.7, 0));
        helper.runAfterDelay(1, () -> {
            String line = EcologyMod.herdWatch().describe(player);
            helper.getLevel().getServer().getPlayerList().remove(player);
            helper.assertTrue(line.startsWith("cow: ") && line.contains("hungry 50%"), "unexpected line: " + line);
            helper.succeed();
        });
    }

    @GameTest(padding = APART)
    public void needsAreSavedWithTheAnimal(GameTestHelper helper) {
        summon(helper, "sheep", 0.5F, 0.25F);
        // The command reads what Minecraft would write to disk.
        String needs = "\"fabric:attachments\".\"ecology:needs\"";
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(run(helper, "execute as @e[type=sheep,distance=..4,limit=1] if data entity @s "
                    + needs + ".thirst"), "thirst should be saved");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 700, padding = APART)
    public void hungryWolfLeavesSheepBehindAFenceAlone(GameTestHelper helper) {
        pen(helper);
        divide(helper);
        summon(helper, "wolf", 0.9F, 0);
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(6, 1, 6));
        helper.runAfterDelay(600, () -> {
            helper.assertTrue(sheep.isAlive() && sheep.getHealth() >= sheep.getMaxHealth(), "the sheep should be unharmed");
            helper.succeed();
        });
    }

    /**
     * Only checks that the wolf goes after the sheep. In a space this small it often keeps leaping at the fence next to
     * the gate, as wolves do in unmodded Minecraft. The farm benchmark follows whole hunts.
     */
    @GameTest(maxTicks = 700, padding = APART)
    public void hungryWolfHuntsSheepBehindAnOpenGate(GameTestHelper helper) {
        pen(helper);
        divide(helper);
        helper.setBlock(new BlockPos(5, 1, 3), Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(FenceGateBlock.FACING, Direction.EAST).setValue(FenceGateBlock.OPEN, true));
        // A full pack, because a lone wolf may first walk off to join the wolves of another test.
        for (int i = 0; i < 3; i++) {
            summon(helper, "wolf", 0.9F, 0);
        }
        HerdAnimal wolf = summon(helper, "wolf", 0.9F, 0);
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(6, 1, 6));
        helper.succeedWhen(() -> helper.assertTrue(wolf.prey() != null && wolf.prey().id() == sheep.getId(),
                "the wolf should hunt the sheep"));
    }

    /** A fence through the pen, with the sheep's side to the east. */
    private static void divide(GameTestHelper helper) {
        for (int z = 1; z < 7; z++) {
            helper.setBlock(new BlockPos(5, 1, z), Blocks.OAK_FENCE);
        }
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aKillFeedsTheWolf(GameTestHelper helper) {
        pen(helper);
        HerdAnimal wolf = summon(helper, "wolf", 0.9F, 0);
        Wolf mob = helper.getLevel().getEntitiesOfClass(Wolf.class, AABB.ofSize(at(helper), 4, 4, 4)).getFirst();
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(2, 1, 2));
        helper.runAfterDelay(15, () -> {
            sheep.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(mob), 100);
            helper.assertTrue(wolf.needs().hunger() < 0.1F, "the wolf should be full, hunger: " + wolf.needs().hunger());
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 200, padding = APART)
    public void oneHurtCowAlarmsTheOther(GameTestHelper helper) {
        pen(helper);
        Cow first = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
        Cow second = helper.spawn(EntityTypes.COW, new BlockPos(5, 1, 5));
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(2, 1, 5));
        helper.runAfterDelay(15, () -> {
            first.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(wolf), 1);
            helper.succeedWhen(() -> helper.assertTrue(EcologyMod.herds().find(second).isAfraid(
                    helper.getLevel().getServer().getTickCount()), "the second cow should be afraid"));
        });
    }

    @GameTest(maxTicks = 300, padding = APART)
    public void cowDefendsItsCalf(GameTestHelper helper) {
        pen(helper);
        Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
        Cow calf = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 3));
        calf.setBaby(true);
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(4, 1, 3));
        helper.runAfterDelay(30, () -> {
            calf.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(wolf), 0.5F);
            helper.succeedWhen(() -> helper.assertTrue(wolf.getHealth() < wolf.getMaxHealth(), "the cow should hit the wolf"));
        });
    }

    /** In the block next to the wolf its path ends, but its horns don't reach yet. */
    @GameTest(maxTicks = 200, padding = APART)
    public void cowTakesTheLastStepToAWolf(GameTestHelper helper) {
        pen(helper);
        helper.spawn(EntityTypes.COW, new Vec3(3.1, 1, 3.5));
        Cow calf = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 5));
        calf.setBaby(true);
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new Vec3(4.9, 1, 3.5));
        wolf.setNoAi(true);
        helper.runAfterDelay(30, () -> {
            calf.hurtServer(helper.getLevel(), helper.getLevel().damageSources().mobAttack(wolf), 0.5F);
            helper.succeedWhen(() -> helper.assertTrue(wolf.getHealth() < wolf.getMaxHealth(), "the cow should hit the wolf"));
        });
    }

    @GameTest(maxTicks = 200, padding = APART)
    public void cowSurvivesTheDeathOfItsEnemy(GameTestHelper helper) {
        pen(helper);
        Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 2));
        helper.spawn(EntityTypes.COW, new BlockPos(2, 1, 3)).setBaby(true);
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(3, 1, 3));
        helper.runAfterDelay(30, () -> {
            var sources = helper.getLevel().damageSources();
            cow.hurtServer(helper.getLevel(), sources.mobAttack(wolf), 0.5F);
            // The order to charge is given within a few ticks, while the wolf falls over.
            helper.runAfterDelay(2, () -> wolf.hurtServer(helper.getLevel(), sources.genericKill(), 1_000));
        });
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(cow.isAlive(), "the cow should be alive");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void aTamedWolfIsNoLongerWild(GameTestHelper helper) {
        pen(helper);
        Wolf wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(3, 1, 3));
        helper.assertTrue(EcologyMod.herds().find(wolf) != null, "the herd rules should control a wild wolf");
        wolf.setTame(true, true);
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(EcologyMod.herds().find(wolf) == null, "a tamed wolf belongs to its owner");
            helper.assertTrue(wolf.getGoalSelector().getAvailableGoals().stream()
                    .anyMatch(goal -> goal.getGoal() instanceof RandomStrollGoal), "a tamed wolf should wander again");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 600, padding = APART)
    public void wellFedSheepHaveALamb(GameTestHelper helper) {
        field(helper);
        // Whether a sheep has a lamb is partly luck, and the sheep of other tests make the region fuller.
        for (int i = 0; i < 6; i++) {
            helper.assertTrue(run(helper, "summon sheep ~12 ~ ~12 {\"fabric:attachments\":{\"ecology:needs\":"
                    + "{hunger:0f,thirst:0f,tiredness:0f},\"ecology:life\":{no_young_until:1L}}}"), "summon should work");
        }
        helper.succeedWhen(() -> {
            List<Sheep> flock = helper.getLevel().getEntitiesOfClass(Sheep.class, AABB.ofSize(at(helper), 60, 10, 60));
            var populations = EcologyMod.herds().populations(helper.getLevel());
            Vec3 at = flock.getFirst().position();
            helper.assertTrue(flock.stream().anyMatch(Sheep::isBaby), "a lamb should be born, sheep: " + flock.size()
                    + ", in the region: " + populations.count(Species.SHEEP, at.x, at.z));
            helper.assertTrue(populations.count(Species.SHEEP, at.x, at.z) >= 1, "the sheep should be counted");
        });
    }

    @GameTest(maxTicks = 1_000, padding = APART)
    public void aSheepThatChangesDimensionIsCountedInItsNewOne(GameTestHelper helper) {
        field(helper);
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(15, 1, 15));
        // Not the Nether, where an animal is under a roof and so never counts as wild.
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        // The same place, because then both regions have the same number.
        BlockPos arrival = BlockPos.containing(sheep.position());
        for (BlockPos pos : BlockPos.betweenClosed(arrival.offset(-22, -1, -22), arrival.offset(22, -1, 22))) {
            end.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        end.setChunkForced(arrival.getX() >> 4, arrival.getZ() >> 4, true);
        AtomicReference<Entity> arrived = new AtomicReference<>();
        helper.succeedWhen(() -> {
            if (arrived.get() == null) {
                helper.assertTrue(EcologyMod.herds().find(sheep).region() != null, "the sheep should be counted at home");
                // The region is saved on the animal at the next refresh.
                helper.assertTrue(helper.getTick() % 20 == 0, "waiting for the refresh");
                arrived.set(sheep.teleport(new TeleportTransition(end, sheep.position(), Vec3.ZERO, 0, 0,
                        TeleportTransition.DO_NOTHING)));
            }
            var populations = EcologyMod.herds().populations(end);
            helper.assertTrue(populations != null, "the sheep should arrive");
            int counted = populations.count(Species.SHEEP, arrival.getX(), arrival.getZ());
            helper.assertTrue(counted == 1, "the only sheep there should be counted once: " + counted);
            end.setChunkForced(arrival.getX() >> 4, arrival.getZ() >> 4, false);
            arrived.get().discard();
        });
    }

    @GameTest(maxTicks = 4_000, padding = APART)
    public void hungerHurtsWildAndNamedSheep(GameTestHelper helper) {
        // Bare stone, so there is nothing to eat.
        field(helper);
        Sheep wild = helper.spawn(EntityTypes.SHEEP, new BlockPos(15, 1, 15));
        Sheep named = helper.spawn(EntityTypes.SHEEP, new BlockPos(16, 1, 16));
        named.setCustomName(Component.literal("Dolly"));
        helper.onEachTick(() -> {
            for (Sheep sheep : List.of(wild, named)) {
                if (sheep.isAlive()) {
                    EcologyMod.herds().setNeeds(sheep, new Needs(1, 0, 0));
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(wild.getHealth() < wild.getMaxHealth(), "hunger should hurt the wild sheep");
            helper.assertTrue(named.getHealth() < named.getMaxHealth(), "hunger should hurt the named sheep too");
        });
    }

    @GameTest(maxTicks = 100, padding = APART)
    public void playersCanFeedAndWaterAnAnimal(GameTestHelper helper) {
        pen(helper);
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(3, 1, 3));
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        ServerPlayer player = TestPlayer.join(helper.getLevel(), "farmer", at.getX(), at.getY(), at.getZ());
        player.setGameMode(GameType.SURVIVAL);
        // Just bred, so Minecraft itself would refuse the food.
        sheep.setAge(6_000);
        EcologyMod.herds().setNeeds(sheep, new Needs(0.9F, 0.9F, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 2));
        use(helper, player, sheep);
        helper.assertTrue(player.getMainHandItem().getCount() == 1, "one wheat should be eaten");
        helper.assertTrue(EcologyMod.herds().find(sheep).needs().hunger() < 0.5F, "the sheep should be less hungry");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        use(helper, player, sheep);
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "the bucket should be empty");
        helper.assertTrue(EcologyMod.herds().find(sheep).needs().thirst() == 0, "the sheep should have had a drink");

        Sheep mate = helper.spawn(EntityTypes.SHEEP, new BlockPos(5, 1, 5));
        EcologyMod.herds().setNeeds(mate, new Needs(0.9F, 0, 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT, 2));
        use(helper, player, mate);
        helper.assertTrue(player.getMainHandItem().getCount() == 1 && mate.isInLove(), "feeding should still make it breed");
        helper.assertTrue(EcologyMod.herds().find(mate).needs().hunger() < 0.5F, "and it should be less hungry too");
        player.connection.onDisconnect(new DisconnectionDetails(Component.literal("done")));
        helper.succeed();
    }

    @GameTest(maxTicks = 1_500, padding = APART)
    public void aTiedSheepGrazesAroundItsPost(GameTestHelper helper) {
        pen(helper);
        helper.setBlock(new BlockPos(3, 1, 3), Blocks.OAK_FENCE);
        Sheep sheep = helper.spawn(EntityTypes.SHEEP, new BlockPos(5, 1, 5));
        sheep.setLeashedTo(LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3))), true);
        EcologyMod.herds().setNeeds(sheep, new Needs(0.9F, 0, 0));
        // More than one meal, so it has to walk to the next block of grass.
        helper.succeedWhen(() -> helper.assertTrue(EcologyMod.herds().find(sheep).needs().hunger() < 0.6F, "it should graze"));
    }

    @GameTest(maxTicks = 4_000, padding = APART)
    public void aTamedWolfNeedsFoodAndWater(GameTestHelper helper) {
        pen(helper);
        Wolf hungry = helper.spawn(EntityTypes.WOLF, new BlockPos(2, 1, 2));
        Wolf cared = helper.spawn(EntityTypes.WOLF, new BlockPos(5, 1, 5));
        for (Wolf wolf : List.of(hungry, cared)) {
            wolf.setTame(true, true);
            EcologyMod.herds().setNeeds(wolf, new Needs(1, 1, 0));
        }
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        ServerPlayer player = TestPlayer.join(helper.getLevel(), "owner", at.getX(), at.getY(), at.getZ());
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BEEF, 3));
        use(helper, player, cared);
        use(helper, player, cared);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        use(helper, player, cared);
        helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "the bucket should be empty");
        player.connection.onDisconnect(new DisconnectionDetails(Component.literal("done")));
        Needs needs = EcologyMod.herds().pets().find(cared).needs();
        helper.assertTrue(needs.hunger() < 0.1F && needs.thirst() < 0.1F, "it should be satisfied: " + needs);
        helper.succeedWhen(() -> {
            helper.assertTrue(hungry.getHealth() < hungry.getMaxHealth(), "hunger should hurt the forgotten one");
            helper.assertTrue(cared.getHealth() >= cared.getMaxHealth(), "the other should be fine");
        });
    }

    /** What the server does for a right click. */
    private static void use(GameTestHelper helper, Player player, Animal animal) {
        InteractionResult result = UseEntityCallback.EVENT.invoker()
                .interact(player, helper.getLevel(), InteractionHand.MAIN_HAND, animal, null);
        if (result == InteractionResult.PASS) {
            animal.mobInteract(player, InteractionHand.MAIN_HAND);
        }
    }

    /** Open land, large enough not to count as someone's farm. Its middle is closed off by the test itself. */
    private static void field(GameTestHelper helper) {
        for (int x = -20; x < 32; x++) {
            for (int z = -20; z < 32; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static void pen(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
                if (x == 0 || x == 7 || z == 0 || z == 7) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.GLASS);
                    helper.setBlock(new BlockPos(x, 2, z), Blocks.GLASS);
                }
            }
        }
    }

    /** Loads an animal from saved data, so these tests also cover reading needs back. */
    private static HerdAnimal summon(GameTestHelper helper, String kind, float hunger, float thirst) {
        helper.assertTrue(run(helper, String.format(Locale.ROOT, "summon %s ~ ~ ~ {\"fabric:attachments\":"
                + "{\"ecology:needs\":{hunger:%.2ff,thirst:%.2ff,tiredness:0f}}}", kind, hunger, thirst)), "summon should work");
        List<Animal> found = helper.getLevel().getEntitiesOfClass(Animal.class,
                AABB.ofSize(at(helper), 2, 2, 2));
        HerdAnimal animal = EcologyMod.herds().find(found.getFirst());
        helper.assertTrue(Math.abs(animal.needs().hunger() - hunger) < 0.01F, "hunger should be read back");
        helper.assertTrue(Math.abs(animal.needs().thirst() - thirst) < 0.01F, "thirst should be read back");
        return animal;
    }

    private static boolean run(GameTestHelper helper, String command) {
        var worked = new AtomicBoolean();
        var server = helper.getLevel().getServer();
        CommandSourceStack source = server.createCommandSourceStack()
                .withLevel(helper.getLevel())
                .withPosition(at(helper))
                .withCallback((success, result) -> worked.set(success));
        server.getCommands().performPrefixedCommand(source, command);
        return worked.get();
    }

    private static Vec3 at(GameTestHelper helper) {
        return helper.absoluteVec(new Vec3(3.5, 1, 3.5));
    }
}
