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
            world.getServer().runCommand("execute as @a at @s run summon minecraft:sheep ^ ^ ^4");
            context.runOnClient(client -> client.player.connection.sendCommand("ecology"));
            context.waitTicks(20);
            context.takeScreenshot("ecology-test-world");
        }
    }
}
