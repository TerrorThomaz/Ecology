package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Order;
import java.util.EnumSet;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;

/**
 * Carries out the herd's orders. Minecraft's own goals for danger, breeding, following food and
 * following a parent have a higher priority and interrupt this one.
 */
final class HerdGoal extends Goal {
    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private final Herds herds;
    /** Minecraft's own eating, for its animation and for its rules about changing the ground. */
    private final EatBlockGoal eating;

    private int seenOrder;
    private boolean ate;

    HerdGoal(PathfinderMob mob, HerdAnimal animal, Herds herds) {
        this.mob = mob;
        this.animal = animal;
        this.herds = herds;
        this.eating = new EatBlockGoal(mob);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return animal.orderNumber() != seenOrder
                && animal.order().kind() != Order.Kind.STAY
                && !mob.isLeashed()
                && !mob.isVehicle()
                && !mob.isPassenger();
    }

    @Override
    public void start() {
        seenOrder = animal.orderNumber();
        ate = false;
        Order order = animal.order();
        if (order.kind() == Order.Kind.EAT) {
            eating.start();
            ate = true;
            return;
        }
        long started = System.nanoTime();
        Vec3 wish = new Vec3(order.x(), mob.getY(), order.z());
        int reach = Math.max(3, (int) Math.ceil(wish.distanceTo(mob.position())));
        Vec3 ground = LandRandomPos.getPosTowards(mob, reach, 4, wish);
        if (ground != null) {
            mob.getNavigation().moveTo(ground.x, ground.y, ground.z, order.speed());
        }
        herds.charge(System.nanoTime() - started);
    }

    @Override
    public boolean canContinueToUse() {
        if (ate) {
            return eating.canContinueToUse();
        }
        return animal.orderNumber() == seenOrder && !mob.getNavigation().isDone();
    }

    @Override
    public void tick() {
        if (ate) {
            eating.tick();
        }
    }

    @Override
    public void stop() {
        if (ate) {
            // Only a meal that was not interrupted counts.
            if (!eating.canContinueToUse()) {
                animal.finishedMeal();
            }
            eating.stop();
        } else {
            mob.getNavigation().stop();
        }
    }
}
