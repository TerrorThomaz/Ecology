package io.github.terrorthomaz.ecology.test;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.Species;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;

/** Runs on a real Minecraft server. */
public final class EcologyGameTest {
    @GameTest
    public void settingsFilesExistAfterStart(GameTestHelper helper) {
        Path folder = FabricLoader.getInstance().getConfigDir().resolve(EcologyMod.MOD_ID);
        helper.assertTrue(Files.exists(folder.resolve("features.json")), "features.json should exist");
        for (Species animal : Species.values()) {
            helper.assertTrue(Files.exists(folder.resolve("species/" + animal.key() + ".json")),
                    animal.key() + ".json should exist");
        }
        helper.succeed();
    }

    @GameTest
    public void statusCommandRuns(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var succeeded = new AtomicBoolean();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withCallback((success, result) -> succeeded.set(success)),
                "ecology");
        helper.assertTrue(succeeded.get(), "/ecology should succeed");
        helper.succeed();
    }
}
