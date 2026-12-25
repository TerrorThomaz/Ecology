package io.github.terrorthomaz.ecology.core.herd;

/** Something that happens to one animal, for the adapter to carry out. */
public record LifeEvent(Kind kind, HerdAnimal animal) {
    public enum Kind {
        /** The animal has a young one. */
        BIRTH,
        /** A grown animal of the same species joins it, born while nobody was around. */
        ARRIVAL,
        /** The animal disappears, because it died while nobody was around. */
        DEPARTURE,
        /** Hunger hurts the animal. */
        HUNGER,
        /** Thirst hurts the animal. */
        THIRST,
        /** The animal is well and recovers a little. */
        RECOVERY
    }
}
