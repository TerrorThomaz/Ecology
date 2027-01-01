package io.github.terrorthomaz.ecology.villager;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;

/** A villager without a golem brings what was paid for to the copper chest itself, and interrupts its work for that. */
final class DeliverGoal extends Goal {
    private static final int BETWEEN_LOOKS = 100;
    /** After a chest that it could not get to. */
    private static final int BETWEEN_TRIES = 1_200;
    private static final int PACKING_TICKS = 40;

    private final Villager villager;
    private final PaidChests chests;
    private final Walk walk;
    private BlockPos chest;
    private BlockPos stand;
    private long nextLook;
    private int packed;

    DeliverGoal(Villager villager, PaidChests chests) {
        this.villager = villager;
        this.chests = chests;
        walk = new Walk(villager);
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (level().getGameTime() < nextLook) {
            return false;
        }
        BlockPos station = stationAtWork();
        if (station == null) {
            return false;
        }
        nextLook = level().getGameTime() + BETWEEN_LOOKS;
        long started = System.nanoTime();
        Shop shop = Shop.at(level(), station);
        if (shop != null && shop.canBuyFrom(villager) && !PaidChests.hasHelper(level(), station)) {
            chest = shop.place();
            stand = Walk.placeBeside(villager, chest, 1);
        }
        chests.charge(System.nanoTime() - started);
        return stand != null;
    }

    @Override
    public boolean canContinueToUse() {
        return stand != null && stationAtWork() != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private ServerLevel level() {
        return (ServerLevel) villager.level();
    }

    private BlockPos stationAtWork() {
        Job job = Job.of(villager);
        return job == null ? null : job.stationAtWork(villager);
    }

    @Override
    public void start() {
        walk.begin();
        packed = 0;
    }

    @Override
    public void stop() {
        stand = null;
        walk.stop();
    }

    @Override
    public void tick() {
        BlockPos station = stationAtWork();
        // Minecraft asks only every other tick whether to go on, but calls this every tick.
        if (stand == null || station == null) {
            return;
        }
        if (!villager.blockPosition().equals(stand)) {
            if (!walk.goOn(stand)) {
                nextLook = level().getGameTime() + BETWEEN_TRIES;
                stand = null;
            }
            return;
        }
        walk.standAndLookAt(chest);
        if (++packed < PACKING_TICKS) {
            return;
        }
        // Someone may have moved the chest or taken the emeralds back in the meantime.
        Shop shop = Shop.at(level(), station);
        while (shop != null && shop.canBuyFrom(villager)) {
            shop.put(shop.buyFrom(villager));
        }
        stand = null;
    }
}
