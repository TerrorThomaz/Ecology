package io.github.terrorthomaz.ecology.core;

/** The animals the ecology controls. Each one has its own settings file. */
public enum Species {
    SHEEP("sheep"),
    COW("cow"),
    PIG("pig"),
    WOLF("wolf");

    private final String key;

    Species(String key) {
        this.key = key;
    }

    /** Whether it lives by hunting the others. */
    public boolean isPredator() {
        return this == WOLF;
    }

    /** The name used for the settings file. */
    public String key() {
        return key;
    }
}
