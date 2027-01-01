package io.github.terrorthomaz.ecology.villager;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Brings a villager or its golem to its work. Its own brain does the walking, so that it opens doors and flees like any other. */
public final class Walk {
    private static final float VILLAGER_SPEED = 0.5F;
    /** Enough to cross the largest mine. */
    private static final int LONGEST = 600;
    /** Standing in one place this long on the way means that there is no way. */
    private static final int LONGEST_WAIT = 100;

    private final PathfinderMob walker;
    private final float speed;
    private int walked;
    private int waited;
    private BlockPos lastPlace;

    public Walk(PathfinderMob villager) {
        this(villager, VILLAGER_SPEED);
    }

    Walk(PathfinderMob walker, float speed) {
        this.walker = walker;
        this.speed = speed;
    }

    /** Before setting off to another place. */
    public void begin() {
        walked = 0;
        waited = 0;
    }

    /** One step on the way. Returns false when there seems to be no way. */
    public boolean goOn(BlockPos stand) {
        Brain<?> brain = walker.getBrain();
        waited = walker.blockPosition().equals(lastPlace) ? waited + 1 : 0;
        lastPlace = walker.blockPosition();
        if (++walked > LONGEST || waited > LONGEST_WAIT) {
            // Without this the villager would give up its job after a while.
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            return false;
        }
        boolean isOnTheWay = brain.getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk -> walk.getTarget().currentBlockPosition().equals(stand)).isPresent();
        if (!isOnTheWay) {
            brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(stand, speed, 0));
        }
        return true;
    }

    /** Otherwise the villager would stroll off to its workstation in the middle of its work. */
    public void standAndLookAt(BlockPos work) {
        stop();
        walker.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(work));
    }

    public void stop() {
        walker.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    /**
     * The nearest place next to a block, or lower, where someone can stand to work on it. Null when there is none.
     *
     * @param reachUp how far the block may be above the feet
     */
    public static BlockPos placeBeside(PathfinderMob walker, BlockPos work, int reachUp) {
        return BlockPos.betweenClosedStream(work.offset(-1, -reachUp, -1), work.offset(1, 0, 1)).map(BlockPos::immutable)
                .filter(feet -> canStand(walker.level(), feet))
                .min(Comparator.comparingDouble(feet -> feet.distSqr(walker.blockPosition()))).orElse(null);
    }

    private static boolean canStand(Level level, BlockPos feet) {
        BlockPos floor = feet.below();
        return isOpen(level, feet) && isOpen(level, feet.above()) && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private static boolean isOpen(Level level, BlockPos pos) {
        BlockState block = level.getBlockState(pos);
        return block.getFluidState().isEmpty() && !block.is(BlockTags.FIRE) && block.getCollisionShape(level, pos).isEmpty();
    }
}
