package io.github.terrorthomaz.ecology.villager;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;

/** Brings a villager to its work. Its own brain does the walking, so that it opens doors and flees like any other. */
public final class Walk {
    private static final float SPEED = 0.5F;
    /** Enough to cross the largest mine. */
    private static final int LONGEST = 600;
    /** Standing in one place this long on the way means that there is no way. */
    private static final int LONGEST_WAIT = 100;

    private final Villager villager;
    private int walked;
    private int waited;
    private BlockPos lastPlace;

    public Walk(Villager villager) {
        this.villager = villager;
    }

    /** Before setting off to another place. */
    public void begin() {
        walked = 0;
        waited = 0;
    }

    /** One step on the way. Returns false when there seems to be no way. */
    public boolean goOn(BlockPos stand) {
        Brain<Villager> brain = villager.getBrain();
        waited = villager.blockPosition().equals(lastPlace) ? waited + 1 : 0;
        lastPlace = villager.blockPosition();
        if (++walked > LONGEST || waited > LONGEST_WAIT) {
            // Without this the villager would give up its job after a while.
            brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            return false;
        }
        boolean isOnTheWay = brain.getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk -> walk.getTarget().currentBlockPosition().equals(stand)).isPresent();
        if (!isOnTheWay) {
            brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(stand, SPEED, 0));
        }
        return true;
    }

    /** Otherwise the villager would stroll off to its workstation in the middle of its work. */
    public void standAndLookAt(BlockPos work) {
        stop();
        villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(work));
    }

    public void stop() {
        villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }
}
