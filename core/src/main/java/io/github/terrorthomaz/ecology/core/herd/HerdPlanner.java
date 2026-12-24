package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/** Chooses what a whole herd does next. This is where the slow questions about the land are asked. */
final class HerdPlanner {
    private static final int TRIP_TIME = 1_200;
    private static final int AFTER_FAILED_TRIP = 6_000;
    private static final int SAME_FIELD_TIME = 2_400;
    /** While animals keep reaching the water, the others get this much longer. */
    private static final int WAIT_FOR_DRINKERS = 600;
    private static final int AFTER_PARTIAL_TRIP = 1_200;
    /** Looking for another way is slow, so a herd without one waits before it looks again. */
    private static final int AFTER_NO_ROUTE = 300;
    /** A trip may take longer for as long as the herd gets this many blocks closer each time. */
    private static final double PROGRESS = 5;
    private static final int LONGER_TRIP = 600;
    private static final int SEARCH_CHOICES = 24;
    private static final double JOIN_DISTANCE = 64;
    private static final float STRAGGLER_THIRST = 0.8F;
    private static final double WATER_MEMORY = 120;
    private static final int POOR_PLACES = 6;
    private static final double JUMP = 3;

    private final Land land;
    private final RandomGenerator random;
    private final RouteFinder routes;

    HerdPlanner(Land land, RandomGenerator random) {
        this.land = land;
        this.random = random;
        this.routes = new RouteFinder(land);
    }

    void plan(Herd herd, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        if (herd.activity == Activity.TRAVEL || herd.activity == Activity.DRINK) {
            if (!isTripOver(herd, now)) {
                herd.planAgainAt = now + 40;
                return;
            }
        }

        if (herd.grazingSince == 0) {
            herd.grazingSince = now;
        }
        boolean mayTravel = now >= herd.noTripsUntil;
        if (now >= herd.noWaterTripsUntil && wantsWater(herd, now) && goDrink(herd, animals, now)) {
            return;
        }
        if (mayTravel && herd.size < Habits.of(herd.species).joinBelow() && joinOthers(herd, others, animals, now)) {
            return;
        }
        // A herd that is still hungry at nightfall looks for food first.
        boolean canSleep = herd.hunger < 0.6F;
        if (canSleep && land.isNight() || herd.tiredness > 0.8F) {
            settle(herd, Activity.REST, now, 400 + random.nextInt(200));
            return;
        }
        boolean fieldIsDone = now - herd.grazingSince > SAME_FIELD_TIME
                || land.pasture(herd.species, herd.x, herd.z, random) < 0.4;
        if (mayTravel && herd.hunger > 0.2F && fieldIsDone) {
            herd.grazingSince = now;
            Optional<Spot> pasture = land.findPasture(herd.species, herd.x, herd.z, random);
            if (pasture.isPresent() && travel(herd, Activity.TRAVEL, pasture.get(), animals, now)) {
                return;
            }
            // Try another direction soon if this place has nothing to offer.
            herd.grazingSince = now - SAME_FIELD_TIME + AFTER_NO_ROUTE;
        }
        boolean nap = herd.hunger < 0.2F && random.nextFloat() < herd.tiredness;
        settle(herd, nap ? Activity.REST : Activity.GRAZE, now, 300 + random.nextInt(300));
    }

    private static boolean isTripOver(Herd herd, long now) {
        double left = herd.destination.distanceTo(herd.x, herd.z);
        if (herd.activity == Activity.DRINK) {
            // Everyone gets a turn at the water before the herd moves on.
            if (herd.thirst < 0.15F && herd.highestThirst < STRAGGLER_THIRST) {
                return true;
            }
        } else if (left <= Math.max(4, herd.comfortRadius())) {
            return true;
        }
        if (now < herd.travelEndsAt) {
            return false;
        }
        if (herd.drankAt == 0 && herd.closestSoFar - left >= PROGRESS) {
            // Slow because of the hills, but still on its way.
            herd.closestSoFar = left;
            herd.travelEndsAt = now + LONGER_TRIP;
            return false;
        }
        if (herd.activity == Activity.TRAVEL) {
            herd.noTripsUntil = now + (herd.route == null ? AFTER_FAILED_TRIP : AFTER_PARTIAL_TRIP);
        } else if (herd.drankAt == 0) {
            herd.noWaterTripsUntil = now + (herd.route == null ? AFTER_FAILED_TRIP / 2 : AFTER_PARTIAL_TRIP);
            herd.avoid(herd.knownWater, POOR_PLACES);
        } else if (now - herd.drankAt < WAIT_FOR_DRINKERS && herd.thirst > 0.15F && !needsFoodMore(herd)) {
            return false;
        } else {
            // The water is fine, but someone cannot get there now. Try again soon.
            herd.noWaterTripsUntil = now + AFTER_PARTIAL_TRIP;
            herd.noStragglerTripsUntil = now + AFTER_FAILED_TRIP;
        }
        return true;
    }

