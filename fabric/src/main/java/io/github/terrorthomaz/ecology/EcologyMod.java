package io.github.terrorthomaz.ecology;

import io.github.terrorthomaz.ecology.core.EcologySettings;
import io.github.terrorthomaz.ecology.core.SettingsFiles;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Starts the part of the mod that decides what animals do. It runs wherever the world runs. */
public final class EcologyMod implements ModInitializer {
    public static final String MOD_ID = "ecology";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static EcologySettings settings = EcologySettings.defaults();

    public static EcologySettings settings() {
        return settings;
    }

    @Override
    public void onInitialize() {
        settings = SettingsFiles.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID), LOGGER::warn);
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registries, environment) -> dispatcher.register(EcologyCommand.create()));
        LOGGER.info("Ecology started with {} of its features on", settings.features().size());
    }
}
