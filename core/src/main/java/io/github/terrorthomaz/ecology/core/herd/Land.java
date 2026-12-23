package io.github.terrorthomaz.ecology.core.herd;

import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The questions herds ask about the world. Searches are comparatively slow, so they are
 * asked once per herd and never once per animal.
 */
public interface Land {
    boolean isNight();

    Optional<Spot> findWater(double x, double y, double z, RandomGenerator random);

    /** A place with more grass than here, if there is one nearby. */
    Optional<Spot> findPasture(double x, double z, RandomGenerator random);

    /** How much of the ground around here can be eaten, from 0 to 1. */
    double pasture(double x, double z, RandomGenerator random);

    boolean canDrink(HerdAnimal animal);

    boolean canEat(HerdAnimal animal);
}
