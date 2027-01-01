package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

/** A cow or pig that charges at a wolf. One hit, and then the herd rules decide again. */
final class FightGoal extends Goal {
    private static final float COW_DAMAGE = 2;
    private static final float PIG_DAMAGE = 1;
    private static final double PUSH = 0.7;
    private static final int LONGEST_CHARGE = 30;
    private static final double SPEED = 1.5;
    private static final double LAST_STEP = 2.5;

    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private LivingEntity enemy;
    private int ticksLeft;

    FightGoal(PathfinderMob mob, HerdAnimal animal) {
        this.mob = mob;
        this.animal = animal;
    }

    @Override
    public boolean canUse() {
        return true;
    }

    @Override
    public void start() {
        Entity threat = animal.threat() == null ? null : mob.level().getEntity(animal.threat().id());
        enemy = threat instanceof LivingEntity living && living.isAlive() ? living : null;
        ticksLeft = adjustedTickDelay(LONGEST_CHARGE);
        if (enemy != null) {
            mob.getNavigation().moveTo(enemy, SPEED);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return enemy != null && enemy.isAlive() && ticksLeft > 0;
    }

    @Override
    public void tick() {
        ticksLeft--;
        // Goals get one tick before they are asked whether they can continue.
        if (enemy == null || !enemy.isAlive()) {
            return;
        }
        mob.getLookControl().setLookAt(enemy);
        if (mob.isWithinMeleeAttackRange(enemy) && mob.level() instanceof ServerLevel level) {
            float damage = animal.species() == Species.COW ? COW_DAMAGE : PIG_DAMAGE;
            var source = mob.damageSources().mobAttack(mob);
            if (enemy.hurtServer(level, source, damage)) {
                enemy.knockback(PUSH, mob.getX() - enemy.getX(), mob.getZ() - enemy.getZ(), source, damage);
            }
            ticksLeft = 0;
        } else if (mob.getNavigation().isDone() && mob.distanceToSqr(enemy) < LAST_STEP * LAST_STEP) {
            // A path ends in the block next to the enemy, and that can be just too far away to hit it.
            mob.getMoveControl().setWantedPosition(enemy.getX(), enemy.getY(), enemy.getZ(), SPEED);
        }
    }

    @Override
    public void stop() {
        enemy = null;
        mob.getNavigation().stop();
    }
}