    /** One very thirsty animal is not outvoted, but it cannot keep a hungry herd from eating either. */
    private static boolean wantsWater(Herd herd, long now) {
        if (needsFoodMore(herd)) {
            return false;
        }
        return herd.thirst > 0.5F || herd.highestThirst > STRAGGLER_THIRST && now >= herd.noStragglerTripsUntil;
    }

    private static boolean needsFoodMore(Herd herd) {
        return herd.hunger > 0.6F && herd.hunger > herd.thirst;
    }

    private boolean goDrink(Herd herd, Collection<HerdAnimal> animals, long now) {
        if (herd.knownWater == null || herd.knownWater.distanceTo(herd.x, herd.z) > WATER_MEMORY) {
            herd.knownWater = land.findWater(herd.x, herd.y, herd.z, herd.poorWater, random).orElse(null);
            if (herd.knownWater == null) {
                // There is nothing else, so the poor places are worth another try next time.
                herd.poorWater.clear();
                herd.noWaterTripsUntil = now + AFTER_NO_ROUTE;
                return searchDownhill(herd, animals, now);
            }
        }
        if (travel(herd, Activity.DRINK, herd.knownWater, animals, now)) {
            return true;
        }
        herd.avoid(herd.knownWater, POOR_PLACES);
        herd.noWaterTripsUntil = now + AFTER_NO_ROUTE;
        return false;
    }

    /** Water collects in the valleys, so a herd that knows of none heads for the lowest land around. */
    private boolean searchDownhill(Herd herd, Collection<HerdAnimal> animals, long now) {
        Spot lowest = null;
        double lowestHeight = herd.y;
        for (int i = 0; i < SEARCH_CHOICES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(30, 80);
            Spot spot = new Spot(herd.x + distance * Math.cos(angle), herd.z + distance * Math.sin(angle));
            double height = land.height((int) Math.floor(spot.x()), (int) Math.floor(spot.z()));
            if (height < lowestHeight) {
                lowest = spot;
                lowestHeight = height;
            }
        }
        return lowest != null && travel(herd, Activity.TRAVEL, lowest, animals, now);
    }

    private boolean joinOthers(Herd herd, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        Herd closest = null;
        double closestDistance = JOIN_DISTANCE;
        for (Herd other : others) {
            double distance = Math.hypot(other.x - herd.x, other.z - herd.z);
            // The smaller herd walks. Equal herds let the older one wait, so they do not swap places.
            boolean worthJoining = other.size > herd.size || other.size == herd.size && other.id < herd.id;
            if (other != herd && other.species == herd.species && worthJoining && distance < closestDistance) {
                closest = other;
                closestDistance = distance;
            }
        }
        if (closest == null) {
            return false;
        }
        if (travel(herd, Activity.TRAVEL, new Spot(closest.x, closest.z), animals, now)) {
            return true;
        }
        herd.noTripsUntil = now + AFTER_NO_ROUTE;
        return false;
    }

    /** Sets out for a place, unless the land shows that there is no way to it. */
    private boolean travel(Herd herd, Activity activity, Spot destination, Collection<HerdAnimal> animals, long now) {
        HerdAnimal guide = animals.stream().filter(animal -> animal.herd == herd)
                .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - herd.x, animal.z - herd.z))).orElseThrow();
        List<Spot> route = null;
        // Under a roof the surface says nothing about the way, so the herd just walks in the right direction.
        double surface = land.height((int) Math.floor(guide.x), (int) Math.floor(guide.z));
        if (Math.abs(surface - guide.y) < 2) {
            boolean toWater = activity == Activity.DRINK;
            route = routes.find(guide.x, guide.z, destination, toWater, 0);
            if (route == null && Math.max(herd.hunger, herd.thirst) > 0.9F) {
                // Trapped, perhaps in a steep pond or on a ledge. Jumping down is better than starving.
                route = routes.find(guide.x, guide.z, destination, toWater, JUMP);
            }
            if (route == null) {
                return false;
            }
        }
        herd.activity = activity;
        herd.route = route;
        herd.destination = route == null ? destination : route.getLast();
        herd.closestSoFar = herd.destination.distanceTo(herd.x, herd.z);
        herd.drankAt = 0;
        herd.shoreFound = false;
        herd.planAgainAt = now + 40;
        double length = route == null ? destination.distanceTo(herd.x, herd.z) : route.size();
        // Far water needs a longer walk, with time left over for detours.
        herd.travelEndsAt = now + Math.max(TRIP_TIME, (long) (600 + 20 * length));
        return true;
    }

    private static void settle(Herd herd, Activity activity, long now, int ticks) {
        herd.activity = activity;
        herd.destination = null;
        herd.route = null;
        herd.planAgainAt = now + ticks;
    }
}
