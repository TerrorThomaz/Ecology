package io.github.terrorthomaz.ecology.mining;

import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.land.Nature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;

/**
 * Keeps a miner near its station when it does not dig. Minecraft moves a stroll that would end in solid rock up to the
 * first open place, so underground every walk leads higher, until the miner cannot get back and loses its job.
 */
final class StayNearGoal extends Goal {
    private static final float WALK_SPEED = 0.5F;
    /** The floor of a cave is uneven, but another cave lies farther up. */
    private static final int UP_OR_DOWN = 3;
    private static final int AROUND = 16;
    private static final int CLOSE_ENOUGH = 2;
    /** Looking for a way back takes long when there is none. */
    private static final int BETWEEN_TRIES = 100;

    private final Villager villager;
    private BlockPos goal;
    /** Lasts until it is there. Halfway down the stairs it is already on its level, but every stroll leads up again. */
    private boolean isReturning;
    private long nextTry;

    StayNearGoal(Villager villager) {
        this.villager = villager;
    }

    @Override
    public boolean canUse() {
        return Miners.isMiner(villager);
    }

    /** A stroll has to be stopped before its first step. */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) villager.level();
        Brain<Villager> brain = villager.getBrain();
        GlobalPos job = brain.getMemory(MemoryModuleType.JOB_SITE).orElse(null);
        boolean isOff = isOff(brain);
        if (job == null || job.dimension() != level.dimension() || villager.isTrading()
                || !isOff && !brain.isActive(Activity.WORK)) {
            return;
        }
        BlockPos station = job.pos();
        BlockPos here = villager.blockPosition();
        isReturning = isReturning && isOff && !here.closerThan(station, CLOSE_ENOUGH + 2);
        if (isReturning || !isOnLevel(here, station) || isOff && !isAround(here, station)) {
            // At work the villager's own brain and the digging bring it back.
            if (isOff) {
                isReturning = true;
                goBack(level, brain, station);
            }
            return;
        }
        brain.getMemory(MemoryModuleType.WALK_TARGET).map(walk -> walk.getTarget().currentBlockPosition())
                .filter(target -> !isOnLevel(target, station) || isOff && !isAround(target, station))
                .ifPresent(target -> brain.eraseMemory(MemoryModuleType.WALK_TARGET));
    }

    /** With a bell or a bed of its own, a villager goes where the players put those. */
    private static boolean isOff(Brain<Villager> brain) {
        return brain.isActive(Activity.IDLE)
                || brain.isActive(Activity.REST) && !brain.hasMemoryValue(MemoryModuleType.HOME);
    }

    private void goBack(ServerLevel level, Brain<Villager> brain, BlockPos station) {
        boolean isOnTheWay = brain.getMemory(MemoryModuleType.WALK_TARGET)
                .filter(walk -> walk.getTarget().currentBlockPosition().equals(goal)).isPresent();
        boolean foundNoWay = brain.hasMemoryValue(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        if (isOnTheWay || foundNoWay && level.getGameTime() < nextTry) {
            return;
        }
        nextTry = level.getGameTime() + BETWEEN_TRIES;
        goal = beside(level, station);
        if (goal == null) {
            return;
        }
        // Otherwise a failed try in its free time would cost the villager its job in the morning.
        brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(goal, WALK_SPEED, CLOSE_ENOUGH));
    }

    /** An open place next to the station. A walk to the station itself, which is solid, would end on the land above it. */
    private static BlockPos beside(ServerLevel level, BlockPos station) {
        if (!Nature.isReady(level, station, 1)) {
            return null;
        }
        LevelRock rock = new LevelRock(level);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos place = station.relative(side);
            if (rock.at(place.getX(), place.getY(), place.getZ()) == Kind.OPEN
                    && rock.at(place.getX(), place.getY() + 1, place.getZ()) == Kind.OPEN
                    && rock.hasFloor(place.getX(), place.getY(), place.getZ())) {
                return place;
            }
        }
        return null;
    }

    private static boolean isOnLevel(BlockPos pos, BlockPos station) {
        return Math.abs(pos.getY() - station.getY()) <= UP_OR_DOWN;
    }

    private static boolean isAround(BlockPos pos, BlockPos station) {
        return Math.max(Math.abs(pos.getX() - station.getX()), Math.abs(pos.getZ() - station.getZ())) <= AROUND;
    }
}
