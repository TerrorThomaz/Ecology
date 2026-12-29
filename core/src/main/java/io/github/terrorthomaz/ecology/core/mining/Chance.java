package io.github.terrorthomaz.ecology.core.mining;

import java.util.SplittableRandom;

/** Luck that belongs to a place, so that a miner who looks twice decides the same. */
final class Chance {
    private Chance() {
    }

    /** From 0 up to 1. */
    static double at(int x, int y, int z) {
        return new SplittableRandom(x * 73_428_767L ^ y * 912_931L ^ z * 43_828_919L).nextDouble();
    }
}
