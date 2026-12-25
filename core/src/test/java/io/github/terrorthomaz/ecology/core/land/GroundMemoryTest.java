package io.github.terrorthomaz.ecology.core.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.land.GroundMemory.Change;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Due;
import io.github.terrorthomaz.ecology.core.land.GroundMemory.Step;
import java.util.List;
import org.junit.jupiter.api.Test;

class GroundMemoryTest {
    private static final long DAY = GroundMemory.DAY;

    private final GroundMemory memory = new GroundMemory(List.of());

    private Step walk(int times, long now) {
        Step last = Step.NOTHING;
        for (int i = 0; i < times; i++) {
            last = memory.step(-3, 64, 20, now);
        }
        return last;
    }

    @Test
    void manyStepsMakeATrailAndAFewDoNot() {
        assertEquals(Step.NOTHING, walk(2, 0));
        assertEquals(Step.FLATTEN, walk(1, 0));
        assertEquals(Step.BARE, walk(5, 0));
    }

    @Test
    void rareVisitsNeverMakeATrail() {
        for (int day = 0; day < 200; day += 2) {
            assertFalse(walk(1, day * DAY) == Step.BARE, "one step every other day should heal in between");
        }
    }

    @Test
    void unusedTrailGrowsOverAlsoWhenNobodyWasThere() {
        walk(8, 0);
        memory.becameTrail(-3, 20);
        assertEquals(List.of(), memory.recover(-1, 1, 3 * DAY));
        assertEquals(List.of(new Due(Change.TRAIL_REGROWS, -3, 64, 20)), memory.recover(-1, 1, 50 * DAY));
        assertTrue(memory.isEmpty());
    }

    @Test
    void grazedGroundNeedsRest() {
        memory.grazed(1, 64, 1, 0);
        memory.grazed(1, 64, 1, DAY);
        assertEquals(List.of(), memory.recover(0, 0, 2 * DAY));
        assertEquals(List.of(new Due(Change.GRASS_REGROWS, 1, 64, 1)), memory.recover(0, 0, 3 * DAY));
    }

    @Test
    void remembersEverythingAfterARestart() {
        walk(8, 0);
        memory.becameTrail(-3, 20);
        memory.planted(5, 65, 5, 0);
        memory.fertilised(6, 64, 6, 0);
        GroundMemory loaded = new GroundMemory(memory.save());
        assertEquals(1, loaded.trails());
        assertTrue(loaded.isSeedling(5, 65, 5));
        assertEquals(memory.recover(0, 0, 50 * DAY), loaded.recover(0, 0, 50 * DAY));
    }

    @Test
    void groundAtAnotherHeightIsNotTheSameGround() {
        walk(7, 0);
        assertEquals(Step.NOTHING, memory.step(-3, 70, 20, 0));
    }

    @Test
    void regionsHaveTheirOwnBudgetEveryDay() {
        RegionBudget budget = new RegionBudget(1);
        assertTrue(budget.hasLeft(0, 0, 0));
        budget.use(0, 0);
        assertFalse(budget.hasLeft(255, 255, 0));
        assertTrue(budget.hasLeft(-1, 0, 0));
        assertTrue(budget.hasLeft(0, 0, DAY));
    }
}
