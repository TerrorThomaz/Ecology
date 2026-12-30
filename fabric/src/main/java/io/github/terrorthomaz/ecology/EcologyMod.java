package io.github.terrorthomaz.ecology;

import io.github.terrorthomaz.ecology.beekeeping.Beekeepers;
import io.github.terrorthomaz.ecology.core.EcologySettings;
import io.github.terrorthomaz.ecology.core.Feature;
import io.github.terrorthomaz.ecology.core.SettingsFiles;
import io.github.terrorthomaz.ecology.herd.HerdWatch;
import io.github.terrorthomaz.ecology.herd.Herds;
import io.github.terrorthomaz.ecology.land.LivingLand;
import io.github.terrorthomaz.ecology.mining.Miners;
import io.github.terrorthomaz.ecology.villager.PaidChests;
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
    private static Herds herds;
    private static HerdWatch herdWatch;
    private static LivingLand livingLand;

    public static EcologySettings settings() {
        return settings;
    }

    /** The herds of the running server. */
    public static Herds herds() {
        return herds;
    }

    public static HerdWatch herdWatch() {
        return herdWatch;
    }

    /** The changing land, or null when it is switched off. */
    public static LivingLand livingLand() {
        return livingLand;
    }

    @Override
    public void onInitialize() {
        settings = SettingsFiles.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID), LOGGER::warn);
        livingLand = settings.isEnabled(Feature.LIVING_LAND) ? new LivingLand(settings.isEnabled(Feature.TREE_DEATH)) : null;
        if (livingLand != null) {
            livingLand.register();
        }
        herds = new Herds(settings, livingLand);
        herds.register();
        new Miners(settings.isEnabled(Feature.MINING), herds).register();
        new Beekeepers(settings.isEnabled(Feature.BEEKEEPING), herds).register();
        new PaidChests(settings.isEnabled(Feature.PAID_CHEST), herds).register();
        herdWatch = new HerdWatch(herds);
        herdWatch.register();
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registries, environment) -> dispatcher.register(EcologyCommand.create()));
        LOGGER.info("Ecology started with {} of its features on", settings.features().size());
    }
}
