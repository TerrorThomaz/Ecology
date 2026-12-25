package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Needs;
import io.github.terrorthomaz.ecology.core.herd.Pet;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;

/** Lets players care for an animal: its favourite food fills it, and it drinks from a water bucket. */
final class HandFeeding {
    /** Below this an animal is not interested. */
    private static final float WANTS_FOOD = 0.1F;
    private static final float WANTS_WATER = 0.1F;

    private final Herds herds;

    HandFeeding(Herds herds) {
        this.herds = herds;
    }

    void register() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> use(player, hand, entity));
    }

    private InteractionResult use(Player player, InteractionHand hand, Entity entity) {
        boolean pet = entity instanceof Wolf wolf && wolf.isTame();
        if (player.isSpectator() || !(entity instanceof Animal mob) || !mob.isAlive() || !pet && !Herds.isGrazer(mob)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        boolean water = stack.is(Items.WATER_BUCKET);
        if (!(mob.level() instanceof ServerLevel level)) {
            // The game window does not know the needs. It must not pour the water out, though.
            return water ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        Needs needs = needsOf(mob);
        if (water) {
            if (needs != null && needs.thirst() > WANTS_WATER) {
                herds.setNeeds(mob, needs.afterDrink());
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, Items.BUCKET.getDefaultInstance()));
                level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_DRINK.value(), mob.getSoundSource(), 1, 1);
            }
            return InteractionResult.SUCCESS;
        }
        if (needs == null || !mob.isFood(stack) || needs.hunger() <= WANTS_FOOD) {
            return InteractionResult.PASS;
        }
        herds.setNeeds(mob, needs.afterHandFeeding());
        // Minecraft takes the food itself when it makes the animal heal, breed or grow.
        boolean heals = pet && mob.getHealth() < mob.getMaxHealth();
        if (heals || mob.canAgeUp() || mob.getAge() == 0 && mob.canFallInLove()) {
            return InteractionResult.PASS;
        }
        stack.consume(1, player);
        level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_EAT.value(), mob.getSoundSource(), 1, 1);
        return InteractionResult.SUCCESS;
    }

    private Needs needsOf(Animal mob) {
        HerdAnimal animal = herds.find(mob);
        Pet pet = herds.pets().find(mob);
        // A wolf that was tamed just now is still in the herds for a moment.
        return pet != null ? pet.needs() : animal != null ? animal.needs() : null;
    }
}
