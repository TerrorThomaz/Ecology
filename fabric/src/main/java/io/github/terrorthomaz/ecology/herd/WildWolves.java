package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NonTameRandomTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.turtle.Turtle;
import net.minecraft.world.entity.animal.wolf.Wolf;

/** Makes wild wolves hunt because they are hungry, as a pack. Tamed wolves stay as Minecraft made them. */
final class WildWolves {
    private static final int SMALL_PREY_PRIORITY = 5;
    private static final int STROLL_PRIORITY = 8;
    /** A rabbit or a fox is only a snack for a pack. */
    static final float SNACK = 0.5F;
    private static final float WANTS_SNACK = 0.3F;

    private WildWolves() {
    }

    /** Replaces the attacks on any sheep in sight, which happen whether a wolf is hungry or not. */
    static void takeOver(Wolf wolf, HerdAnimal animal) {
        removeHunting(wolf);
        wolf.targetSelector.addGoal(SMALL_PREY_PRIORITY, new NonTameRandomTargetGoal<>(wolf, Animal.class, false,
                (target, level) -> isSmallPrey(target) && animal.needs().hunger() > WANTS_SNACK));
        wolf.targetSelector.addGoal(SMALL_PREY_PRIORITY + 1,
                new NonTameRandomTargetGoal<>(wolf, Turtle.class, false, Turtle.BABY_ON_LAND_SELECTOR));
    }

    /** A wolf that was tamed belongs to its owner from now on. */
    static void release(Wolf wolf) {
        removeHunting(wolf);
        wolf.getGoalSelector().addGoal(STROLL_PRIORITY, new WaterAvoidingRandomStrollGoal(wolf, 1.0));
    }

    private static void removeHunting(Wolf wolf) {
        wolf.targetSelector.removeAllGoals(goal -> goal instanceof NonTameRandomTargetGoal);
    }

    static boolean isSmallPrey(LivingEntity target) {
        return target instanceof Rabbit || target instanceof Fox;
    }

    /** Points a wolf at the animal its pack has chosen, and calls it off when the hunt is over. */
    static void updateTarget(Wolf wolf, HerdAnimal animal, Herds herds) {
        LivingEntity target = wolf.getTarget();
        if (animal.prey() != null) {
            Entity prey = wolf.level().getEntity(animal.prey().id());
            if (prey instanceof LivingEntity living && living.isAlive() && target != living
                    && wolf.distanceToSqr(living) < 24 * 24) {
                wolf.setTarget(living);
            }
        } else if (target != null && herds.find(target) != null) {
            wolf.stopBeingAngry();
            wolf.setTarget(null);
        }
    }
}
