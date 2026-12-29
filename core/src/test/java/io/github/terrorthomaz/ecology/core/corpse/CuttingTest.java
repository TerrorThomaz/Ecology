package io.github.terrorthomaz.ecology.core.corpse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class CuttingTest {
    private final Cutting cutting = new Cutting();

    private int pieces(long from, long to, int step) {
        int pieces = 0;
        for (long now = from; now <= to; now += step) {
            pieces += cutting.stroke(now) ? 1 : 0;
        }
        return pieces;
    }

    @Test
    void steadyCuttingGivesOnePieceEveryTwelveTicks() {
        assertEquals(3, pieces(100, 100 + 3 * Cutting.TICKS_PER_PIECE, 4));
    }

    @Test
    void twoPlayersAreNotFasterThanOne() {
        assertEquals(3, pieces(100, 100 + 3 * Cutting.TICKS_PER_PIECE, 2));
    }

    @Test
    void aLongPauseStartsThePieceAgain() {
        assertEquals(0, pieces(100, 108, 4));
        assertFalse(cutting.stroke(108 + Cutting.LONGEST_PAUSE + 1));
    }

    @Test
    void looseClicksNeverCutAPiece() {
        assertEquals(0, pieces(100, 1_000, Cutting.LONGEST_PAUSE + 1));
    }
}
