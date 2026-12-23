package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.Collection;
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
    private static final double JOIN_DISTANCE = 64;
    private static final float STRAGGLER_THIRST = 0.8F;
    private static final double WATER_MEMORY = 160;

    private HerdPlanner() {
    }

    static void plan(Herd herd, Collection<Herd> others, Land land, long now, RandomGenerator random) {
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
        if (now >= herd.noWaterTripsUntil && wantsWater(herd, now) && goDrink(herd, land, now, random)) {
            return;
        }
        if (mayTravel && herd.size < Habits.of(herd.species).joinBelow() && joinOthers(herd, others, now)) {
            return;
        }
        if (land.isNight() || herd.tiredness > 0.8F) {
            settle(herd, Activity.REST, now, 400 + random.nextInt(200));
            return;
        }
        boolean fieldIsDone = now - herd.grazingSince > SAME_FIELD_TIME
                || land.pasture(herd.species, herd.x, herd.z, random) < 0.4;
        if (mayTravel && herd.hunger > 0.2F && fieldIsDone) {
            herd.grazingSince = now;
            Optional<Spot> pasture = land.findPasture(herd.species, herd.x, herd.z, random);
            if (pasture.isPresent()) {
                travel(herd, Activity.TRAVEL, pasture.get(), now);
                return;
            }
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
        if (herd.activity == Activity.DRINK && herd.drankAt > 0) {
            if (now - herd.drankAt < WAIT_FOR_DRINKERS) {
                return false;
            }
            // The water is fine, but someone cannot get there now. Try again soon.
            herd.noWaterTripsUntil = now + AFTER_PARTIAL_TRIP;
            herd.noStragglerTripsUntil = now + AFTER_FAILED_TRIP;
            herd.poorWater = herd.knownWater;
            herd.knownWater = null;
            return true;
        }
        if (herd.activity == Activity.DRINK) {
            herd.noWaterTripsUntil = now + AFTER_FAILED_TRIP / 2;
            herd.poorWater = herd.knownWater;
            herd.knownWater = null;
        } else {
            herd.noTripsUntil = now + AFTER_FAILED_TRIP;
        }
        return true;
    }

    /** One very thirsty animal is not outvoted, but it cannot keep a hungry herd from eating either. */
    private static boolean wantsWater(Herd herd, long now) {
        if (herd.hunger > 0.6F && herd.hunger > herd.thirst) {
            return false;
        }
        return herd.thirst > 0.5F || herd.highestThirst > STRAGGLER_THIRST && now >= herd.noStragglerTripsUntil;
    }

    private static boolean goDrink(Herd herd, Land land, long now, RandomGenerator random) {
        if (herd.knownWater == null || herd.knownWater.distanceTo(herd.x, herd.z) > WATER_MEMORY) {
            herd.knownWater = land.findWater(herd.x, herd.y, herd.z, herd.poorWater, random).orElse(null);
            // If there is nothing else, the poor water is worth another try next time.
            herd.poorWater = null;
        }
        if (herd.knownWater == null) {
            return false;
        }
        travel(herd, Activity.DRINK, herd.knownWater, now);
        return true;
    }

    private static boolean joinOthers(Herd herd, Collection<Herd> others, long now) {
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
        travel(herd, Activity.TRAVEL, new Spot(closest.x, closest.z), now);
        return true;
    }

    private static void travel(Herd herd, Activity activity, Spot destination, long now) {
        herd.activity = activity;
        herd.destination = destination;
        herd.drankAt = 0;
        herd.shoreFound = false;
        herd.planAgainAt = now + 40;
        // Far water needs a longer walk, with time left over for detours.
        long walk = (long) (600 + 20 * destination.distanceTo(herd.x, herd.z));
        herd.travelEndsAt = now + Math.max(TRIP_TIME, walk);
    }

    private static void settle(Herd herd, Activity activity, long now, int ticks) {
        herd.activity = activity;
        herd.destination = null;
        herd.planAgainAt = now + ticks;
    }
}
