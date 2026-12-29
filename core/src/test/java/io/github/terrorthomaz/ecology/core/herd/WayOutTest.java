package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** A river five blocks wide between steep banks, with a ledge at x = 3 and a low bank from x = 40 on. */
class WayOutTest {
    private static class Gorge implements Land {
        boolean closed;

        @Override
        public double height(int x, int z) {
            if (isWater(x, z)) {
                return 62.5;
            }
            boolean ledge = x == 3 && z == 5;
            return ledge || x >= 40 && !closed ? 63 : 65;
        }

        @Override
        public boolean isWater(int x, int z) {
            return z >= 0 && z < 5;
        }

        @Override
        public boolean isNight() {
            return false;
        }

        @Override
        public Optional<Spot> findWater(double x, double y, double z, List<Spot> avoid, RandomGenerator random) {
            return Optional.empty();
        }

        @Override
        public Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random) {
            return Optional.empty();
        }

        @Override
        public double pasture(Species species, double x, double z, RandomGenerator random) {
            return 1;
        }

        @Override
        public boolean canDrink(HerdAnimal animal) {
            return true;
        }

        @Override
        public boolean canEat(HerdAnimal animal) {
            return true;
        }
    }

    private final Gorge gorge = new Gorge();
    private final RouteFinder routes = new RouteFinder(gorge);

    @Test
    void aSwimmerPassesTheLedgeAndGoesToTheLowBank() {
        assertFalse(routes.isRoomy(3, 5), "the ledge leads nowhere");
        List<Spot> way = routes.wayOut(2.5, 2.5);
        Spot end = way.getLast();
        assertTrue(end.x() >= 40 && !gorge.isWater((int) end.x(), (int) Math.floor(end.z())), "it should end on the low bank");
        assertEquals(63, end.y());
        assertTrue(way.subList(0, way.size() - 1).stream().allMatch(spot -> gorge.isWater((int) spot.x(), (int) Math.floor(spot.z()))));
    }

    @Test
    void thereMayBeNoWayOut() {
        gorge.closed = true;
        assertNull(routes.wayOut(2.5, 2.5));
    }

    @Test
    void aHerdDrinksWhereItCanClimbBackOut() {
        gorge.closed = false;
        List<Spot> way = routes.find(45, 20, new Spot(20, 2), true, 1);
        assertTrue(way != null && way.getLast().x() >= 40);
    }

    @Test
    void swimmersNearEachOtherShareASearchThatFoundNothing() {
        int[] looks = {0};
        Gorge counted = new Gorge() {
            @Override
            public double height(int x, int z) {
                looks[0]++;
                return super.height(x, z);
            }
        };
        counted.closed = true;
        HerdWorld world = new HerdWorld(counted, true, 1);
        assertNull(world.wayOut(2.5, 2.5, 100));
        looks[0] = 0;
        assertNull(world.wayOut(6.5, 3.5, 140));
        assertEquals(0, looks[0], "the answer was already known");

        counted.closed = false;
        assertTrue(world.wayOut(38.5, 2.5, 140) != null, "far from there it looks for itself");
        assertTrue(world.wayOut(6.5, 3.5, 500) != null, "after a while it looks again");
    }
}
