package io.github.terrorthomaz.ecology.villager;

import io.github.terrorthomaz.ecology.herd.Herds;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;

/** Lets working villagers sell through a copper chest, so that nobody has to come and click. */
public final class PaidChests {
    /** A miner can be at the end of its longest tunnel, on about the level of its station. */
    private static final int AROUND = 48;
    private static final int UP_OR_DOWN = 16;

    private static boolean isOn;

    private final Herds herds;

    public PaidChests(boolean isOn, Herds herds) {
        PaidChests.isOn = isOn;
        this.herds = herds;
    }

    public void register() {
        Helper.register();
        if (!isOn) {
            return;
        }
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager) {
                villager.getGoalSelector().addGoal(Job.DELIVERY, new DeliverGoal(villager, this));
            } else if (entity instanceof CopperGolem golem) {
                golem.getGoalSelector().addGoal(0, new HelpGoal(golem, this));
            }
        });
    }

    /**
     * How a villager gets its golem: a player builds one against the workstation. The copper block under it has just
     * become the copper chest.
     */
    public static void whenBuilt(CopperGolem golem) {
        BlockPos chest = golem.blockPosition().below();
        if (!isOn || !(golem.level() instanceof ServerLevel level) || !level.getBlockState(chest).is(BlockTags.COPPER_CHESTS)) {
            return;
        }
        for (Direction side : Direction.values()) {
            BlockPos station = chest.relative(side);
            Job job = Job.at(level.getBlockState(station));
            if (job != null) {
                Helper.hire(golem, GlobalPos.of(level.dimension(), station), job);
                return;
            }
        }
    }

    /** Whether a golem already brings the goods of this station. */
    static boolean hasHelper(ServerLevel level, BlockPos station) {
        GlobalPos place = GlobalPos.of(level.dimension(), station);
        return !level.getEntitiesOfClass(CopperGolem.class, around(station), golem -> {
            Helper helper = Helper.of(golem);
            return helper != null && helper.station().equals(place);
        }).isEmpty();
    }

    /** The villager who works at this station and can sell something now, or null. */
    static Villager workerAt(ServerLevel level, BlockPos station) {
        return level.getEntitiesOfClass(Villager.class, around(station), villager -> {
            Job job = Job.of(villager);
            return job != null && !villager.isSleeping() && station.equals(job.stationOf(villager));
        }).stream().findFirst().orElse(null);
    }

    private static AABB around(BlockPos station) {
        return new AABB(station).inflate(AROUND, UP_OR_DOWN, AROUND);
    }

    /** Looking for work counts for the time that all of the ecology may use. */
    void charge(long nanos) {
        herds.charge(nanos);
    }
}
