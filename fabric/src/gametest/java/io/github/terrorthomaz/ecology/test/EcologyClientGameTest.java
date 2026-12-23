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
        }
    }
}
