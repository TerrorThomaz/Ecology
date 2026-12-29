package io.github.terrorthomaz.ecology.core.mining;

/** Miners get better at digging by trading, like other villagers learn new trades. */
public final class Skill {
    private static final int NOVICE_TICKS = 100;
    private static final int FASTER_PER_LEVEL = 10;

    private Skill() {
    }

    /** How long one block takes, for a villager level from 1 to 5. */
    public static int digTicks(int level) {
        return NOVICE_TICKS - FASTER_PER_LEVEL * (Math.clamp(level, 1, 5) - 1);
    }
}
