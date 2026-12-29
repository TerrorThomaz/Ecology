package io.github.terrorthomaz.ecology.core.mining;

/** One thing for a miner to do, and the place on the floor of the mine to do it from. */
public record Task(Work work, int x, int y, int z, int standX, int standZ) {
    public enum Work {
        DIG,
        /** Put a torch here. */
        LIGHT
    }
}
