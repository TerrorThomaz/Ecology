package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class EnclosureTest {
    private static final int MEMORY = 6_000;

    /** A square pen around 0, 0 in endless grass, which counts how often it is looked at. */
    private static final class Pen extends Meadow {
        boolean closed = true;
        int looks;

        Pen() {
            super(null);
        }

        @Override
        public double height(int x, int z) {
            looks++;
            return closed && Math.max(Math.abs(x), Math.abs(z)) == 6 ? Double.NaN : 64;
        }
    }

    private final Pen land = new Pen();
    private final HerdPlanner planner = new HerdPlanner(land, null, new KnownWaters(List.of()), new SplittableRandom(1));

    private static HerdAnimal sheep(double x, double z) {
        return new HerdAnimal(0, Species.SHEEP, Needs.START, x, 64, z);
    }

    @Test
    void aHerdNeedsOneSearch() {
        assertFalse(planner.isEnclosed(sheep(30, 0), 1, MEMORY));
        int first = land.looks;
        for (int i = 0; i < 20; i++) {
            assertFalse(planner.isEnclosed(sheep(30 + i % 5, i / 5), 1, MEMORY));
        }
        // One look per animal tells whether it is under a roof.
        assertEquals(20, land.looks - first);
    }

    @Test
    void neighboursOnBothSidesOfAFenceDiffer() {
        assertFalse(planner.isEnclosed(sheep(7.5, 0), 1, MEMORY));
        assertTrue(planner.isEnclosed(sheep(4.5, 0), 1, MEMORY));
        assertTrue(planner.isEnclosed(sheep(-4.5, 3), 1, MEMORY));
        assertFalse(planner.isEnclosed(sheep(8.5, 0), 1, MEMORY));
    }

    @Test
    void anOpenedPenIsNoticedInTime() {
        HerdAnimal first = sheep(0, 0);
        HerdAnimal second = sheep(2, 0);
        assertTrue(planner.isEnclosed(first, 1, MEMORY));
        land.closed = false;
        assertTrue(planner.isEnclosed(second, MEMORY, MEMORY));
        // The second one may not pass on what the first one saw for another whole period.
        assertFalse(planner.isEnclosed(second, MEMORY + 2, MEMORY));
        assertFalse(planner.isEnclosed(first, MEMORY + 2, MEMORY));
    }
}
