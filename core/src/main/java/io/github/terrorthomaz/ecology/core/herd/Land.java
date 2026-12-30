package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The questions herds ask about the world. Searches are comparatively slow, so they are
 * asked once per herd and never once per animal.
 */
public interface Land {
    boolean isNight();

    /** Water near here, but not around any of the places in {@code avoid}. */
    Optional<Spot> findWater(double x, double y, double z, List<Spot> avoid, RandomGenerator random);

    /**
     * Where there is probably water beyond the reach of {@link #findWater}. It may lie outside the loaded world,
     * so this can be wrong. Not around any of the places in {@code avoid}.
     */
    default Optional<Spot> findFarWater(double x, double z, List<Spot> avoid, RandomGenerator random) {
        return Optional.empty();
    }

    /** A place with more food for this species than here, if there is one nearby. */
    Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random);

    /**
     * Good food farther away, for a herd that has time to walk. Not around any of the places in {@code visited},
     * so that it sees more of the land instead of going back and forth.
     */
    default Optional<Spot> findNewPasture(Species species, double x, double z, List<Spot> visited, RandomGenerator random) {
        return Optional.empty();
    }

    /** How much of the ground around here can be eaten, from 0 to 1. */
    double pasture(Species species, double x, double z, RandomGenerator random);

    boolean canDrink(HerdAnimal animal);

    boolean canEat(HerdAnimal animal);

    /**
     * Whether a hunter can walk up to its prey. Only asked when one of them is under a roof, where the
     * heights of the surface say nothing.
     */
    default boolean canWalkIndoors(HerdAnimal hunter, HerdAnimal prey) {
        return false;
    }

    /** The height at which an animal stands on this column, or NaN when it cannot or must not go there. */
    double height(int x, int z);

    /** Whether the top of this column is water. */
    boolean isWater(int x, int z);

    /** Whether many animals have walked here before, which makes it easy going. */
    default boolean isTrail(int x, int z) {
        return false;
    }
}
