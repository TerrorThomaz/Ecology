package io.github.terrorthomaz.ecology.client;

import net.fabricmc.api.ClientModInitializer;

/** Starts the player's side of the mod: looks and sounds only. It never decides what animals do. */
public final class EcologyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Nothing to show yet. The herd debug view is the first thing to register here.
    }
}
