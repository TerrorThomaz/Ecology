package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.LifeEvent;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import io.github.terrorthomaz.ecology.core.herd.Pet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * Tamed wolves need food and water too. They eat what they are given and what they catch, and drink when there
 * is water next to them. For the rest they stay as Minecraft made them. Time only passes where they are loaded.
 */
public final class Pets {
    private static final int TURN = 100;
    private static final float WANTS_WATER = 0.4F;
    /** From here a dog whines now and then, so that its owner notices in time. */
    private static final float WHINES = 0.8F;
    private static final int WHINE_CHANCE = 6;

    /** Every loaded wolf, because a wild one can be tamed at any moment. */
    private final Set<Wolf> wolves = new HashSet<>();
    private final Map<Wolf, Pet> pets = new HashMap<>();

    void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Wolf wolf) {
                wolves.add(wolf);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            wolves.remove(entity);
            pets.remove(entity);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
            Pet hunter = source.getEntity() == null ? null : find(source.getEntity());
            if (hunter != null) {
                hunter.ate(meat(victim));
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            wolves.clear();
            pets.clear();
        });
    }

    /** The needs of a tamed wolf, or null for anything else. */
    public Pet find(Entity entity) {
        if (!(entity instanceof Wolf wolf) || !wolf.isTame() || !wolves.contains(wolf)) {
            return null;
        }
        // It keeps the hunger it had when it was still wild.
        return pets.computeIfAbsent(wolf, tamed -> new Pet(Species.WOLF, tamed.getAttachedOrElse(Herds.NEEDS, Needs.START)));
    }

    List<Wolf> all() {
        return wolves.stream().filter(Wolf::isTame).toList();
    }

    private static float meat(LivingEntity victim) {
        return Herds.isGrazer(victim) ? 1 : WildWolves.isSmallPrey(victim) ? WildWolves.SNACK : 0;
    }

    private void tick(MinecraftServer server) {
        if (server.getTickCount() % TURN != 0) {
            return;
        }
        for (Wolf wolf : all()) {
            Pet pet = find(wolf);
            ServerLevel level = (ServerLevel) wolf.level();
            if (!wolf.isAlive() || !level.isPositionEntityTicking(wolf.blockPosition())) {
                continue;
            }
            LifeEvent.Kind kind = pet.live(TURN, wolf.isInSittingPose());
            if (pet.needs().thirst() > WANTS_WATER && new LevelLand(level, false).canDrinkAt(wolf.blockPosition())) {
                pet.setNeeds(pet.needs().afterDrink());
            }
            wolf.setAttached(Herds.NEEDS, pet.needs());
            if (Math.max(pet.needs().hunger(), pet.needs().thirst()) > WHINES && wolf.getRandom().nextInt(WHINE_CHANCE) == 0) {
                wolf.getSoundSet().whineSound().ifPresent(whine ->
                        level.playSound(null, wolf.blockPosition(), whine.value(), wolf.getSoundSource(), 0.6F, 1));
            }
            if (kind != null) {
                LifeEvents.changeHealth(level, wolf, kind);
            }
        }
    }
}
