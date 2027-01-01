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
    /** Tamed wolves getting hungry and thirsty. Works only together with needs. */
    PET_NEEDS("pet_needs"),
    /** Animals and plants changing the land. */
    LIVING_LAND("living_land"),
    /** Old trees dying, but only those that the living land planted itself. */
    TREE_DEATH("tree_death"),
    /** Villagers who dig for what they sell. */
    MINING("mining"),
    /** Villagers who empty beehives and sell what the bees made. */
    BEEKEEPING("beekeeping"),
    /** Working villagers and their golems who sell through a copper chest. */
    PAID_CHEST("paid_chest");

    private final String key;

    Feature(String key) {
        this.key = key;
    }

    /** The name used in settings files. */
    public String key() {
        return key;
    }
}
