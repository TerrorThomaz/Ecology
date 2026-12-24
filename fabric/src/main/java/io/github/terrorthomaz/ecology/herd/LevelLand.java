package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Land;
import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Answers the herds' questions by looking at a bounded number of blocks in loaded chunks. */
final class LevelLand implements Land {
    private static final int POND_DISTANCE = 8;
    private static final int AVOID_DISTANCE = 24;
    private static final int WATER_SAMPLES = 256;
    private static final int WATER_DISTANCE = 128;
    private static final int PASTURE_CHOICES = 6;
    private static final int PASTURE_SAMPLES = 12;
    private static final int PASTURE_RADIUS = 6;

    private final ServerLevel level;
    private final BlockPos.MutableBlockPos column = new BlockPos.MutableBlockPos();

    LevelLand(ServerLevel level) {
        this.level = level;
    }

    @Override
    public boolean isNight() {
        return level.isDarkOutside();
    }

    @Override
    public Optional<Spot> findWater(double x, double y, double z, List<Spot> avoid, RandomGenerator random) {
        // Close by, look at every block around the herd's own height. That finds a small pond,
        // and also water under the same roof, which a view from above would miss.
        BlockPos centre = BlockPos.containing(x, y, z);
        BlockPos closest = null;
        boolean inside = isCovered(centre);
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-POND_DISTANCE, -2, -POND_DISTANCE),
                centre.offset(POND_DISTANCE, 1, POND_DISTANCE))) {
            if ((closest == null || pos.distSqr(centre) < closest.distSqr(centre))
                    && level.isLoaded(pos) && isWater(pos) && !isNear(avoid, pos.getX(), pos.getZ())
                    && (inside || !isCovered(pos))) {
                closest = pos.immutable();
            }
        }
        if (closest != null) {
            return Optional.of(new Spot(closest.getX() + 0.5, closest.getY(), closest.getZ() + 0.5));
        }
        // Then spiral outwards, looking more closely nearby. The first hit is close to the nearest water.
        // It may be far below: the herd plans a route before it leaves, and that finds out whether it can get there.
        double turn = random.nextDouble(2 * Math.PI);
        for (int i = 1; i <= WATER_SAMPLES; i++) {
            double distance = POND_DISTANCE + (double) (WATER_DISTANCE - POND_DISTANCE) * i / WATER_SAMPLES;
            double angle = turn + i * 2.399963;
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            BlockPos surface = surface(spot.x(), spot.z());
            if (surface != null && isWater(surface) && !isNear(avoid, spot.x(), spot.z())
                    && Math.abs(surface.getY() - y) < 4 + distance) {
                return Optional.of(new Spot(spot.x(), surface.getY(), spot.z()));
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random) {
        // Equal is good enough: a rested field is better than the one just grazed.
        double here = Math.max(0.3, pasture(species, x, z, random));
        Optional<Spot> near = bestPasture(species, x, z, 14, 30, here, random);
        // Only a place with little food is worth leaving for something far away.
        return near.isPresent() || here > 0.5 ? near : bestPasture(species, x, z, 30, 80, here, random);
    }

    private Optional<Spot> bestPasture(Species species, double x, double z, double from, double to, double atLeast,
            RandomGenerator random) {
        double best = atLeast;
        Spot bestSpot = null;
        BlockPos start = surface(x, z);
        for (int i = 0; i < PASTURE_CHOICES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(from, to);
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            BlockPos surface = surface(spot.x(), spot.z());
            if (start == null || surface == null || !isGentle(surface.getY() - start.getY(), distance)) {
                continue;
            }
            double food = pasture(species, spot.x(), spot.z(), random);
            if (food >= best) {
                best = food;
                bestSpot = spot;
            }
        }
        return Optional.ofNullable(bestSpot);
    }

    @Override
    public double pasture(Species species, double x, double z, RandomGenerator random) {
        int grass = 0;
        for (int i = 0; i < PASTURE_SAMPLES; i++) {
            BlockPos surface = surface(x + random.nextDouble(-PASTURE_RADIUS, PASTURE_RADIUS),
                    z + random.nextDouble(-PASTURE_RADIUS, PASTURE_RADIUS));
            if (surface != null && isFood(species, surface)) {
                grass++;
            }
        }
        return (double) grass / PASTURE_SAMPLES;
    }

    @Override
    public boolean canDrink(HerdAnimal animal) {
        BlockPos feet = BlockPos.containing(animal.x(), animal.y(), animal.z());
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -2, -2), feet.offset(2, 0, 2))) {
            if (level.isLoaded(pos) && isWater(pos)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canEat(HerdAnimal animal) {
        BlockPos feet = BlockPos.containing(animal.x(), animal.y(), animal.z());
        return level.isLoaded(feet) && isFood(animal.species(), feet);
    }

    private boolean isCovered(BlockPos pos) {
        return level.isLoaded(pos) && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())
                > pos.getY() + 1;
    }

    private static boolean isNear(List<Spot> avoid, double x, double z) {
        return avoid.stream().anyMatch(place -> place.distanceTo(x, z) < AVOID_DISTANCE);
    }

    /** Whether a pasture is worth the climb. */
    private static boolean isGentle(double rise, double distance) {
        return Math.abs(rise) < 4 + distance / 3;
    }

    private boolean isWater(BlockPos pos) {
        return level.getFluidState(pos).getType() == Fluids.WATER;
    }

    private boolean isFood(Species species, BlockPos feet) {
        return switch (species) {
            // The same food an unmodded sheep eats: a plant it stands in, or the grass block below.
            case SHEEP, COW -> level.getBlockState(feet).is(BlockTags.EDIBLE_FOR_SHEEP)
                    || level.getBlockState(feet.below()).is(Blocks.GRASS_BLOCK);
            // Pigs dig up roots wherever the ground is soft.
            case PIG -> level.getBlockState(feet.below()).is(BlockTags.SUBSTRATE_OVERWORLD);
            // Wolves eat what they hunt.
            case WOLF -> false;
        };
    }

    /** The block at foot height, water included, or null where the world is not loaded. */
    private BlockPos surface(double x, double z) {
        BlockPos column = BlockPos.containing(x, 0, z);
        if (!level.isLoaded(column)) {
            return null;
        }
        BlockPos above = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        return level.getFluidState(above.below()).isEmpty() ? above : above.below();
    }

    @Override
    public double height(int x, int z) {
        column.set(x, 0, z);
        if (!level.isLoaded(column)) {
            return Double.NaN;
        }
        column.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
        BlockState ground = level.getBlockState(column);
        FluidState fluid = ground.getFluidState();
        if (!fluid.isEmpty()) {
            // Swimming animals can climb a bank at the water's height, but not one that is a block higher.
            return fluid.getType() == Fluids.WATER ? column.getY() + 0.5 : Double.NaN;
        }
        if (ground.is(Blocks.MAGMA_BLOCK) || ground.is(Blocks.CACTUS) || ground.is(BlockTags.CAMPFIRES)) {
            return Double.NaN;
        }
        // On a slope an animal could step over a fence from the higher side, but someone put it there for a reason.
        if (isFence(ground)) {
            return Double.NaN;
        }
        double height = column.getY();
        VoxelShape shape = ground.getCollisionShape(level, column);
        height += shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        // The search for the ground looks through leaves, but a hedge is as good as a wall.
        for (int i = 0; i < 2; i++) {
            if (level.getBlockState(column.move(Direction.UP)).is(BlockTags.LEAVES)) {
                return Double.NaN;
            }
        }
        return height;
    }

    /** Whether this is a fence, a wall or a closed gate. */
    static boolean isFence(BlockState block) {
        boolean openGate = block.getBlock() instanceof FenceGateBlock && block.getValue(FenceGateBlock.OPEN);
        return !openGate && (block.is(BlockTags.FENCES) || block.is(BlockTags.WALLS) || block.is(BlockTags.FENCE_GATES));
    }

    @Override
    public boolean isWater(int x, int z) {
        column.set(x, 0, z);
        return level.isLoaded(column)
                && isWater(column.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1));
    }
}
