package io.github.terrorthomaz.ecology.herd;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;

/** A pig searching the soil for roots. It leaves the ground as it was. */
final class RootGoal extends Goal {
    private static final int DURATION = 40;

    private final Mob mob;
    private int ticksLeft;

    RootGoal(Mob mob) {
        this.mob = mob;
    }

    @Override
    public boolean canUse() {
        return true;
    }

    @Override
    public void start() {
        ticksLeft = adjustedTickDelay(DURATION);
        mob.getNavigation().stop();
    }

    @Override
    public boolean canContinueToUse() {
        return ticksLeft > 0;
    }

    @Override
    public void tick() {
        ticksLeft--;
        if (ticksLeft % 5 == 0 && mob.level() instanceof ServerLevel level) {
            BlockPos ground = mob.blockPosition().below();
            BlockState soil = level.getBlockState(ground);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, soil),
                    mob.getX() + 0.6 * mob.getLookAngle().x, mob.getY() + 0.1, mob.getZ() + 0.6 * mob.getLookAngle().z,
                    4, 0.1, 0, 0.1, 0);
        }
    }
}
