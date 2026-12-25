package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.List;
import org.junit.jupiter.api.Test;

class HuntingTest {
    private static final Needs CONTENT = new Needs(0, 0, 0);

    /** Three wolves next to twelve animals of one species, about 20 blocks apart. */
    private static Meadow meadow(Species prey, float hungerOfTheWolves) {
        Meadow meadow = new Meadow(null);
        addGroup(meadow, prey, 12, 0);
        for (int i = 0; i < 3; i++) {
            meadow.add(Species.WOLF, 22 + 2 * i, 0).needs = new Needs(hungerOfTheWolves, 0, 0);
        }
        return meadow;
    }

    private static void addGroup(Meadow meadow, Species species, int count, double x) {
        for (int i = 0; i < count; i++) {
            meadow.add(species, x + i % 4 * 3, i / 4 * 3).needs = CONTENT;
        }
    }

    private static HerdAnimal wolf(Meadow meadow) {
        return meadow.sheep.stream().filter(animal -> animal.species == Species.WOLF).findFirst().orElseThrow();
    }

    /** The first prey the pack goes after within some time, or null. */
    private static HerdAnimal firstPrey(Meadow meadow) {
        for (int i = 0; i < 300; i++) {
            meadow.run(10);
            if (wolf(meadow).prey() != null) {
                return wolf(meadow).prey();
            }
        }
        return null;
    }

    @Test
    void onlyAHungryPackHunts() {
        assertNull(firstPrey(meadow(Species.SHEEP, 0.1F)));
        assertNotNull(firstPrey(meadow(Species.SHEEP, 0.7F)));
    }

    @Test
    void aPackFollowsAHerdThatIsFartherAway() {
        Meadow meadow = new Meadow(null);
        addGroup(meadow, Species.SHEEP, 12, 0);
        for (int i = 0; i < 3; i++) {
            meadow.add(Species.WOLF, 70 + 2 * i, 0).needs = new Needs(0.8F, 0, 0);
        }
        assertNotNull(firstPrey(meadow));
    }

    @Test
    void aPackReturnsToItsHuntingGround() {
        Meadow meadow = new Meadow(null);
        addGroup(meadow, Species.SHEEP, 12, 0);
        for (int i = 0; i < 3; i++) {
            meadow.add(Species.WOLF, 112 + 2 * i, 0).needs = new Needs(0.8F, 0, 0);
        }
        meadow.run(20);
        wolf(meadow).herd().huntingGround = new Spot(0, 0);
        assertNotNull(firstPrey(meadow));
    }

    @Test
    void theAnimalThatIsAloneIsChosen() {
        Meadow meadow = meadow(Species.SHEEP, 0.7F);
        HerdAnimal alone = meadow.addSheep(20, 14);
        assertEquals(alone, firstPrey(meadow));
    }

    @Test
    void animalsOutOfReachOrSwitchedOffAreLeftAlone() {
        Meadow fenced = meadow(Species.SHEEP, 0.9F);
        fenced.fence = 16;
        assertNull(firstPrey(fenced));

        Meadow off = meadow(Species.SHEEP, 0.9F);
        off.sheep.forEach(animal -> animal.setMayBeHunted(false));
        assertNull(firstPrey(off));
    }

    @Test
    void aNamedAnimalIsPreyLikeAnyOther() {
        Meadow meadow = meadow(Species.SHEEP, 0.9F);
        meadow.sheep.forEach(animal -> animal.setMarked(true));
        assertNotNull(firstPrey(meadow));
    }

    @Test
    void aKillFeedsThePack() {
        Meadow meadow = meadow(Species.SHEEP, 0.9F);
        HerdAnimal prey = firstPrey(meadow);
        assertNotNull(prey);
        prey.herd.size--;
        meadow.world.killed(wolf(meadow), prey);
        assertTrue(meadow.sheep.stream().filter(animal -> animal.species == Species.WOLF)
                .allMatch(animal -> animal.needs.hunger() < 0.1F), "wolves should be full");
    }

    @Test
    void aPackStopsAfterItsKill() {
        // The kill can come at any moment between two measurements of the pack's hunger.
        for (int moment = 0; moment < 4 * HerdWorld.REFRESH_TICKS; moment++) {
            Meadow meadow = meadow(Species.SHEEP, 0.9F);
            HerdAnimal prey = firstPrey(meadow);
            meadow.run(moment);
            meadow.world.killed(wolf(meadow), prey);
            meadow.world.remove(prey);
            for (int i = 0; i < 200; i++) {
                meadow.run(1);
                HerdAnimal next = wolf(meadow).prey();
                assertTrue(next == null || next == prey, "a full pack should not hunt again, moment " + moment);
            }
        }
    }

