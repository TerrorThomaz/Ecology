package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Order;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Carries out the herd's orders. Minecraft's own goals for danger, breeding, following food and
 * following a parent have a higher priority and interrupt this one.
 */
final class HerdGoal extends Goal {
    private static final double STEEPEST_DROP = 3;

    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private final Herds herds;
    private final LeaveWaterGoal leavingWater;
    private final Goal eating;
    private final Goal fighting;
    /** The one that is busy with the current order, or null for a walk. */
    private Goal action;

    private int seenOrder;

    HerdGoal(PathfinderMob mob, HerdAnimal animal, Herds herds, LeaveWaterGoal leavingWater) {
        this.leavingWater = leavingWater;
        this.mob = mob;
        this.animal = animal;
        this.herds = herds;
        this.eating = eating(mob, animal);
        this.fighting = new FightGoal(mob, animal);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** For grazers this is Minecraft's own eating, with its rules about changing the ground. */
    static Goal eating(PathfinderMob mob, HerdAnimal animal) {
        return animal.species() == Species.PIG ? new RootGoal(mob) : new EatBlockGoal(mob);
    }

    @Override
    public boolean canUse() {
        return animal.orderNumber() != seenOrder
                && animal.order().kind() != Order.Kind.STAY
                && !leavingWater.isNeeded()
                && !mob.isLeashed()
                && !mob.isVehicle()
                && !mob.isPassenger();
    }

    @Override
    public void start() {
        seenOrder = animal.orderNumber();
        Order order = animal.order();
        action = switch (order.kind()) {
            case EAT -> eating;
            case FIGHT -> fighting;
            default -> null;
        };
        if (action != null) {
            action.start();
            return;
        }
        long started = System.nanoTime();
        if (order.isExact()) {
            // Two blocks away is close enough, because the spot itself may be taken.
            walk(mob.getNavigation().createPath(BlockPos.containing(order.x(), order.y(), order.z()), 2), order.speed());
            herds.charge(System.nanoTime() - started);
            return;
        }
        Vec3 wish = new Vec3(order.x(), mob.getY(), order.z());
        int reach = Math.max(3, (int) Math.ceil(wish.distanceTo(mob.position())));
        Vec3 ground = LandRandomPos.getPosTowards(mob, reach, 4, wish);
        if (ground != null && isSafe(ground)) {
            walk(mob.getNavigation().createPath(ground.x, ground.y, ground.z, 1), order.speed());
        }
        herds.charge(System.nanoTime() - started);
    }

    private void walk(Path path, double speed) {
        // An animal that is about to starve or die of thirst takes the jump, because it may be trapped already.
        boolean desperate = animal.needs().hunger() > 0.95F || animal.needs().thirst() > 0.95F;
        if (path != null && !crossesFence(path) && (desperate || canWalkBack(path))) {
            mob.getNavigation().moveTo(path, speed);
        }
    }

    /** On a slope an animal can step over a fence from the higher side. The herd rules never send it there. */
    private boolean crossesFence(Path path) {
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            BlockPos feet = path.getNodePos(i);
            if (LevelLand.isFence(mob.level().getBlockState(feet)) || LevelLand.isFence(mob.level().getBlockState(feet.below()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Minecraft lets animals drop three blocks but climb only one. A herd that follows such a route
     * ends up trapped in a steep pond or on a ledge.
     */
    private boolean canWalkBack(Path path) {
        int height = mob.blockPosition().getY();
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            int next = path.getNodePos(i).getY();
            if (height - next > 1) {
                return false;
            }
            height = next;
        }
        return true;
    }

    /** A whole herd that walks along a cliff or into a cave ends up pushing its members off a ledge. */
    private boolean isSafe(Vec3 ground) {
        double drop = mob.getY() - ground.y;
        boolean entersCave = drop >= 1 && isOutside(mob.position()) && !isOutside(ground);
        BlockPos feet = BlockPos.containing(ground);
        return drop < STEEPEST_DROP && !entersCave && !Danger.isBeside(mob.level(), feet)
                && !Danger.isStream(mob.level(), feet);
    }

    private boolean isOutside(Vec3 pos) {
        BlockPos block = BlockPos.containing(pos);
        return mob.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, block.getX(), block.getZ())
                <= block.getY() + 1;
    }

    @Override
    public boolean canContinueToUse() {
        if (action == eating && animal.isAfraid(mob.level().getServer().getTickCount())) {
            // No mouthful of grass is worth waiting for a wolf.
            return false;
        }
        if (action != null) {
            return action.canContinueToUse();
        }
        return animal.orderNumber() == seenOrder && !leavingWater.isNeeded() && !mob.getNavigation().isDone();
    }

    @Override
    public void tick() {
        if (action == fighting) {
            action.tick();
        } else if (action == eating) {
            // Only sheep have an eating animation. The others at least lower their heads.
            Vec3 look = mob.getLookAngle();
            mob.getLookControl().setLookAt(mob.getX() + look.x, mob.getY(), mob.getZ() + look.z);
            eating.tick();
        }
    }

    @Override
    public void stop() {
        if (action == fighting) {
            action.stop();
        } else if (action == eating) {
            // Only a meal that was not interrupted counts.
            if (!eating.canContinueToUse()) {
                herds.finishedMeal(mob, animal);
            }
            eating.stop();
        } else {
            mob.getNavigation().stop();
        }
    }
}
