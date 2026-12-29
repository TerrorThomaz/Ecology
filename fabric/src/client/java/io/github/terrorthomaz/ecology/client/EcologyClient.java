package io.github.terrorthomaz.ecology.client;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.entity.animal.cow.Cow;

/** Starts the player's side of the mod: looks and sounds only. It never decides what animals do. */
public final class EcologyClient implements ClientModInitializer {
    /** Long enough for a dead animal to have fallen over. */
    private static final int LIES_STILL = 21;

    /** Cows that came into view since the last tick. */
    private final List<Cow> arrived = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Cow cow) {
                arrived.add(cow);
            }
        });
        // An old corpse should already lie there, instead of falling over each time a player comes near.
        ClientTickEvents.END_LEVEL_TICK.register(level -> {
            arrived.stream().filter(Cow::isDeadOrDying).forEach(cow -> cow.deathTime = LIES_STILL);
            arrived.clear();
        });
    }
}
