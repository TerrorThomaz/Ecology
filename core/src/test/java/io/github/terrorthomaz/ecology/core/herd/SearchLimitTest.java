package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** Counts how much land the searches look at, which unlike time is the same on every computer. */
class SearchLimitTest {
    /** One search takes at most 6,000 steps, and it also looks at the land around those. */
    private static final int ONE_SEARCH = 12_000;

    private static class CountedLand extends Meadow {
        int looks;

        CountedLand(Spot lake) {
            super(lake);
        }

        @Override
        public double height(int x, int z) {
            looks++;
            return surface(x, z);
        }

        double surface(int x, int z) {
            return super.height(x, z);
        }

        /** The most land that was looked at in one tick. */
        int worstTick(int ticks) {
            int worst = 0;
            for (int i = 0; i < ticks; i++) {
                looks = 0;
                run(1);
                worst = Math.max(worst, looks);
            }
            return worst;
        }
    }

    /** High land of 90 by 90 blocks with cliffs all around, and nothing to drink. */
    private static class Plateau extends CountedLand {
        Plateau() {
            super(null);
        }

        @Override
        double surface(int x, int z) {
            return Math.abs(x) <= 45 && Math.abs(z) <= 45 ? 64 : 40;
        }

        @Override
        public Optional<Spot> findFarWater(double x, double z, List<Spot> avoid, RandomGenerator random) {
            return Optional.of(new Spot(x + 300, z));
        }
    }

    private static void addThirsty(Meadow meadow, Species species, int count) {
        for (int i = 0; i < count; i++) {
            meadow.add(species, i % 3 * 2, i / 3 * 2).setNeeds(new Needs(0.95F, 0.96F, 0));
        }
    }

    @Test
    void aHerdWithoutAWayToWaterSearchesOncePerTurn() {
        Plateau plateau = new Plateau();
        // Only one animal gets a turn each tick, so this measures a single turn.
        addThirsty(plateau, Species.SHEEP, 1);
        int worst = plateau.worstTick(6_000);
        assertTrue(worst < ONE_SEARCH, "looked at " + worst + " columns in one turn");
    }

    @Test
    void aPackSearchesOncePerTurnForPreyItCannotReach() {
        CountedLand gorge = new CountedLand(null) {
            @Override
            double surface(int x, int z) {
                return x >= 8 && x <= 12 ? 20 : 64;
            }
        };
        gorge.add(Species.WOLF, 0, 0).setNeeds(new Needs(0.95F, 0, 0));
        for (int i = 0; i < 6; i++) {
            gorge.add(Species.SHEEP, 18 + i, 0);
        }
        int worst = gorge.worstTick(2_000);
        assertTrue(worst < ONE_SEARCH, "looked at " + worst + " columns in one turn");
    }
}
