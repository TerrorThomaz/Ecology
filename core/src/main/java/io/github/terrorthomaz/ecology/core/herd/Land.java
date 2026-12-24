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

    /** A place with more food for this species than here, if there is one nearby. */
    Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random);

    /** How much of the ground around here can be eaten, from 0 to 1. */
    double pasture(Species species, double x, double z, RandomGenerator random);

    boolean canDrink(HerdAnimal animal);

    boolean canEat(HerdAnimal animal);

    /** The height at which an animal stands on this column, or NaN when it cannot or must not go there. */
    double height(int x, int z);

    /** Whether the top of this column is water. */
    boolean isWater(int x, int z);
}
