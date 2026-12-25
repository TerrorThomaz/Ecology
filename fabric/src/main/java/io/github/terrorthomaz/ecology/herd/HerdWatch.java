package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.Herd;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.HerdWorld;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.phys.Vec3;

/** Shows players who ask for it what the animal they look at needs and what its herd is doing. */
public final class HerdWatch {
    private static final double DISTANCE = 48;
    /** About ten degrees to either side. */
    private static final double AIM = 0.985;

    private final Herds herds;
    private final Set<UUID> watching = new HashSet<>();

    public HerdWatch(Herds herds) {
        this.herds = herds;
    }

    public void register() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> watching.clear());
    }

    /** Switches the view on or off, and returns whether it is on now. */
    public boolean toggle(ServerPlayer player) {
        if (watching.remove(player.getUUID())) {
            return false;
        }
        watching.add(player.getUUID());
        return true;
    }

    private void tick(MinecraftServer server) {
        if (watching.isEmpty() || server.getTickCount() % 10 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (watching.contains(player.getUUID())) {
                player.sendOverlayMessage(Component.literal(describe(player)));
            }
        }
    }

    /** One line about the animal closest to where the player looks. */
    public String describe(ServerPlayer player) {
        HerdWorld world = herds.world(player.level());
        HerdAnimal best = null;
        double bestAim = AIM;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        if (world != null) {
            for (HerdAnimal animal : world.animals()) {
                Vec3 to = new Vec3(animal.x() - eye.x, animal.y() + 0.7 - eye.y, animal.z() - eye.z);
                double distance = to.length();
                double aim = to.dot(look) / Math.max(distance, 0.01);
                if (distance < DISTANCE && aim > bestAim) {
                    best = animal;
                    bestAim = aim;
                }
            }
        }
        Wolf dog = null;
        for (Wolf wolf : herds.pets().all()) {
            Vec3 to = wolf.position().add(0, 0.7, 0).subtract(eye);
            double aim = to.dot(look) / Math.max(to.length(), 0.01);
            if (wolf.level() == player.level() && to.length() < DISTANCE && aim > bestAim) {
                dog = wolf;
                bestAim = aim;
            }
        }
        if (dog != null) {
            Needs needs = herds.pets().find(dog).needs();
            return String.format(Locale.ROOT, "dog | hungry %.0f%%, thirsty %.0f%%", 100 * needs.hunger(), 100 * needs.thirst());
        }
        if (best == null) {
            return "Look at a sheep, cow, pig or wolf";
        }
        Needs needs = best.needs();
        Herd herd = best.herd();
        String group = herd == null ? "no herd yet"
                : "herd of " + herd.size() + ", " + switch (herd.activity()) {
                    case GRAZE -> "grazing";
                    case REST -> "resting";
                    case TRAVEL -> "moving on";
                    case DRINK -> "going to drink";
                    case HUNT -> "hunting";
                };
        if (best.isAfraid(player.level().getServer().getTickCount())) {
            group += ", afraid";
        } else if (best.leadsTheWay()) {
            group += ", goes its own way";
        }
        return String.format(Locale.ROOT, "%s: %s | hungry %.0f%%, thirsty %.0f%%, tired %.0f%%", best.species().key(),
                group, 100 * needs.hunger(), 100 * needs.thirst(), 100 * needs.tiredness());
    }
}
