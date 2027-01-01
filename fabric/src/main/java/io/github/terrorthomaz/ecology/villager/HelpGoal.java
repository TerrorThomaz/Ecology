package io.github.terrorthomaz.ecology.villager;

import io.github.terrorthomaz.ecology.land.Nature;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

/** A golem with a hat fetches what was paid for from its villager and puts it in the copper chest. */
final class HelpGoal extends Goal {
    private static final float SPEED = 1;
    private static final int BETWEEN_LOOKS = 40;
    /** After a place that it could not get to. */
    private static final int BETWEEN_TRIES = 400;
    /** Keeps Minecraft's own carrying from copper chests to other chests away, for as long as the golem has a hat. */
    private static final int NO_CARRYING = 100;
    private static final double NEAR = 2.5;
    /** It strolls around while there is nothing to do. Without this it would end up far away, where nothing moves. */
    private static final int STAYS_AROUND = 6;
    /** Taking something over, and putting it in the chest, as long as Minecraft shows the golem doing that. */
    private static final int HANDLING_TICKS = 60;
    private static final int SOUND_TICK = 9;

    private final CopperGolem golem;
    private final PaidChests chests;
    private final Walk walk;
    private Villager villager;
    private BlockPos stand;
    private Container open;
    private long nextLook;
    private int handled;

    HelpGoal(CopperGolem golem, PaidChests chests) {
        this.golem = golem;
        this.chests = chests;
        walk = new Walk(golem, SPEED);
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** An ordinary golem never gets past this. */
    @Override
    public boolean canUse() {
        return Helper.of(golem) != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private ServerLevel level() {
        return (ServerLevel) golem.level();
    }

    @Override
    public void start() {
        // Miners work under the ground.
        if (golem.getNavigation() instanceof GroundPathNavigation legs) {
            legs.setCanPathToTargetsBelowSurface(true);
        }
    }

    @Override
    public void stop() {
        rest(0);
    }

    @Override
    public void tick() {
        Helper helper = Helper.of(golem);
        if (helper == null) {
            return;
        }
        BlockPos station = helper.station().pos();
        boolean isHere = helper.station().dimension() == level().dimension();
        if (isHere && !Nature.isReady(level(), station)) {
            return;
        }
        Job job = isHere ? Job.at(level().getBlockState(station)) : null;
        if (job == null || !job.name().equals(helper.job())) {
            // Its workplace is gone, so it becomes an ordinary golem again.
            rest(0);
            golem.getBrain().eraseMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS);
            Helper.dismiss(golem);
            return;
        }
        golem.getBrain().setMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS, NO_CARRYING);
        if (villager != null) {
            fetch(station);
        } else if (stand != null) {
            bring(station);
        } else if (level().getGameTime() >= nextLook) {
            long started = System.nanoTime();
            nextLook = level().getGameTime() + BETWEEN_LOOKS;
            findWork(station);
            if (villager == null && stand == null && !golem.blockPosition().closerThan(station, STAYS_AROUND)) {
                goHome(station);
            }
            chests.charge(System.nanoTime() - started);
        }
    }

    /** A walk to the station itself, which is solid, would end on the land above it when that lies under the ground. */
    private void goHome(BlockPos station) {
        BlockPos home = Nature.isReady(level(), station, 1) ? Walk.placeBeside(golem, station, 1) : null;
        if (home != null) {
            golem.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(home, SPEED, 2));
        }
    }

    private void findWork(BlockPos station) {
        Shop shop = Shop.at(level(), station);
        if (shop == null) {
            return;
        }
        if (golem.getMainHandItem().isEmpty()) {
            Villager worker = PaidChests.workerAt(level(), station);
            villager = worker != null && shop.canBuyFrom(worker) ? worker : null;
        } else {
            stand = Walk.placeBeside(golem, shop.place(), 1);
        }
        walk.begin();
    }

    /** The villager walks around, so this follows it. */
    private void fetch(BlockPos station) {
        if (handled > 0) {
            walk.standAndLookAt(villager.blockPosition());
            if (++handled >= HANDLING_TICKS) {
                rest(0);
            }
            return;
        }
        if (!villager.isAlive() || villager.level() != level()) {
            rest(BETWEEN_LOOKS);
            return;
        }
        if (!golem.position().closerThan(villager.position(), NEAR)) {
            if (!walk.goOn(villager.blockPosition())) {
                rest(BETWEEN_TRIES);
            }
            return;
        }
        Job job = Job.of(villager);
        Shop shop = Shop.at(level(), station);
        ItemStack bought = shop == null || job == null || !station.equals(job.stationOf(villager)) ? ItemStack.EMPTY : shop.buyFrom(villager);
        if (bought.isEmpty()) {
            rest(BETWEEN_LOOKS);
            return;
        }
        golem.setItemSlot(EquipmentSlot.MAINHAND, bought);
        // What it carries has been paid for, so it must not get lost with the golem.
        golem.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        golem.setState(CopperGolemState.GETTING_ITEM);
        golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_GET);
        handled = 1;
    }

    private void bring(BlockPos station) {
        if (!golem.blockPosition().equals(stand)) {
            if (handled > 0 || !walk.goOn(stand)) {
                rest(handled > 0 ? BETWEEN_LOOKS : BETWEEN_TRIES);
            }
            return;
        }
        Shop shop = Shop.at(level(), station);
        if (shop == null || golem.getMainHandItem().isEmpty()) {
            rest(BETWEEN_LOOKS);
            return;
        }
        walk.standAndLookAt(shop.place());
        handled++;
        if (handled == 1) {
            open = shop.goods();
            golem.setOpenedChestPos(shop.place());
            open.startOpen(golem);
            golem.setState(CopperGolemState.DROPPING_ITEM);
        } else if (handled == SOUND_TICK) {
            golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_DROP);
        } else if (handled == HANDLING_TICKS) {
            golem.setItemSlot(EquipmentSlot.MAINHAND, shop.put(golem.getMainHandItem()));
            rest(golem.getMainHandItem().isEmpty() ? 0 : BETWEEN_TRIES);
        }
    }

    /** Ends what it was doing. The next look decides how to go on. */
    private void rest(int ticks) {
        if (open != null) {
            if (open.getEntitiesWithContainerOpen().contains(golem)) {
                open.stopOpen(golem);
            }
            golem.clearOpenedChestPos();
            open = null;
        }
        golem.setState(CopperGolemState.IDLE);
        walk.stop();
        villager = null;
        stand = null;
        handled = 0;
        nextLook = level().getGameTime() + ticks;
    }
}
