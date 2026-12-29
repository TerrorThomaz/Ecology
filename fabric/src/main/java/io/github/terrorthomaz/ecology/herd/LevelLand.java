package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import io.github.terrorthomaz.ecology.core.herd.Land;
import io.github.terrorthomaz.ecology.core.herd.Spot;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Answers the herds' questions by looking at a bounded number of blocks in loaded chunks. */
final class LevelLand implements Land {
    /** Turning by this angle every time spreads samples evenly. */
    static final double GOLDEN_ANGLE = 2.399963;
    private static final int POND_DISTANCE = 8;
    private static final int AVOID_DISTANCE = 24;
    private static final int WATER_SAMPLES = 256;
    private static final int WATER_DISTANCE = 128;
    private static final int FAR_SAMPLES = 256;
    private static final int FAR_DISTANCE = 256;
    private static final float INDOORS_REACH = 40;
    private static final int PASTURE_CHOICES = 6;
    private static final int PASTURE_SAMPLES = 12;
    private static final int PASTURE_RADIUS = 6;
    private static final int NEW_PASTURE_CHOICES = 10;
    private static final double NEW_PASTURE_FROM = 40;
    private static final double NEW_PASTURE_TO = 90;
    /** A place this close to an earlier field is not new. */
    private static final double SAME_FIELD = 40;

    private final ServerLevel level;
    private final boolean hasTrails;
    private final WaterMap waterMap;
    private final BlockPos.MutableBlockPos column = new BlockPos.MutableBlockPos();

    LevelLand(ServerLevel level, boolean hasTrails) {
        this.hasTrails = hasTrails;
        this.level = level;
        this.waterMap = new WaterMap(level);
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
                    && isReady(pos) && isWater(pos) && !isNear(avoid, pos.getX(), pos.getZ())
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
            double angle = turn + i * GOLDEN_ANGLE;
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            BlockPos surface = surface(spot.x(), spot.z());
            if (surface != null && isWater(surface) && !isNear(avoid, spot.x(), spot.z())
                    && Math.abs(surface.getY() - y) < 4 + distance) {
                return Optional.of(new Spot(spot.x(), surface.getY(), spot.z()));
            }
        }
        return Optional.empty();
    }

    /** Looks at the rest of the loaded land, and otherwise for the closest river, swamp or sea on the map. */
    @Override
    public Optional<Spot> findFarWater(double x, double z, List<Spot> avoid, RandomGenerator random) {
        double turn = random.nextDouble(2 * Math.PI);
        for (int i = 1; i <= FAR_SAMPLES; i++) {
            double distance = WATER_DISTANCE + (double) (FAR_DISTANCE - WATER_DISTANCE) * i / FAR_SAMPLES;
            double angle = turn + i * GOLDEN_ANGLE;
            BlockPos surface = surface(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            if (surface != null && isWater(surface) && !isNear(avoid, surface.getX(), surface.getZ())) {
                return Optional.of(new Spot(surface.getX() + 0.5, surface.getY(), surface.getZ() + 0.5));
            }
        }
        return waterMap.near(x, z).stream()
                .filter(spot -> !isNear(avoid, spot.x(), spot.z()))
                .min(Comparator.comparingDouble(spot -> spot.distanceTo(x, z)));
    }

    @Override
    public Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random) {
        // Equal is good enough: a rested field is better than the one just grazed.
        double here = Math.max(0.3, pasture(species, x, z, random));
        Optional<Spot> near = bestPasture(species, x, z, 14, 30, here, PASTURE_CHOICES, List.of(), random);
        // Only a place with little food is worth leaving for something far away.
        return near.isPresent() || here > 0.5 ? near : bestPasture(species, x, z, 30, 80, here, PASTURE_CHOICES, List.of(), random);
    }

    @Override
    public Optional<Spot> findNewPasture(Species species, double x, double z, List<Spot> visited, RandomGenerator random) {
        // A little less food than here is fine, because the herd goes for the change.
        double enough = Math.max(0.3, 0.7 * pasture(species, x, z, random));
        return bestPasture(species, x, z, NEW_PASTURE_FROM, NEW_PASTURE_TO, enough, NEW_PASTURE_CHOICES, visited, random);
    }

    private Optional<Spot> bestPasture(Species species, double x, double z, double from, double to, double atLeast,
            int choices, List<Spot> avoid, RandomGenerator random) {
        double best = atLeast;
        Spot bestSpot = null;
        BlockPos start = surface(x, z);
        for (int i = 0; i < choices; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(from, to);
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            if (avoid.stream().anyMatch(place -> place.distanceTo(spot.x(), spot.z()) < SAME_FIELD)) {
                continue;
            }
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
        return canDrinkAt(BlockPos.containing(animal.x(), animal.y(), animal.z()));
    }

    boolean canDrinkAt(BlockPos feet) {
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -2, -2), feet.offset(2, 0, 2))) {
            if (isReady(pos) && isWater(pos)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canEat(HerdAnimal animal) {
        BlockPos feet = BlockPos.containing(animal.x(), animal.y(), animal.z());
        return isReady(feet) && isFood(animal.species(), feet);
    }

    @Override
    public boolean canWalkIndoors(HerdAnimal hunter, HerdAnimal prey) {
        if (!(level.getEntity(hunter.id()) instanceof Mob mob)) {
            return false;
        }
        Path path = mob.getNavigation().createPath(Set.of(BlockPos.containing(prey.x(), prey.y(), prey.z())), 8, false, 1, INDOORS_REACH);
        if (path == null || !path.canReach()) {
            return false;
        }
        // Not into a pit that it cannot leave, and not over a fence from the higher side.
        for (int i = 1; i < path.getNodeCount(); i++) {
            BlockPos feet = path.getNodePos(i);
            if (path.getNodePos(i - 1).getY() - feet.getY() > 1 || isFence(level.getBlockState(feet.below()))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the land there is finished. Minecraft's own check already says yes while a chunk is still being made,
     * and reading a block then stops the whole server until it is done.
     */
    private boolean isReady(BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    private boolean isCovered(BlockPos pos) {
        return isReady(pos) && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())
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

    /** Whether an animal can stand here, on solid ground and not in the water. */
    boolean isRoomToStand(BlockPos feet) {
        return isReady(feet) && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                && !isFence(level.getBlockState(feet.below()))
                && level.getFluidState(feet).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }

    boolean isFood(Species species, BlockPos feet) {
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
        if (!isReady(column)) {
            return null;
        }
        BlockPos above = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        return level.getFluidState(above.below()).isEmpty() ? above : above.below();
    }

    @Override
    public double height(int x, int z) {
        column.set(x, 0, z);
        if (!isReady(column)) {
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
        return isReady(column)
                && isWater(column.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1));
    }

    @Override
    public boolean isTrail(int x, int z) {
        column.set(x, 0, z);
        return hasTrails && isReady(column) && level.getBlockState(
                column.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1)).is(Blocks.COARSE_DIRT);
    }
}
