package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.Herd;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

/**
 * Brings an animal back to land once it has had its drink. Minecraft only keeps it afloat, and an animal
 * that stays in the water cannot eat and keeps its herd at the shore.
 */
final class LeaveWaterGoal extends Goal {
    private static final int DISTANCE = 12;
    private static final int RETRY_TICKS = 40;

    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private final Herds herds;
    private int retryAt;
    private Path path;

    LeaveWaterGoal(PathfinderMob mob, HerdAnimal animal, Herds herds) {
        this.mob = mob;
        this.animal = animal;
        this.herds = herds;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    static boolean isNeeded(PathfinderMob mob, HerdAnimal animal) {
        boolean drinking = animal.herd() != null && animal.herd().activity() == Herd.Activity.DRINK
                && animal.needs().thirst() > 0.1F;
        return mob.isInWater() && !drinking;
    }

    @Override
    public boolean canUse() {
        if (mob.tickCount < retryAt || mob.isVehicle() || mob.isPassenger() || !isNeeded(mob, animal)) {
            return false;
        }
        retryAt = mob.tickCount + RETRY_TICKS;
        long started = System.nanoTime();
        BlockPos shore = closestShore();
        path = shore == null ? null : mob.getNavigation().createPath(shore, 0);
        if (path != null && entersStream(path)) {
            path = null;
        }
        herds.charge(System.nanoTime() - started);
        return path != null;
    }

    /**
     * The closest safe block to stand on, preferably away from streams. A bank of one block can be climbed
     * from the water, a higher one is a wall.
     */
    private BlockPos closestShore() {
        BlockPos feet = mob.blockPosition();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-DISTANCE, 0, -DISTANCE), feet.offset(DISTANCE, 2, DISTANCE))) {
            double distance = Math.sqrt(pos.distSqr(feet));
            if (distance >= bestDistance || !isLand(pos)) {
                continue;
            }
            if (Danger.isBesideStream(mob.level(), pos)) {
                distance += DISTANCE;
            }
            if (distance < bestDistance) {
                best = pos.immutable();
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Swimming from still water into a stream only makes things worse. */
    private boolean entersStream(Path path) {
        if (Danger.isStream(mob.level(), mob.blockPosition())) {
            return false;
        }
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            if (Danger.isStream(mob.level(), path.getNodePos(i))) {
                return true;
            }
        }
        return false;
    }

    private boolean isLand(BlockPos pos) {
        Level level = mob.level();
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState ground = level.getBlockState(pos.below());
        return ground.getFluidState().isEmpty()
                && ground.isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !Danger.isBeside(level, pos);
    }

    @Override
    public void start() {
        mob.getNavigation().moveTo(path, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return !mob.getNavigation().isDone();
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
