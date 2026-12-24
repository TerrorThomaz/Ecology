package io.github.terrorthomaz.ecology.herd;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;

/** Recognises places where a small push from another animal or a current can be deadly. */
final class Danger {
    /** An animal lands unharmed after a fall of three blocks. */
    private static final int DEEPEST = 4;

    private Danger() {
    }

    /** Whether a deep drop or lava is right beside an animal standing at {@code feet}. */
    static boolean isBeside(Level level, BlockPos feet) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            boolean safe = false;
            for (int down = 0; down <= DEEPEST && !safe; down++) {
                pos.set(feet.getX() + side.getStepX(), feet.getY() - down, feet.getZ() + side.getStepZ());
                BlockState block = level.getBlockState(pos);
                FluidState fluid = block.getFluidState();
                if (fluid.getType() instanceof LavaFluid) {
                    return true;
                }
                safe = !fluid.isEmpty() || !block.getCollisionShape(level, pos).isEmpty();
            }
            if (!safe) {
                return true;
            }
        }
        return false;
    }

    /** Whether the water at this block flows. A stream carries animals along, sometimes over a waterfall. */
    static boolean isStream(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return !fluid.isEmpty() && !fluid.isSource();
    }

    static boolean isBesideStream(Level level, BlockPos feet) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = feet.relative(side);
            if (isStream(level, beside) || isStream(level, beside.below())) {
                return true;
            }
        }
        return false;
    }
}
