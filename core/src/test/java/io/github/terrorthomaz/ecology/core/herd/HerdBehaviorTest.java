package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class HerdBehaviorTest {
    private static Meadow scattered(Spot lake, int count, double spread) {
        Meadow meadow = new Meadow(lake);
        SplittableRandom random = new SplittableRandom(7);
        for (int i = 0; i < count; i++) {
            meadow.addSheep(random.nextDouble(-spread, spread), random.nextDouble(-spread, spread));
        }
        return meadow;
    }

    @Test
    void scatteredSheepGatherAndStayTogetherForThreeDays() {
        Meadow meadow = scattered(new Spot(30, 0), 16, 25);
        meadow.run(Meadow.DAY / 4);
        int samples = 0;
        int together = 0;
        for (int i = 0; i < 3 * 24; i++) {
            meadow.run(1_000);
            samples++;
            Herd largest = meadow.world.herds().getFirst();
            if (largest.size() >= 15) {
                together++;
            }
        }
        assertTrue(together >= 0.95 * samples, "together in " + together + " of " + samples + " checks");
    }

    @Test
    void needsStayUnderControlForThreeDays() {
        Meadow meadow = scattered(new Spot(30, 0), 16, 15);
        meadow.run(3 * Meadow.DAY);
        assertTrue(meadow.drinks > 16, "every sheep should drink more than once, drinks: " + meadow.drinks);
        for (HerdAnimal sheep : meadow.sheep) {
            assertTrue(sheep.needs().hunger() < 0.9F, "hunger " + sheep.needs());
            assertTrue(sheep.needs().thirst() < 0.9F, "thirst " + sheep.needs());
            assertTrue(sheep.needs().tiredness() < 0.95F, "tiredness " + sheep.needs());
        }
    }

    @Test
    void oneVeryThirstySheepIsNotOutvoted() {
        Meadow meadow = scattered(new Spot(30, 0), 16, 8);
        meadow.sheep.forEach(sheep -> sheep.needs = new Needs(0, 0, 0));
        HerdAnimal thirsty = meadow.sheep.getFirst();
        thirsty.needs = new Needs(0, 0.95F, 0);
        meadow.run(3_000);
        assertTrue(thirsty.needs().thirst() < 0.5F, "thirst " + thirsty.needs());
    }

    @Test
    void wholeHerdDrinksOnOneTrip() {
        Meadow meadow = scattered(new Spot(40, 0), 24, 10);
        meadow.sheep.forEach(sheep -> sheep.needs = new Needs(0, 0.7F, 0));
        meadow.run(3_000);
        for (HerdAnimal sheep : meadow.sheep) {
            assertTrue(sheep.needs().thirst() < 0.3F, "thirst " + sheep.needs());
        }
    }

    @Test
    void aHerdWalksToWaterThatAnotherHerdFound() {
        // Farther than a herd can see.
        Meadow meadow = new Meadow(new Spot(300, 0));
        for (int i = 0; i < 6; i++) {
            meadow.addSheep(i, 0).setNeeds(new Needs(0, 0.6F, 0));
        }
        meadow.addSheep(292.5, 0).setNeeds(new Needs(0, 0.6F, 0));
        meadow.run(12_000);
        for (HerdAnimal sheep : meadow.sheep) {
            assertTrue(sheep.needs().thirst() < 0.7F, "sheep at " + sheep.x() + " has thirst " + sheep.needs().thirst());
        }
    }

    @Test
    void drinkingPlacesAreRememberedOnceAndForgottenWhenUseless() {
        KnownWaters waters = new KnownWaters(List.of());
        waters.remember(new Spot(10, 10));
        waters.remember(new Spot(12, 12));
        waters.remember(new Spot(200, 10));
        assertEquals(2, waters.all().size());
        assertEquals(200, waters.closest(0, 0, 600, List.of(new Spot(10, 10))).x());
        waters.forget(new Spot(10, 10));
        assertEquals(1, waters.all().size());
    }

    @Test
    void waterWhereTwoAnimalsDrownedIsAvoided() {
        KnownWaters waters = new KnownWaters(List.of(new Spot(10, 10)));
        waters.drowned(new Spot(12, 10));
        assertEquals(1, waters.all().size());
        waters.drowned(new Spot(11, 9));
        waters.remember(new Spot(10, 10));
        assertEquals(0, waters.all().size());
        assertEquals(1, waters.withDangerous(List.of()).size());
    }

    @Test
    void aHerdOnItsWayCopesWithADrowningAtTheWater() {
        Spot lake = new Spot(40, 0);
        // Other waters must be known, or there is nothing to compare the lost one with.
        KnownWaters waters = new KnownWaters(List.of(lake, new Spot(500, 0)));
        Meadow meadow = new Meadow(lake, waters);
        for (int i = 0; i < 4; i++) {
            meadow.addSheep(i, 0).setNeeds(new Needs(0, 0.7F, 0));
        }
        // Something holds the herd up, so that the trip takes too long.
        meadow.fence = 8;
        // The search for a way does not see the fence.
        meadow.fenceIsVisible = false;
        meadow.run(200);
        Herd herd = meadow.world.herds().getFirst();
        assertEquals(Activity.DRINK, herd.activity());

        meadow.world.drowned(new HerdAnimal(99, Species.COW, Needs.START, 38, 64, 0));
        meadow.run(6_000);

        assertEquals(List.of(new Spot(500, 0)), waters.all(), "the herd gives up on the lake and on no other water");
        assertTrue(herd.poorWater.stream().noneMatch(Objects::isNull));
    }

    @Test
    void speciesFormSeparateHerds() {
        Meadow meadow = new Meadow(null);
        SplittableRandom random = new SplittableRandom(3);
        for (int i = 0; i < 24; i++) {
            meadow.add(Species.values()[i % 3], random.nextDouble(-8, 8), random.nextDouble(-8, 8));
        }
        meadow.run(6_000);
        assertEquals(3, meadow.world.herds().size());
        for (Herd herd : meadow.world.herds()) {
            assertEquals(8, herd.size());
            assertTrue(meadow.sheep.stream().filter(animal -> animal.herd() == herd)
                    .allMatch(animal -> animal.species() == herd.species()));
        }
    }

    @Test
    void sheepKeepSomeSpace() {
        Meadow meadow = scattered(new Spot(30, 0), 16, 8);
        meadow.run(6_000);
        double sum = 0;
        for (HerdAnimal sheep : meadow.sheep) {
            sum += meadow.sheep.stream().filter(other -> other != sheep)
                    .mapToDouble(other -> Math.hypot(other.x - sheep.x, other.z - sheep.z)).min().orElseThrow();
        }
        assertTrue(sum / 16 > 0.8, "average distance to the nearest sheep: " + sum / 16);
    }

    @Test
    void herdRestsAtNight() {
        Meadow meadow = scattered(null, 10, 8);
        meadow.now = 15_000;
        meadow.run(2_000);
        assertEquals(Activity.REST, meadow.world.herds().getFirst().activity());
        double x = meadow.sheep.getFirst().x;
        double z = meadow.sheep.getFirst().z;
        meadow.run(2_000);
        assertTrue(Math.hypot(meadow.sheep.getFirst().x - x, meadow.sheep.getFirst().z - z) < 6);
    }

    @Test
    void loneSheepWalksToTheHerd() {
        Meadow meadow = scattered(null, 10, 6);
        meadow.addSheep(45, 0);
        meadow.run(5_000);
        assertEquals(1, meadow.world.herds().size());
    }

    @Test
    void fencedHerdSettlesAfterAFailedTrip() {
        Meadow meadow = scattered(new Spot(40, 0), 10, 5);
        meadow.fence = 8;
        int trips = 0;
        for (int i = 0; i < 48; i++) {
            meadow.run(1_000);
            Activity activity = meadow.world.herds().getFirst().activity();
            if (activity == Activity.TRAVEL || activity == Activity.DRINK) {
                trips++;
            }
        }
        assertTrue(trips < 24, "a fenced herd should mostly graze and rest, but travelled in " + trips + " of 48 checks");
    }

    @Test
    void oneSheepThatCannotDrinkDoesNotStarveTheHerd() {
        HerdAnimal[] stuck = new HerdAnimal[1];
        Meadow meadow = new Meadow(new Spot(30, 0)) {
            @Override
            public boolean canDrink(HerdAnimal animal) {
                return animal != stuck[0] && super.canDrink(animal);
            }
        };
        for (int i = 0; i < 12; i++) {
            meadow.addSheep(i % 4 * 3, i / 4 * 3);
        }
        stuck[0] = meadow.sheep.getFirst();
        for (int i = 0; i < 48; i++) {
            meadow.run(1_000);
            for (HerdAnimal sheep : meadow.sheep) {
                assertTrue(sheep.needs().hunger() < 0.9F, "hunger " + sheep.needs() + " after " + i);
            }
        }
    }

    /** How far the herd, without the one very thirsty sheep, moves towards the lake while that sheep walks there. */
    private static double followsTheLeader(float thirstOfTheOthers) {
        double sum = 0;
        for (int run = 0; run < 10; run++) {
            Meadow meadow = scattered(new Spot(45, 0), 12 + run, 6);
            meadow.run(150);
            meadow.sheep.forEach(sheep -> sheep.needs = new Needs(0.1F, thirstOfTheOthers, 0));
            HerdAnimal leader = meadow.sheep.getFirst();
            leader.needs = new Needs(0.1F, 0.85F, 0);
            double before = centreWithout(meadow, leader);
            meadow.run(500);
            sum += centreWithout(meadow, leader) - before;
        }
        return sum / 10;
    }

    private static double centreWithout(Meadow meadow, HerdAnimal leader) {
        return meadow.sheep.stream().filter(sheep -> sheep != leader).mapToDouble(HerdAnimal::x).average().orElseThrow();
    }

    @Test
    void aThirstyHerdFollowsItsLeaderMoreThanAContentOne() {
        double content = followsTheLeader(0.05F);
        double thirsty = followsTheLeader(0.4F);
        assertTrue(thirsty > content + 2, "content herd moved " + content + ", thirsty herd " + thirsty);
        assertTrue(content > 0, "content herd moved " + content);
    }

    @Test
    void aWindingRouteNeverSendsAnAnimalToWhereItStands() {
        HerdAnimal sheep = new HerdAnimal(0, Species.SHEEP, new Needs(0, 0.9F, 0), 0.5, 64, 0.5);
        // Eight steps out and eight back, one block to the side.
        List<Spot> route = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            route.add(new Spot(i + 0.5, 64, 0.5));
        }
        for (int i = 7; i >= -12; i--) {
            route.add(new Spot(i + 0.5, 64, 1.5));
        }
        sheep.herd = new Herd(0, Species.SHEEP);
        sheep.herd.size = 1;
        sheep.ownTrip = new OwnTrip(OwnTrip.Reason.WATER, route, 1_000);
        Meadow land = new Meadow(null);
        SplittableRandom random = new SplittableRandom(3);
        for (int i = 0; i < 50; i++) {
            Order order = Steering.choose(sheep, sheep.herd, List.of(), land, random);
            assertTrue(Math.hypot(order.x() - sheep.x, order.z() - sheep.z) > 3, order.toString());
        }
    }
}
