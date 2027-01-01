package io.github.terrorthomaz.ecology.core.mining;

/** What a miner asks about the ground around its workstation. */
public interface Rock {
    enum Kind {
        /** Room to walk through. */
        OPEN,
        ROCK,
        ORE,
        /** Water, something built, land that is not loaded, or anything else that a miner does not dig. */
        CLOSED
    }

    Kind at(int x, int y, int z);

    /** The item that the rock or ore at this place gives, or an empty text. */
    String gives(int x, int y, int z);

    /** Whether this rock or ore can go without letting in water or touching a building. Slower than the rest. */
    boolean isSafe(int x, int y, int z);

    /** Whether someone could stand here, or could if it was dug out. Only for a place that is not closed, so it is loaded. */
    boolean hasFloor(int x, int y, int z);

    /** Whether this part of the mine needs a torch. */
    boolean isDark(int x, int y, int z);
}
