package io.github.terrorthomaz.ecology.beekeeping;

import io.github.terrorthomaz.ecology.core.beekeeping.BeeGoods;
import io.github.terrorthomaz.ecology.core.beekeeping.Larder;
import io.github.terrorthomaz.ecology.core.beekeeping.Rounds;
import io.github.terrorthomaz.ecology.land.Nature;
import io.github.terrorthomaz.ecology.villager.Walk;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A beekeeper at work: walks to a full hive and empties it. At other times it lives like any villager. */
final class HarvestGoal extends Goal {
    /** How far from its station a beekeeper looks after hives. */
    private static final int AROUND = 16;
    /** Bees need minutes to fill a hive, so there is no hurry. */
    private static final int BETWEEN_LOOKS = 100;
    /** A hive that could not be reached is left alone for a while. */
    private static final int BETWEEN_TRIES = 1_200;
    private static final int WORK_TICKS = 60;
    private static final int BETWEEN_PUFFS = 5;
    /** How far above its feet a villager can still empty a hive. */
    private static final int REACH_UP = 2;

    private final Villager villager;
    private final Beekeepers beekeepers;
    private final Walk walk;
    private final Map<BlockPos, Long> notBefore = new HashMap<>();
    private BlockPos hive;
    private BlockPos stand;
    private BeeGoods wanted;
    private long nextLook;
    private int worked;

    HarvestGoal(Villager villager, Beekeepers beekeepers) {
        this.villager = villager;
        this.beekeepers = beekeepers;
        walk = new Walk(villager);
    }

    @Override
    public boolean canUse() {
        if (level().getGameTime() < nextLook) {
            return false;
        }
        BlockPos station = Beekeepers.JOB.stationAtWork(villager);
        if (station == null) {
            return false;
        }
        nextLook = level().getGameTime() + BETWEEN_LOOKS;
        long started = System.nanoTime();
        findHive(station);
        beekeepers.charge(System.nanoTime() - started);
        return hive != null;
    }

    @Override
    public boolean canContinueToUse() {
        return hive != null && Beekeepers.JOB.stationAtWork(villager) != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private ServerLevel level() {
        return (ServerLevel) villager.level();
    }

    /** Minecraft keeps a list of all hives for the bees, so no blocks have to be searched. */
    private void findHive(BlockPos station) {
        ServerLevel level = level();
        long now = level.getGameTime();
        notBefore.values().removeIf(time -> time <= now);
        List<GlobalPos> hives = level.getPoiManager()
                .getInRange(type -> type.is(PoiTypeTags.BEE_HOME), station, AROUND, PoiManager.Occupancy.ANY)
                .map(PoiRecord::getPos)
                .sorted(Comparator.<BlockPos>comparingDouble(pos -> pos.distSqr(station)).thenComparing(Comparator.naturalOrder()))
                .map(pos -> GlobalPos.of(level.dimension(), pos)).toList();
        List<GlobalPos> own = beekeepers.rounds().divide(villager.getUUID(), hives,
                Rounds.most(villager.getVillagerData().level()), now);
        wanted = Beekeepers.larder(villager).wanted();
        if (wanted == null) {
            return;
        }
        for (GlobalPos place : own) {
            BlockPos pos = place.pos();
            if (!notBefore.containsKey(pos) && Nature.isReady(level, pos, 1) && isFull(level.getBlockState(pos))) {
                stand = standBeside(pos);
                if (stand != null) {
                    hive = pos;
                    walk.begin();
                    worked = 0;
                    return;
                }
                notBefore.put(pos, now + BETWEEN_TRIES);
            }
        }
    }

    private static boolean isFull(BlockState block) {
        return block.is(BlockTags.BEEHIVES) && block.getValueOrElse(BeehiveBlock.HONEY_LEVEL, 0) >= BeehiveBlock.MAX_HONEY_LEVELS;
    }

    /** The nearest place next to the hive, or lower, where a villager can stand. */
    private BlockPos standBeside(BlockPos hive) {
        return BlockPos.betweenClosedStream(hive.offset(-1, -REACH_UP, -1), hive.offset(1, 0, 1)).map(BlockPos::immutable)
                .filter(this::canStand).min(Comparator.comparingDouble(pos -> pos.distSqr(villager.blockPosition()))).orElse(null);
    }

    private boolean canStand(BlockPos feet) {
        BlockPos floor = feet.below();
        return isOpen(feet) && isOpen(feet.above()) && level().getBlockState(floor).isFaceSturdy(level(), floor, Direction.UP);
    }

    private boolean isOpen(BlockPos pos) {
        BlockState block = level().getBlockState(pos);
        return block.getFluidState().isEmpty() && !block.is(BlockTags.FIRE) && block.getCollisionShape(level(), pos).isEmpty();
    }

    @Override
    public void start() {
        villager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(wanted.needsBottle() ? Items.GLASS_BOTTLE : Items.SHEARS));
        villager.setDropChance(EquipmentSlot.MAINHAND, 0);
    }

    @Override
    public void stop() {
        hive = null;
        villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        walk.stop();
    }

    @Override
    public void tick() {
        // Minecraft asks only every other tick whether to go on, but calls this every tick.
        if (hive == null) {
            return;
        }
        if (!villager.blockPosition().equals(stand)) {
            if (!walk.goOn(stand)) {
                notBefore.put(hive, level().getGameTime() + BETWEEN_TRIES);
                hive = null;
            }
            return;
        }
        walk.standAndLookAt(hive);
        if (++worked < WORK_TICKS) {
            if (worked % BETWEEN_PUFFS == 0) {
                level().sendParticles(ParticleTypes.SMOKE, hive.getX() + 0.5, hive.getY() + 0.5, hive.getZ() + 0.5, 3, 0.4, 0.3, 0.4, 0);
            }
            return;
        }
        harvest();
        hive = null;
        // There may be another full one.
        nextLook = level().getGameTime();
    }

    /** The smoke keeps the bees calm, so unlike a careless player the villager leaves them inside. */
    private void harvest() {
        ServerLevel level = level();
        BlockState block = level.getBlockState(hive);
        // A player may have been faster.
        if (!isFull(block) || !(block.getBlock() instanceof BeehiveBlock beehive)) {
            return;
        }
        beehive.resetHoneyLevel(level, block, hive);
        level.playSound(null, hive, wanted.needsBottle() ? SoundEvents.BOTTLE_FILL : SoundEvents.BEEHIVE_SHEAR, SoundSource.NEUTRAL, 1, 1);
        Larder larder = Beekeepers.larder(villager);
        larder.harvest(wanted);
        beekeepers.updateOffers(villager);
    }
}
