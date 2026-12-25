package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

class RouteFinderTest {
    /** Land shaped by a function, without water. */
    private static RouteFinder on(IntBinaryOperator height) {
        Meadow meadow = new Meadow(null) {
            @Override
            public double height(int x, int z) {
                return height.applyAsInt(x, z);
            }
        };
        return new RouteFinder(meadow);
    }

    @Test
    void staysOnATrailItMeets() {
        // A trail along z = 1, with the straight way along z = 0.
        RouteFinder routes = new RouteFinder(new Meadow(null) {
            @Override
            public boolean isTrail(int x, int z) {
                return z == 1 && x >= 0 && x <= 60;
            }
        });
        List<Spot> route = routes.find(0, 0, new Spot(60, 0), false, 0);
        long onTrail = route.stream().filter(spot -> spot.z() == 1.5).count();
        assertTrue(onTrail > 40, onTrail + " of " + route.size() + " steps on the trail");
    }

    @Test
    void walksAroundACliff() {
        // A wall of ten blocks high with one gap at z = 20.
        RouteFinder routes = on((x, z) -> x == 10 && z != 20 && z != 21 ? 74 : 64);
        List<Spot> route = routes.find(0, 0, new Spot(20, 0), false, 0);
        assertNotNull(route);
        assertTrue(route.stream().allMatch(spot -> spot.y() == 64));
        assertTrue(route.getLast().distanceTo(20, 0) < 4);
    }

    @Test
    void doesNotEnterAPitButCanJumpWhenTrapped() {
        // Lower land everywhere from x = 10, three blocks down.
        RouteFinder routes = on((x, z) -> x >= 10 ? 61 : 64);
        assertNull(routes.find(0, 0, new Spot(20, 0), false, 0));
        assertNotNull(routes.find(0, 0, new Spot(20, 0), false, 3));
        // Nobody can jump up again.
        assertNull(routes.find(20, 0, new Spot(0, 0), false, 3));
    }

    @Test
    void knowsAPitFromLowerLand() {
        RouteFinder pit = on((x, z) -> x >= 10 && x < 16 && z >= 0 && z < 6 ? 61 : 64);
        assertTrue(pit.isTrap(0, 0, pit.find(0, 0, new Spot(13, 3), false, 3)));
        RouteFinder valley = on((x, z) -> x >= 10 ? 61 : 64);
        assertFalse(valley.isTrap(0, 0, valley.find(0, 0, new Spot(20, 0), false, 3)));
    }

    @Test
    void keepsAwayFromACliffWhenThereIsRoom() {
        // Deep below for z above 2, with the straight way right along the edge.
        RouteFinder routes = on((x, z) -> z > 2 ? 30 : 64);
        List<Spot> route = routes.find(0, 0, new Spot(40, 0), false, 0);
        long atTheEdge = route.stream().filter(spot -> spot.z() > 1).count();
        assertTrue(atTheEdge == 0, atTheEdge + " steps along the edge");
    }

    @Test
    void stopsAtTheShore() {
        Meadow meadow = new Meadow(new Spot(30, 0));
        List<Spot> route = new RouteFinder(meadow).find(0, 0, new Spot(30, 0), true, 0);
        Spot end = route.getLast();
        assertTrue(!meadow.isWater((int) Math.floor(end.x()), (int) Math.floor(end.z())));
        assertEquals(meadow.lakeRadius, end.distanceTo(30, 0), 1.5);
    }

    @Test
    void prefersACalmShoreOverOneBesideACliff() {
        // Two lakes of the same size. The nearer one, to the east, has deep pits on three sides.
        Meadow meadow = new Meadow(new Spot(20, 0)) {
            @Override
            public boolean isWater(int x, int z) {
                return super.isWater(x, z) || Math.hypot(x + 15, z) < lakeRadius;
            }

            @Override
            public double height(int x, int z) {
                return x > 26 || Math.abs(z) > 6 && x > 10 ? 30 : super.height(x, z);
            }
        };
        List<Spot> route = new RouteFinder(meadow).find(0, 0, new Spot(20, 0), true, 0);
        assertTrue(route.getLast().x() < 0, "went to " + route.getLast());
    }
}
