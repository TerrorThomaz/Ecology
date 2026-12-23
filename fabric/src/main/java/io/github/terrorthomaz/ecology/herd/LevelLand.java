package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Land;
import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.Optional;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

/** Answers the herds' questions by looking at a bounded number of blocks in loaded chunks. */
final class LevelLand implements Land {
    private static final int POND_DISTANCE = 8;
    private static final int WATER_SAMPLES = 256;
    private static final int WATER_DISTANCE = 128;
    private static final int PASTURE_CHOICES = 6;
    private static final int PASTURE_SAMPLES = 12;
    private static final int PASTURE_RADIUS = 6;

    private final ServerLevel level;

    LevelLand(ServerLevel level) {
        this.level = level;
    }

    @Override
    public boolean isNight() {
        return level.isDarkOutside();
    }

    @Override
    public Optional<Spot> findWater(double x, double y, double z, RandomGenerator random) {
        // Close by, look at every block around the herd's own height. That finds a small pond,
        // and also water under a roof, which a view from above would miss.
        BlockPos centre = BlockPos.containing(x, y, z);
        BlockPos closest = null;
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-POND_DISTANCE, -2, -POND_DISTANCE),
                centre.offset(POND_DISTANCE, 1, POND_DISTANCE))) {
            if ((closest == null || pos.distSqr(centre) < closest.distSqr(centre))
                    && level.isLoaded(pos) && isWater(pos)) {
                closest = pos.immutable();
            }
        }
        if (closest != null) {
            return Optional.of(new Spot(closest.getX() + 0.5, closest.getZ() + 0.5));
        }
        // Then spiral outwards, looking more closely nearby. The first hit is close to the nearest water.
        double turn = random.nextDouble(2 * Math.PI);
        for (int i = 1; i <= WATER_SAMPLES; i++) {
            double distance = POND_DISTANCE + (double) (WATER_DISTANCE - POND_DISTANCE) * i / WATER_SAMPLES;
            double angle = turn + i * 2.399963;
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            if (hasWater(spot)) {
                return Optional.of(spot);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<Spot> findPasture(double x, double z, RandomGenerator random) {
        double best = pasture(x, z, random);
        Spot bestSpot = null;
        for (int i = 0; i < PASTURE_CHOICES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(14, 30);
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            double grass = pasture(spot.x(), spot.z(), random);
            // Equal is good enough: a rested field is better than the one just grazed.
            if (grass >= best && grass > 0.3) {
                best = grass;
                bestSpot = spot;
            }
        }
        return Optional.ofNullable(bestSpot);
    }

    @Override
    public double pasture(double x, double z, RandomGenerator random) {
        int grass = 0;
        for (int i = 0; i < PASTURE_SAMPLES; i++) {
            BlockPos surface = surface(x + random.nextDouble(-PASTURE_RADIUS, PASTURE_RADIUS),
                    z + random.nextDouble(-PASTURE_RADIUS, PASTURE_RADIUS));
            if (surface != null && isEdible(surface)) {
                grass++;
            }
        }
        return (double) grass / PASTURE_SAMPLES;
    }

    @Override
    public boolean canDrink(HerdAnimal animal) {
        BlockPos feet = BlockPos.containing(animal.x(), animal.y(), animal.z());
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 0, 2))) {
            if (level.isLoaded(pos) && isWater(pos)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canEat(HerdAnimal animal) {
        BlockPos feet = BlockPos.containing(animal.x(), animal.y(), animal.z());
        return level.isLoaded(feet) && isEdible(feet);
    }

    private boolean hasWater(Spot spot) {
        BlockPos surface = surface(spot.x(), spot.z());
        return surface != null && isWater(surface);
    }

    private boolean isWater(BlockPos pos) {
        return level.getFluidState(pos).getType() == Fluids.WATER;
    }

    /** The same food an unmodded sheep eats: a plant it stands in, or the grass block below. */
    private boolean isEdible(BlockPos feet) {
        return level.getBlockState(feet).is(BlockTags.EDIBLE_FOR_SHEEP)
                || level.getBlockState(feet.below()).is(Blocks.GRASS_BLOCK);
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
}
