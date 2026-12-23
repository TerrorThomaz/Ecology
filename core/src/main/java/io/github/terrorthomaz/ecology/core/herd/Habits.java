package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;

/**
 * How one species lives in a group.
 *
 * @param joinBelow a herd smaller than this walks to a larger one nearby
 * @param personalSpace the distance in blocks an animal likes to keep from its neighbours
 * @param spread how loosely the herd stands; the herd's radius grows with this
 */
public record Habits(int joinBelow, double personalSpace, double spread) {
    private static final Habits SHEEP = new Habits(6, 2.5, 1.2);
    /** Cows are larger and graze in a wide, loose herd. */
    private static final Habits COW = new Habits(4, 3.5, 1.8);
    /** Pigs live in small families that stay close together. */
    private static final Habits PIG = new Habits(3, 1.8, 0.9);

    public static Habits of(Species species) {
        return switch (species) {
            case SHEEP -> SHEEP;
            case COW -> COW;
            case PIG -> PIG;
        };
    }
}
