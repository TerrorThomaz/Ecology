package io.github.terrorthomaz.ecology.core;

/** A part of the ecology that can be switched off by itself. */
public enum Feature {
    /** Hunger, thirst and energy. */
    NEEDS("needs"),
    /** Animals moving, resting and grazing as a group. */
    HERDING("herding"),
    /** Hunting, fleeing and regional population counts. */
    FOOD_CHAIN("food_chain"),
    /** Animals and plants changing the land. */
    LIVING_LAND("living_land");

    private final String key;

    Feature(String key) {
        this.key = key;
    }

    /** The name used in settings files. */
    public String key() {
        return key;
    }
}
