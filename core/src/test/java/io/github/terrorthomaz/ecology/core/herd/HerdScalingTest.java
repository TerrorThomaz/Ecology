package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** Uses a pretend clock, so the results do not depend on how busy the computer is. */
class HerdScalingTest {
    private long time;

    private static List<HerdAnimal> crowd(HerdWorld world, int count, double centreX, int firstId) {
        SplittableRandom random = new SplittableRandom(firstId);
        List<HerdAnimal> animals = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            HerdAnimal animal = new HerdAnimal(firstId + i, Species.SHEEP, Needs.START,
                    centreX + random.nextDouble(-15, 15), 64, 64 + random.nextDouble(-15, 15));
            animals.add(animal);
            world.add(animal, 1);
        }
        return animals;
    }

    private static long longestWait(List<HerdAnimal> animals, long now) {
        return animals.stream().mapToLong(animal -> now - animal.dueAt).max().orElseThrow();
    }

    @Test
    void crowdedAreaDoesNotDelayAnotherArea() {
        HerdWorld world = new Meadow(null).world;
        List<HerdAnimal> crowded = crowd(world, 2_000, 64, 0);
        List<HerdAnimal> quiet = crowd(world, 10, 1_088, 10_000);
        // Every look at the clock takes 1 unit, so about 10 animals fit in one tick.
        HerdScheduler scheduler = new HerdScheduler(10, () -> time++);
        int most = 0;
        for (long now = 1; now < 2_000; now++) {
            if (now % HerdWorld.REFRESH_TICKS == 0) {
                world.refresh(now);
            }
            most = Math.max(most, scheduler.tick(List.of(world), now, time).decisions());
        }
        assertTrue(most <= 11, "the budget must hold, but one tick made " + most + " decisions");
        assertTrue(longestWait(crowded, 2_000) > 50, "the crowded area is meant to run behind in this test");
        assertTrue(longestWait(quiet, 2_000) <= 2, "the quiet area waited " + longestWait(quiet, 2_000) + " ticks");
    }

    @Test
    void nobodyInACrowdIsForgotten() {
        HerdWorld world = new Meadow(null).world;
        List<HerdAnimal> crowded = crowd(world, 2_000, 64, 0);
        HerdScheduler scheduler = new HerdScheduler(10, () -> time++);
        for (long now = 1; now < 2_000; now++) {
            if (now % HerdWorld.REFRESH_TICKS == 0) {
                world.refresh(now);
            }
            scheduler.tick(List.of(world), now, time);
        }
        assertTrue(crowded.stream().allMatch(animal -> animal.orderNumber() > 0));
    }

    @Test
    void pathfindingIsTakenFromTheNextBudget() {
        HerdWorld world = new Meadow(null).world;
        crowd(world, 200, 64, 0);
        HerdScheduler scheduler = new HerdScheduler(10, () -> time++);
        world.refresh(1);
        scheduler.charge(1_000);
        assertEquals(1, scheduler.tick(List.of(world), 100, time).decisions(), "one animal always gets a turn");
        assertTrue(scheduler.tick(List.of(world), 101, time).decisions() > 5, "the charge counts only once");
    }

    @Test
    void neighboursAreTheNearestOnes() {
        SplittableRandom random = new SplittableRandom(3);
        List<HerdAnimal> animals = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            animals.add(new HerdAnimal(i, Species.SHEEP, Needs.START, random.nextDouble(-7, 7), 64, random.nextDouble(-7, 7)));
        }
        Grid grid = new Grid();
        grid.rebuild(animals);
        for (HerdAnimal animal : animals) {
            List<HerdAnimal> expected = animals.stream()
                    .filter(other -> other != animal && Math.hypot(other.x - animal.x, other.z - animal.z) < Grid.CELL)
                    .sorted(java.util.Comparator.comparingDouble(o -> Math.hypot(o.x - animal.x, o.z - animal.z)))
                    .limit(6).toList();
            assertEquals(expected, grid.neighbours(animal));
        }
    }

    @Test
    void removedAnimalsGetNoMoreTurns() {
        HerdWorld world = new Meadow(null).world;
        List<HerdAnimal> animals = crowd(world, 5, 64, 0);
        world.remove(animals.getFirst());
        HerdScheduler scheduler = new HerdScheduler(1_000_000, () -> 0);
        world.refresh(100);
        assertEquals(4, scheduler.tick(List.of(world), 100, 0).decisions());
        assertEquals(4, world.herds().stream().mapToInt(Herd::size).sum());
    }
}
