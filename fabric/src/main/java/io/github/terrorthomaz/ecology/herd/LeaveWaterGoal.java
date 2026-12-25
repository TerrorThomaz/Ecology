package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.HerdWorld;
import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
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
    /** Long enough to swim across a wide river. */
    private static final int LONGEST_SWIM = 600;
    private static final int LEG = 8;

    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private final Herds herds;
    private int retryAt;
    /** When it last stood on land. */
    private int dryAt;
    /** What is left of a longer way out, or null when the shore is close. */
    private List<Spot> way;
    private Path path;

    LeaveWaterGoal(PathfinderMob mob, HerdAnimal animal, Herds herds) {
        this.mob = mob;
        this.animal = animal;
        this.herds = herds;
        this.dryAt = mob.tickCount;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    boolean isNeeded() {
        if (!mob.isInWater()) {
            if (mob.onGround()) {
                dryAt = mob.tickCount;
            }
            return false;
        }
        // Whatever it was up to, by now it is stuck.
        return mob.tickCount - dryAt > LONGEST_SWIM || !animal.isDrinking() && !animal.isUnderway();
    }

    @Override
    public boolean canUse() {
        if (mob.tickCount < retryAt || mob.isVehicle() || mob.isPassenger() || !isNeeded()) {
            return false;
        }
        retryAt = mob.tickCount + RETRY_TICKS;
        long started = System.nanoTime();
        HerdWorld world = herds.world((ServerLevel) mob.level());
        way = null;
        BlockPos shore = closestShore();
        path = shore == null || !world.isRoomy(shore.getX(), shore.getZ()) ? null : mob.getNavigation().createPath(shore, 0);
        if (path != null && (!path.canReach() || entersStream(path))) {
            path = null;
        }
        if (path == null) {
            way = world.wayOut(mob.getX(), mob.getZ(), mob.level().getServer().getTickCount());
            nextLeg();
        }
        if (path == null) {
            // Nothing found, so the herd may have a better idea for a while.
            dryAt = mob.tickCount;
        }
        herds.charge(System.nanoTime() - started);
        return path != null;
    }

    /** Minecraft only finds short ways by itself, so a long one is done in parts. */
    private void nextLeg() {
        path = null;
        if (way == null) {
            return;
        }
        int closest = 0;
        for (int i = 1; i < way.size(); i++) {
            if (way.get(i).distanceTo(mob.getX(), mob.getZ()) < way.get(closest).distanceTo(mob.getX(), mob.getZ())) {
                closest = i;
            }
        }
        if (closest == way.size() - 1) {
            way = null;
            return;
        }
        Spot end = way.get(Math.min(closest + LEG, way.size() - 1));
        path = mob.getNavigation().createPath(BlockPos.containing(end.x(), end.y(), end.z()), 0);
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
        if (way != null && mob.getNavigation().isDone()) {
            nextLeg();
            if (path != null) {
                mob.getNavigation().moveTo(path, 1.0);
            }
        }
        return !mob.getNavigation().isDone();
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
