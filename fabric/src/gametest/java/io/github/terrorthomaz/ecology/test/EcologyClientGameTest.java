package io.github.terrorthomaz.ecology.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Opens the real game, joins a single-player world and asks for the mod's status like a player would. */
@SuppressWarnings("UnstableApiUsage")
public final class EcologyClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("time set day");
            // One row per species, all mixed close together, so that a picture shows them forming three herds.
            for (int i = 0; i < 18; i++) {
                String kind = List.of("sheep", "cow", "pig").get(i / 6);
                world.getServer().runCommand("execute as @a at @s run summon minecraft:" + kind + " ~"
                        + (i % 6 * 4 - 10) + " ~ ~" + (10 + i / 6 * 5));
            }
            world.getServer().runCommand("execute as @a at @s run tp @s ~ ~5 ~ 0 25");
            world.getServer().runCommand("gamemode spectator @a");
            context.waitTicks(20);
            context.takeScreenshot("herd-start");
            context.waitTicks(900);
            world.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ facing entity @e[type=cow,limit=1,sort=nearest]");
            context.runOnClient(client -> client.player.connection.sendCommand("ecology watch"));
            context.waitTicks(30);
            context.takeScreenshot("herd-later");
            // A hungry pack arrives. The pictures should show the herds running from it.
            for (int i = 0; i < 4; i++) {
                world.getServer().runCommand("execute at @e[type=sheep,limit=1] run summon minecraft:wolf ~" + (14 + i % 2 * 2) + " ~1 ~"
                        + i / 2 * 2 + " {\"fabric:attachments\":{\"ecology:needs\":{hunger:0.9f,thirst:0f,tiredness:0f}}}");
            }
            for (int i = 0; i < 8; i++) {
                context.waitTicks(40);
                world.getServer().runCommand("execute as @a at @e[type=wolf,limit=1] positioned ~-9 ~7 ~-9 run tp @s ~ ~ ~ facing entity @e[type=wolf,limit=1,sort=nearest]");
                context.waitTicks(5);
                context.takeScreenshot("hunt-" + i);
            }
            // A cow falls over and stays. The second one is an old corpse, which should lie there from the start.
            world.getServer().runCommand("kill @e[type=!player]");
            world.getServer().runCommand("execute as @a at @s run tp @s 0 200 0 0 35");
            world.getServer().runCommand("fill -8 196 -2 8 196 14 minecraft:grass_block");
            world.getServer().runCommand("summon minecraft:cow -2 197 6 {NoAI:1b,Tags:[\"victim\"]}");
            context.waitTicks(20);
            world.getServer().runCommand("kill @e[tag=victim]");
            world.getServer().runCommand("summon minecraft:cow 2 197 6 {Health:0f,\"fabric:attachments\":{\"ecology:corpse\":"
                    + "{pieces:[{id:\"minecraft:leather\",count:1}],rots_at:9999999L}}}");
            context.waitTicks(5);
            context.takeScreenshot("corpse-falling");
            context.waitTicks(60);
            context.takeScreenshot("corpse");
        }
    }
}
