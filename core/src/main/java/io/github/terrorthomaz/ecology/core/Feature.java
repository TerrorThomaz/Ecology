package io.github.terrorthomaz.ecology.core;

/** A part of the ecology that can be switched off by itself. */
public enum Feature {
    /** Hunger, thirst and energy. */
    NEEDS("needs"),
    /** Animals moving, resting and grazing as a group. */
    HERDING("herding"),
    /** Hunting and fleeing. */
    FOOD_CHAIN("food_chain"),
    /** Young, death by hunger and thirst, and counts per region. Works only together with needs. */
    POPULATIONS("populations"),
    /** Named, leashed, saddled and fenced-in animals never die of hunger or thirst. */
    OWNED_NEVER_STARVE("owned_never_starve"),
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