    @Test
    void oneFrightenedAnimalAlarmsItsHerdButNotAnother() {
        Meadow meadow = new Meadow(null);
        addGroup(meadow, Species.SHEEP, 12, 0);
        addGroup(meadow, Species.SHEEP, 6, 60);
        meadow.run(60);
        HerdAnimal first = meadow.sheep.getFirst();
        meadow.world.frighten(first, -6, 0, null, meadow.now);
        meadow.run(60);
        long afraid = meadow.sheep.stream().limit(12).filter(animal -> animal.isAfraid(meadow.now)).count();
        assertTrue(afraid >= 10, "only " + afraid + " noticed");
        assertTrue(meadow.sheep.stream().skip(12).noneMatch(animal -> animal.isAfraid(meadow.now)));
        meadow.run(Fear.LASTS + 100);
        assertTrue(meadow.sheep.stream().noneMatch(animal -> animal.isAfraid(meadow.now)), "the fear should pass");
    }

    private static double meanX(List<HerdAnimal> animals) {
        return animals.stream().mapToDouble(HerdAnimal::x).average().orElseThrow();
    }

    private static double spread(List<HerdAnimal> animals) {
        double x = meanX(animals);
        double z = animals.stream().mapToDouble(HerdAnimal::z).average().orElseThrow();
        return animals.stream().mapToDouble(animal -> Math.hypot(animal.x - x, animal.z - z)).average().orElseThrow();
    }

    private static Meadow startled(Species species) {
        Meadow meadow = new Meadow(null);
        addGroup(meadow, species, 12, 0);
        meadow.run(60);
        double x = meanX(meadow.sheep);
        meadow.sheep.forEach(animal -> meadow.world.frighten(animal, x - 8, 4, null, meadow.now));
        meadow.run(150);
        return meadow;
    }

    @Test
    void sheepRunTogetherAndPigsScatter() {
        Meadow sheep = startled(Species.SHEEP);
        Meadow pigs = startled(Species.PIG);
        assertTrue(meanX(sheep.sheep) > 12, "sheep ran to " + meanX(sheep.sheep));
        assertTrue(meanX(pigs.sheep) > 10, "pigs ran to " + meanX(pigs.sheep));
        assertTrue(spread(pigs.sheep) > 1.3 * spread(sheep.sheep),
                "pigs " + spread(pigs.sheep) + ", sheep " + spread(sheep.sheep));
    }

    @Test
    void cowsStandBetweenAWolfAndTheirCalves() {
        Meadow meadow = meadow(Species.COW, 0.1F);
        HerdAnimal calf = meadow.sheep.get(5);
        calf.setYoung(true);
        meadow.run(60);
        HerdAnimal wolf = wolf(meadow);
        List<HerdAnimal> cows = meadow.sheep.stream().filter(animal -> animal.species == Species.COW && !animal.young).toList();
        for (int i = 0; i < 20; i++) {
            cows.forEach(cow -> meadow.world.frighten(cow, wolf.x, wolf.z, wolf, meadow.now));
            meadow.run(20);
        }
        double cowsAway = cows.stream().mapToDouble(cow -> Math.hypot(cow.x - wolf.x, cow.z - wolf.z)).average().orElseThrow();
        assertTrue(cowsAway < Math.hypot(calf.x - wolf.x, calf.z - wolf.z) + 1, "cows are " + cowsAway + " away from the wolf");
        assertTrue(cows.stream().allMatch(cow -> Math.hypot(cow.x - calf.x, cow.z - calf.z) < 12), "cows left their calf");
    }

    @Test
    void aBadlyHurtWolfLeavesTheHuntToTheOthers() {
        Meadow meadow = meadow(Species.SHEEP, 0.9F);
        firstPrey(meadow);
        HerdAnimal wolf = wolf(meadow);
        assertNotNull(wolf.prey());
        wolf.setWeak(true);
        assertNull(wolf.prey());
        assertTrue(meadow.sheep.stream().anyMatch(animal -> animal.species == Species.WOLF && animal.prey() != null));
    }

    @Test
    void aPackThatIsHitTooOftenGivesUp() {
        Meadow meadow = meadow(Species.COW, 0.7F);
        HerdAnimal prey = firstPrey(meadow);
        HerdAnimal wolf = wolf(meadow);
        for (int i = 0; i < 4; i++) {
            meadow.world.frighten(wolf, prey.x, prey.z, prey, meadow.now);
        }
        meadow.run(100);
        assertNull(wolf.prey());
        meadow.run(1_000);
        assertNull(wolf.prey(), "the pack should stay away for a while");
    }

    @Test
    void anOpenFieldIsNoFarm() {
        Meadow meadow = new Meadow(null);
        RouteFinder routes = new RouteFinder(meadow);
        assertTrue(routes.canLeave(0, 0, 1_500));
        meadow.fence = 12;
        assertFalse(routes.canLeave(0, 0, 1_500));
    }
}
