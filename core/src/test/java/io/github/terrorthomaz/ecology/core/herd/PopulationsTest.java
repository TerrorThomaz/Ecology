package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.LifeEvent.Kind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class PopulationsTest {
    private static final int DAY = Populations.DAY;

    /** Endless land where animals stand still and only their lives go on. */
    private static final class OpenLand implements Land {
        double fence = Double.POSITIVE_INFINITY;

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
            return false;
        }

        @Override
        public boolean canEat(HerdAnimal animal) {
            return true;
        }

        @Override
        public double height(int x, int z) {
            return Math.abs(x - 50) < fence && Math.abs(z - 50) < fence ? 64 : Double.NaN;
        }

        @Override
        public boolean isWater(int x, int z) {
            return false;
        }
    }

    private static final class Life {
        final OpenLand land = new OpenLand();
        final Populations populations;
        final HerdWorld world;
        final HerdScheduler scheduler = new HerdScheduler(Long.MAX_VALUE / 2, () -> 0);
        final Map<Kind, Integer> happened = new EnumMap<>(Kind.class);
        double playerDistance;
        boolean cared = true;
        long now = 1;

        Life(List<Populations.SavedRegion> saved) {
            populations = new Populations(saved, new SplittableRandom(3));
            world = new HerdWorld(land, true, 1, populations,
                    new KnownWaters(List.of()));
        }

        HerdAnimal add(Species species, double x, double z) {
            HerdAnimal animal = new HerdAnimal(0, species, new Needs(0, 0, 0), x, 64, z);
            world.add(animal, now);
            return animal;
        }

        void run(int ticks) {
            for (int i = 0; i < ticks; i++, now++) {
                if (now % HerdWorld.REFRESH_TICKS == 0) {
                    populations.setTime(now);
                    for (HerdAnimal animal : world.animals()) {
                        animal.moveTo(animal.x, 64, animal.z, playerDistance);
                        if (cared) {
                            animal.setNeeds(new Needs(0.1F, 0.1F, 0));
                        }
                    }
                    world.refresh(now);
                }
                scheduler.tick(List.of(world), now, 0);
                for (LifeEvent event : world.takeLifeEvents()) {
                    happened.merge(event.kind(), 1, Integer::sum);
                    HerdAnimal animal = event.animal();
                    if (event.kind() == Kind.BIRTH || event.kind() == Kind.ARRIVAL) {
                        add(animal.species, animal.x, animal.z);
                    } else if (event.kind() == Kind.DEPARTURE) {
                        world.died(animal);
                    }
                }
            }
        }

        int happened(Kind kind) {
            return happened.getOrDefault(kind, 0);
        }
    }

    private static Life herd(Species species, int size) {
        Life life = new Life(List.of());
        for (int i = 0; i < size; i++) {
            life.add(species, 50 + i % 3, 50 + i / 3);
        }
        return life;
    }

    @Test
    void wellFedHerdGrowsUntilTheRegionIsFull() {
        Life life = herd(Species.SHEEP, 6);
        life.run(5 * DAY);
        int early = life.populations.count(Species.SHEEP, 50, 50);
        assertTrue(early > 6, "young should be born, sheep: " + early);
        life.run(40 * DAY);
        int late = life.populations.count(Species.SHEEP, 50, 50);
        int limit = Habits.of(Species.SHEEP).perRegion();
        assertTrue(late > early && late <= limit + 1, "sheep after 45 days: " + late);
        assertEquals(life.world.animals().size(), late, "every sheep should be counted once");
    }

    @Test
    void oneAnimalAloneHasNoYoung() {
        Life life = herd(Species.COW, 1);
        life.run(20 * DAY);
        assertEquals(0, life.happened(Kind.BIRTH));
    }

    @Test
    void wolvesWithoutPreyHaveNoYoung() {
        Life life = herd(Species.WOLF, 4);
        life.run(20 * DAY);
        assertEquals(0, life.happened(Kind.BIRTH));
    }

    @Test
    void hungerAndThirstHurtWildAnimals() {
        Life life = herd(Species.SHEEP, 4);
        life.cared = false;
        life.run(3 * DAY);
        assertTrue(life.happened(Kind.THIRST) >= 4 * 8, "enough to kill a sheep, pains: " + life.happened(Kind.THIRST));
        assertEquals(0, life.happened(Kind.BIRTH), "hungry animals have no young");
    }

    @Test
    void namedAnimalsNeedCareButAreNeverCountedOrReplaced() {
        Life life = new Life(List.of());
        life.playerDistance = 100;
        for (int i = 0; i < 4; i++) {
            life.add(Species.SHEEP, 50 + i, 50).setMarked(true);
        }
        life.run(10 * DAY);
        assertEquals(0, life.populations.count(Species.SHEEP, 50, 50));
        assertTrue(life.happened.isEmpty() || life.happened.keySet().equals(Set.of(Kind.RECOVERY)),
                "a kept animal is not born or taken away by the counts: " + life.happened);
        life.cared = false;
        life.run(3 * DAY);
        assertTrue(life.happened(Kind.THIRST) > 0, "nobody brings them water");
    }

    @Test
    void fencedAnimalsCanStarveButDoNotBreedOrCount() {
        Life life = herd(Species.PIG, 6);
        life.land.fence = 8;
        life.run(20 * DAY);
        assertEquals(0, life.happened(Kind.BIRTH));
        assertEquals(0, life.populations.count(Species.PIG, 50, 50));
        life.cared = false;
        life.run(3 * DAY);
        assertTrue(life.happened(Kind.THIRST) > 0, "nobody brings them water");
    }

    @Test
    void aTrappedWolfStarvesBecauseItIsNobodys() {
        Life life = herd(Species.WOLF, 1);
        life.land.fence = 8;
        life.cared = false;
        life.run(4 * DAY);
        assertTrue(life.happened(Kind.THIRST) > 0);
    }

    @Test
    void wolvesKnowWhereThePreyIs() {
        Life life = herd(Species.SHEEP, 6);
        life.run(200);
        Spot ground = life.populations.betterHuntingGround(-100, 50);
        assertTrue(ground != null && ground.x() > 0, "the prey is in the next region to the east");
        assertEquals(null, life.populations.betterHuntingGround(50, 50), "nowhere is better than here");
    }

    @Test
    void anUnloadedAnimalStillCountsAndADeadOneDoesNot() {
        Life life = herd(Species.SHEEP, 3);
        life.run(200);
        List<HerdAnimal> sheep = new ArrayList<>(life.world.animals());
        life.world.remove(sheep.get(0));
        assertEquals(3, life.populations.count(Species.SHEEP, 50, 50));
        life.world.died(sheep.get(1));
        assertEquals(2, life.populations.count(Species.SHEEP, 50, 50));
    }

    @Test
    void anAbandonedRegionCatchesUpOutOfSight() {
        Life before = herd(Species.SHEEP, 6);
        before.run(200);
        Life after = new Life(before.populations.save());
        for (HerdAnimal sheep : before.world.animals()) {
            after.add(Species.SHEEP, sheep.x, sheep.z).restore(sheep.region(), sheep.noYoungUntil());
        }
        after.now = 30L * DAY;
        // Nothing appears while someone is watching.
        after.run(100);
        assertEquals(6, after.world.animals().size());
        after.playerDistance = 80;
        after.run(DAY / 2);
        int sheep = after.world.animals().size();
        assertTrue(sheep > 12, "a month without wolves should add sheep, now: " + sheep);
        assertEquals(sheep, after.populations.count(Species.SHEEP, 50, 50));
        assertTrue(after.happened(Kind.ARRIVAL) > 0);
        assertFalse(after.happened(Kind.DEPARTURE) > 0);
    }

    @Test
    void aFullPastureKeepsItsAnimalsWhileNobodyIsThere() {
        // Too large to be recognised as fenced in, and with more sheep than a region feeds.
        Life before = herd(Species.SHEEP, 60);
        before.land.fence = 20;
        before.run(200);
        assertEquals(60, before.populations.count(Species.SHEEP, 50, 50));
        Life after = new Life(before.populations.save());
        after.land.fence = 20;
        for (HerdAnimal sheep : before.world.animals()) {
            after.add(Species.SHEEP, sheep.x, sheep.z).restore(sheep.region(), sheep.noYoungUntil());
        }
        after.now = 30L * DAY;
        after.playerDistance = 80;
        after.run(2_400);
        assertEquals(0, after.happened(Kind.DEPARTURE));
        assertEquals(60, after.world.animals().size());
        assertEquals(60, after.populations.count(Species.SHEEP, 50, 50));
    }

    @Test
    void aRemovalFromAnOlderVersionIsForgotten() {
        Life life = new Life(List.of(new Populations.SavedRegion(0, 0, 1, Map.of("sheep", 6), Map.of("sheep", -4))));
        life.playerDistance = 80;
        for (int i = 0; i < 6; i++) {
            life.add(Species.SHEEP, 50 + i, 50).restore(new Populations.RegionKey(0, 0), DAY);
        }
        life.run(2_400);
        assertEquals(6, life.world.animals().size());
    }

    @Test
    void wolvesWithoutPreyStillDisappear() {
        Life before = herd(Species.WOLF, 6);
        before.run(200);
        Life after = new Life(before.populations.save());
        for (HerdAnimal wolf : before.world.animals()) {
            after.add(Species.WOLF, wolf.x, wolf.z).restore(wolf.region(), wolf.noYoungUntil());
        }
        after.now = 30L * DAY;
        after.playerDistance = 80;
        after.run(2_400);
        assertTrue(after.happened(Kind.DEPARTURE) > 0);
    }

    @Test
    void numbersRiseAndFallWithoutPlayers() {
        double[] numbers = new double[Species.values().length];
        numbers[Species.SHEEP.ordinal()] = 20;
        numbers[Species.COW.ordinal()] = 10;
        numbers[Species.WOLF.ordinal()] = 12;
        Populations.after(numbers, 0, 5);
        assertTrue(numbers[Species.WOLF.ordinal()] < 8, "too many wolves should starve");
        Populations.after(numbers, 0, 60);
        assertTrue(numbers[Species.SHEEP.ordinal()] > 5 && numbers[Species.COW.ordinal()] > 2
                && numbers[Species.WOLF.ordinal()] > 2, "all should last: " + java.util.Arrays.toString(numbers));

        double[] alone = new double[Species.values().length];
        alone[Species.WOLF.ordinal()] = 6;
        Populations.after(alone, 0, 30);
        assertTrue(alone[Species.WOLF.ordinal()] < 0.1, "wolves without prey should die out");
    }
}
