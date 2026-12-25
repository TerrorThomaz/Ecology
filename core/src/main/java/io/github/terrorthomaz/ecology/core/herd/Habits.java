package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;

/**
 * How one species lives in a group.
 *
 * @param joinBelow a herd smaller than this walks to a larger one nearby
 * @param personalSpace the distance in blocks an animal likes to keep from its neighbours
 * @param spread how loosely the herd stands; the herd's radius grows with this
 * @param hungryAfter ticks from satisfied to starving
 * @param flightSpeed how fast it runs from danger, compared to its normal walk
 * @param daysBetweenYoung in-game days between two births of the same animal, when there is room for more
 * @param perRegion how many the land of one region feeds; for predators this depends on their prey instead
 */
public record Habits(int joinBelow, double personalSpace, double spread, int hungryAfter, double flightSpeed,
                     double daysBetweenYoung, int perRegion) {
    private static final Habits SHEEP = new Habits(6, 2.5, 1.2, 12_000, 1.3, 4, 24);
    /** Cows are larger and graze in a wide, loose herd. */
    private static final Habits COW = new Habits(4, 3.5, 1.8, 12_000, 1.5, 6, 16);
    /** Pigs live in small families that stay close together. */
    private static final Habits PIG = new Habits(3, 1.8, 0.9, 12_000, 1.3, 4, 16);
    /** A good meal lasts wolves for a day or more. */
    private static final Habits WOLF = new Habits(3, 2, 1.2, 48_000, 1, 8, 0);

    public static Habits of(Species species) {
        return switch (species) {
            case SHEEP -> SHEEP;
            case COW -> COW;
            case PIG -> PIG;
            case WOLF -> WOLF;
        };
    }
}
