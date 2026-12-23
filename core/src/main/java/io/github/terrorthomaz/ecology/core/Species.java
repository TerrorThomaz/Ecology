package io.github.terrorthomaz.ecology.core;

/** The animals the ecology controls. Each one has its own settings file. */
public enum Species {
    SHEEP("sheep"),
    COW("cow"),
    PIG("pig");

    private final String key;

    Species(String key) {
        this.key = key;
    }

    /** The name used for the settings file. */
    public String key() {
        return key;
    }
}
