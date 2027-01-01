package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class RoamingTest {
    /** Endless grass that offers a new field to the east, and an old one close by. */
    private static final class Plain extends Meadow {
        final List<List<Spot>> visited = new ArrayList<>();
        int nearSearches;
        boolean bare;

        Plain() {
            super(null);
        }

        @Override
        public Optional<Spot> findNewPasture(Species species, double x, double z, List<Spot> visited, RandomGenerator random) {
            this.visited.add(List.copyOf(visited));
            return Optional.of(new Spot(x + 60, z));
        }

        @Override
        public Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random) {
            nearSearches++;
            return Optional.of(new Spot(x > 0 ? x - 5 : x + 5, z));
        }

        @Override
        public boolean canEat(HerdAnimal animal) {
            return !bare;
        }
    }

    private static Plain withSheep(float hunger) {
        Plain plain = new Plain();
        for (int i = 0; i < 8; i++) {
            plain.addSheep(i % 3 * 2, i / 3 * 2).setNeeds(new Needs(hunger, 0, 0));
        }
        return plain;
    }

    @Test
    void aHerdWithTimeWalksToNewFieldsAndRemembersTheOldOnes() {
        Plain plain = withSheep(0.3F);
        plain.run(12_000);
        Herd herd = plain.world.herds().getFirst();
        assertTrue(herd.x > 100, "the herd only got to " + herd.x);
        assertTrue(plain.visited.size() >= 2, "searches: " + plain.visited.size());
        assertEquals(List.of(), plain.visited.getFirst());
        Spot first = plain.visited.get(1).getFirst();
        assertTrue(first.distanceTo(2, 2) < 15, "it should remember where it started, not " + first);
        assertTrue(plain.visited.stream().allMatch(fields -> fields.size() <= 4));
    }

    @Test
    void aFencedHerdStillUsesItsWholeField() {
        Plain plain = withSheep(0.3F);
        plain.fence = 15;
        // Bare ground, so that the herd is hungry enough to look for grass.
        plain.bare = true;
        plain.run(12_000);
        assertTrue(plain.nearSearches > 0, "it should look for grass inside the fence");
        assertTrue(plain.visited.size() <= 3, "it should not keep looking far away, but did " + plain.visited.size() + " times");
    }

    @Test
    void aVeryHungryHerdTakesTheClosestFood() {
        Plain plain = withSheep(0.7F);
        HerdPlanner planner = new HerdPlanner(plain, null, new KnownWaters(List.of()), new SplittableRandom(1));
        plain.run(10);
        Herd herd = plain.world.herds().getFirst();
        plain.visited.clear();
        plain.nearSearches = 0;
        herd.choices.clear();
        herd.activity = Herd.Activity.GRAZE;
        herd.hunger = 0.7F;
        herd.grazingSince = 1;
        for (int i = 0; i < 5 && herd.activity != Herd.Activity.TRAVEL; i++) {
            planner.startTurn();
            planner.plan(herd, List.of(herd), plain.sheep, 5_000);
        }
        assertEquals(Herd.Activity.TRAVEL, herd.activity);
        assertEquals(1, plain.nearSearches);
        assertEquals(List.of(), plain.visited);
    }
}
