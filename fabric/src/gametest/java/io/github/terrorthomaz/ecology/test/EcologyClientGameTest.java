package io.github.terrorthomaz.ecology.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Opens the real game, joins a single-player world and asks for the mod's status like a player would. */
@SuppressWarnings("UnstableApiUsage")
public final class EcologyClientGameTest implements FabricClientGameTest {
    /** A glass-fronted tunnel with a miner at work, high in the air so that it is not in the way of the herds. */
    private static void showMiner(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("fill -10 200 -20 60 207 20 minecraft:stone");
        world.getServer().runCommand("fill -2 202 0 1 203 0 minecraft:air");
        world.getServer().runCommand("fill 3 202 0 3 203 0 minecraft:iron_ore");
        // The view goes into the rock from the south.
        world.getServer().runCommand("fill -3 202 1 1 204 8 minecraft:air");
        world.getServer().runCommand("setblock -1 202 0 minecraft:smithing_table");
        world.getServer().runCommand("setblock 1 204 3 minecraft:light");
        world.getServer().runCommand("gamerule minecraft:advance_time false");
        world.getServer().runCommand("time set 3000");
        world.getServer().runCommand("summon minecraft:villager 0.5 202 0.5 {VillagerData:{type:\"minecraft:plains\",profession:\"minecraft:none\",level:5}}");
        world.getServer().runCommand("gamemode spectator @a");
        world.getServer().runCommand("tp @a -1.5 202 4.5 -145 8");
        for (int i = 0; i < 6; i++) {
            context.waitTicks(60);
            context.takeScreenshot("miner-" + i);
        }
        // Half a day later, from the start of the tunnel.
        context.waitTicks(4000);
        world.getServer().runCommand("tp @a 1.5 201.8 0.5 -90 5");
        world.getServer().runCommand("effect give @a minecraft:night_vision infinite 0 true");
        context.waitTicks(20);
        context.takeScreenshot("miner-tunnel");
        world.getServer().runCommand("effect clear @a");
        world.getServer().runCommand("tp @a -1.5 202 4.5 -145 8");
        // One that stands still, to see it from the front.
        world.getServer().runCommand("summon minecraft:villager 0.5 202 1.8 {NoAI:1b,Rotation:[30f,0f],equipment:{mainhand:{id:\"minecraft:iron_pickaxe\"}},"
                + "Xp:1,VillagerData:{type:\"minecraft:plains\",profession:\"ecology:miner\",level:1}}");
        context.waitTicks(20);
        context.takeScreenshot("miner-front");
        world.getServer().runCommand("kill @e[type=villager]");
        world.getServer().runCommand("gamerule minecraft:advance_time true");
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runCommand("tp @a 0 ~ 0 0 0");
        world.getServer().runCommand("fill -10 200 -20 60 207 20 minecraft:air");
    }

    /** A beekeeper at a full hive, one that stands still to show its hat, and a golem with and without one. High in the air, like the miner. */
    private static void showBeekeeper(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("fill -10 200 -10 10 200 10 minecraft:grass_block");
        world.getServer().runCommand("fill -4 201 -4 4 201 -3 minecraft:poppy");
        world.getServer().runCommand("setblock 0 201 -1 minecraft:beehive[facing=south,honey_level=5]");
        world.getServer().runCommand("setblock 4 201 1 minecraft:honeycomb_block");
        world.getServer().runCommand("gamerule minecraft:advance_time false");
        world.getServer().runCommand("time set 3000");
        world.getServer().runCommand("summon minecraft:villager 3.5 201 2.5");
        world.getServer().runCommand("summon minecraft:villager -2.5 201 1.5 {NoAI:1b,Rotation:[-20f,0f],"
                + "Xp:1,VillagerData:{type:\"minecraft:plains\",profession:\"ecology:beekeeper\",level:1}}");
        world.getServer().runCommand("summon minecraft:villager -4.5 201 1.5 {NoAI:1b,Rotation:[160f,0f],"
                + "Xp:1,VillagerData:{type:\"minecraft:plains\",profession:\"ecology:beekeeper\",level:1}}");
        // Built against the honeycomb block, and out in the field.
        for (String place : List.of("3 201 1", "1 201 1")) {
            world.getServer().runCommand("setblock " + place + " minecraft:copper_block");
            world.getServer().runCommand("setblock " + place.replace("201", "202") + " minecraft:carved_pumpkin");
        }
        world.getServer().runCommand("item replace block 3 201 1 container.0 with minecraft:emerald 5");
        world.getServer().runCommand("gamemode spectator @a");
        world.getServer().runCommand("tp @a -1.5 202 5.5 180 12");
        for (int i = 0; i < 12; i++) {
            context.waitTicks(40);
            context.takeScreenshot("beekeeper-" + i);
        }
        // Three that stand still: one for each hat, and an ordinary golem.
        world.getServer().runCommand("kill @e[type=copper_golem]");
        List<String> jobs = List.of("beekeeper", "miner", "");
        for (int i = 0; i < jobs.size(); i++) {
            String hat = jobs.get(i).isEmpty() ? "" : ",\"fabric:attachments\":{\"ecology:helper\":{station:{dimension:\"minecraft:overworld\",pos:[I;4,201,1]},job:\""
                    + jobs.get(i) + "\"}}";
            world.getServer().runCommand("summon copper_golem " + (-2 + 1.5 * i) + " 201 3 {NoAI:1b,Rotation:[" + (20 - 20 * i) + "f,0f]" + hat + "}");
        }
        world.getServer().runCommand("tp @a -0.5 200.6 6 180 10");
        context.waitTicks(20);
        context.takeScreenshot("golem-hats");
        world.getServer().runCommand("kill @e[type=copper_golem]");
        world.getServer().runCommand("kill @e[type=villager]");
        world.getServer().runCommand("gamerule minecraft:advance_time true");
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runCommand("fill -10 200 -10 10 203 10 minecraft:air");
        world.getServer().runCommand("tp @a 0 ~ 0 0 0");
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("time set day");
            showBeekeeper(context, world);
            showMiner(context, world);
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
        }
    }
}
