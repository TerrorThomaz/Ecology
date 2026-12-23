package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Checks that the herd rules really move, feed and water sheep inside Minecraft. */
public final class HerdGameTest {
    /** Far enough apart that sheep from two tests do not become one herd. */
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
        HerdAnimal sheep = summon(helper, 0.9F, 0);
        helper.succeedWhen(() -> helper.assertTrue(sheep.needs().hunger() < 0.8F,
                "the sheep should eat, hunger: " + sheep.needs().hunger()));
    }

    @GameTest(maxTicks = 2_000, padding = APART)
    public void thirstySheepDrinks(GameTestHelper helper) {
        pen(helper);
        helper.setBlock(new BlockPos(5, 0, 5), Blocks.WATER);
        HerdAnimal sheep = summon(helper, 0, 0.9F);
        helper.succeedWhen(() -> helper.assertTrue(sheep.needs().thirst() < 0.2F,
                "the sheep should drink, thirst: " + sheep.needs().thirst()));
    }

    @GameTest(padding = APART)
    public void needsAreSavedWithTheAnimal(GameTestHelper helper) {
        summon(helper, 0.5F, 0.25F);
        // The command reads what Minecraft would write to disk.
        String needs = "\"fabric:attachments\".\"ecology:needs\"";
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(run(helper, "execute as @e[type=sheep,distance=..4,limit=1] if data entity @s "
                    + needs + ".thirst"), "thirst should be saved");
            helper.succeed();
        });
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

    /** Loads a sheep from saved data, so these tests also cover reading needs back. */
    private static HerdAnimal summon(GameTestHelper helper, float hunger, float thirst) {
        helper.assertTrue(run(helper, String.format(Locale.ROOT, "summon sheep ~ ~ ~ {\"fabric:attachments\":"
                + "{\"ecology:needs\":{hunger:%.2ff,thirst:%.2ff,tiredness:0f}}}", hunger, thirst)), "summon should work");
        List<Sheep> found = helper.getLevel().getEntitiesOfClass(Sheep.class,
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
