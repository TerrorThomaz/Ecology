package io.github.terrorthomaz.ecology.test;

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
            // Two rows of six, so that a picture shows them forming one herd.
            for (int i = 0; i < 12; i++) {
                world.getServer().runCommand("execute as @a at @s run summon minecraft:sheep ~"
                        + (i % 6 * 4 - 10) + " ~ ~" + (12 + i / 6 * 10));
            }
            world.getServer().runCommand("execute as @a at @s run tp @s ~ ~5 ~ 0 25");
            world.getServer().runCommand("gamemode spectator @a");
            context.waitTicks(20);
            context.takeScreenshot("herd-start");
            context.waitTicks(900);
            context.runOnClient(client -> client.player.connection.sendCommand("ecology"));
            context.waitTicks(20);
            context.takeScreenshot("herd-later");
        }
    }
}
