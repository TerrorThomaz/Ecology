package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.ArrayList;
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
    /** A wolf that lost its pack hears it howl from far away. */
    private static final double HOWL_DISTANCE = 200;
    /** One leg of a longer trip. */
    private static final double LEG = 60;
    private static final double JOIN_ROUTE = 12;
    private static final int REACH_MEMORY = 600;
    private static final int WAY_OUT_MEMORY = 1_200;
    private static final int OUT_OF_REACH_MEMORY = 3_000;
    /** A place from which an animal can reach fewer blocks than this counts as fenced in. */
    private static final int FARM_SIZE = 1_500;
    private static final int MOST_AREAS = 64;
    /** An animal that lacks something this badly no longer waits for its herd. */
    private static final float OWN_WAY = 0.8F;
    private static final int BETWEEN_OWN_TRIPS = 200;
    private static final double WATER_MEMORY = 120;
    private static final int POOR_PLACES = 6;
    /** How far a thirsty herd walks to water that other animals have found. */
    private static final double FAR_WATER = 600;
    /** This close to the place, the herd should see the water itself. */
    private static final double AT_FAR_WATER = 48;
    /** When something is in the way, the next leg goes past it on one side. */
    private static final double DETOUR = 0.9;
    private static final double JUMP = 3;

    private final Land land;
    /** Null when populations are switched off. */
    private final Populations populations;
    private final KnownWaters waters;
    private final RandomGenerator random;
    private final RouteFinder routes;
    private final List<WayOut> waysOut = new ArrayList<>();
    /** What the last searches for a fence found, so that a herd in one field needs only one. */
    private final List<RouteFinder.Area> areas = new ArrayList<>();

    private record WayOut(List<Spot> spots, long foundAt) {
    }

    HerdPlanner(Land land, Populations populations, KnownWaters waters, RandomGenerator random) {
        this.waters = waters;
        this.populations = populations;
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

        if (herd.activity == Activity.HUNT && !Hunting.isOver(herd, now)) {
            herd.planAgainAt = now + 20;
            return;
        }

        if (herd.grazingSince == 0) {
            herd.grazingSince = now;
        }
        boolean mayTravel = now >= herd.noTripsUntil;
        if (now >= herd.noWaterTripsUntil && wantsWater(herd) && goDrink(herd, animals, now)) {
            return;
        }
        if (mayTravel && herd.size < Habits.of(herd.species).joinBelow() && joinOthers(herd, others, animals, now)) {
            return;
        }
        if (herd.species.isPredator()) {
            Herd near = Hunting.closestPreyHerd(herd, others, now);
            if (near != null) {
                herd.huntingGround = new Spot(near.x, near.z);
            }
            if (herd.hunger > Hunting.HUNGRY && now >= herd.noHuntUntil && hunt(herd, others, animals, now)) {
                return;
            }
            // A hungry pack that finds nothing here looks elsewhere, also at night.
            boolean wantsToMove = herd.hunger > Hunting.HUNGRY && now >= herd.noHuntUntil - AFTER_NO_ROUTE
                    || now - herd.grazingSince > SAME_FIELD_TIME && !land.isNight();
            if (mayTravel && wantsToMove && roam(herd, animals, now)) {
                herd.grazingSince = now;
                return;
            }
            boolean lazy = herd.tiredness > 0.8F || land.isNight() || random.nextInt(3) == 0;
            settle(herd, lazy ? Activity.REST : Activity.GRAZE, now, 300 + random.nextInt(300));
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

    private boolean isTripOver(Herd herd, long now) {
        double left = herd.destination.distanceTo(herd.x, herd.z);
        if (herd.activity == Activity.DRINK) {
            // Everyone gets a turn at the water before the herd moves on.
            if (herd.thirst < 0.15F) {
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
            waters.forget(herd.tripWater);
            herd.avoid(herd.tripWater, POOR_PLACES);
        } else if (now - herd.drankAt < WAIT_FOR_DRINKERS && herd.thirst > 0.15F && !needsFoodMore(herd)) {
            return false;
        } else {
            // The water is fine, but someone cannot get there now. Try again soon.
            herd.noWaterTripsUntil = now + AFTER_PARTIAL_TRIP;
        }
        return true;
    }

    private static boolean wantsWater(Herd herd) {
        return herd.thirst > 0.5F && !needsFoodMore(herd);
    }

    private static boolean needsFoodMore(Herd herd) {
        return herd.hunger > 0.6F && herd.hunger > herd.thirst;
    }

    private boolean goDrink(Herd herd, Collection<HerdAnimal> animals, long now) {
        if (herd.knownWater == null || herd.knownWater.distanceTo(herd.x, herd.z) > WATER_MEMORY) {
            herd.knownWater = land.findWater(herd.x, herd.y, herd.z, waters.withDangerous(herd.poorWater), random).orElse(null);
            if (herd.knownWater == null) {
                if (goFar(herd, animals, now)) {
                    return true;
                }
                // There is nothing else, so the poor places are worth another try next time.
                herd.poorWater.clear();
                herd.noWaterTripsUntil = now + AFTER_NO_ROUTE;
                Spot lowest = lowestAround(herd.x, herd.y, herd.z);
                return lowest != null && travel(herd, Activity.TRAVEL, lowest, animals, now);
            }
        }
        herd.farWater = null;
        herd.tripWater = herd.knownWater;
        if (travel(herd, Activity.DRINK, herd.tripWater, animals, now)) {
            return true;
        }
        waters.forget(herd.knownWater);
        herd.avoid(herd.knownWater, POOR_PLACES);
        herd.noWaterTripsUntil = now + AFTER_NO_ROUTE;
        return false;
    }

    /** Walks one leg towards water that is too far away to see. On the way the herd keeps looking around. */
    private boolean goFar(Herd herd, Collection<HerdAnimal> animals, long now) {
        if (herd.farWater != null && herd.farWater.distanceTo(herd.x, herd.z) < AT_FAR_WATER) {
            // It has arrived, and there is nothing to drink.
            waters.forget(herd.farWater);
            herd.avoid(herd.farWater, POOR_PLACES);
            herd.farWater = null;
        }
        if (herd.farWater == null) {
            herd.farWater = farWater(herd.x, herd.z, herd.poorWater);
        }
        if (herd.farWater == null) {
            return false;
        }
        Spot leg = towards(herd, herd.farWater.x(), herd.farWater.z());
        if (travel(herd, Activity.TRAVEL, leg, animals, now)) {
            return true;
        }
        double turn = random.nextBoolean() ? DETOUR : -DETOUR;
        double dx = leg.x() - herd.x;
        double dz = leg.z() - herd.z;
        return travel(herd, Activity.TRAVEL, new Spot(herd.x + dx * Math.cos(turn) - dz * Math.sin(turn),
                herd.z + dx * Math.sin(turn) + dz * Math.cos(turn)), animals, now);
    }

    private Spot farWater(double x, double z, List<Spot> avoid) {
        List<Spot> poor = waters.withDangerous(avoid);
        Spot known = waters.closest(x, z, FAR_WATER, poor);
        return known != null ? known : land.findFarWater(x, z, poor, random).orElse(null);
    }

    /** Closes in on a herd, or attacks when the pack is near enough. */
    private boolean hunt(Herd pack, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        Herd target = Hunting.closestPreyHerd(pack, others, now);
        if (target == null) {
            // Back to where there was prey before, and otherwise anywhere.
            Spot ground = pack.huntingGround;
            pack.huntingGround = null;
            if (ground != null && travel(pack, Activity.TRAVEL, ground, animals, now)) {
                return true;
            }
            pack.noHuntUntil = now + AFTER_NO_ROUTE;
            return false;
        }
        List<HerdAnimal> choices = animals.stream()
                .filter(animal -> !animal.species.isPredator() && animal.mayBeHunted && animal.herd != null
                        && Math.hypot(animal.x - pack.x, animal.z - pack.z) < Hunting.ATTACK_FROM
                        && Math.abs(animal.y - pack.y) < 8)
                .sorted(Comparator.comparingDouble(animal -> Hunting.difficulty(pack, animal)))
                .limit(4).toList();
        for (HerdAnimal prey : choices) {
            if (canGetTo(pack, prey, animals, now)) {
                Hunting.start(pack, prey, now);
                return true;
            }
        }
        HerdAnimal closest = animals.stream().filter(animal -> animal.herd == target && animal.mayBeHunted)
                .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - pack.x, animal.z - pack.z))).orElse(null);
        if (choices.isEmpty() && closest != null
                && travel(pack, Activity.TRAVEL, new Spot(closest.x, closest.z), animals, now)) {
            return true;
        }
        // Behind a fence or across a gorge. Try others first, and come back later in case someone left a gate open.
        target.outOfReachUntil = now + OUT_OF_REACH_MEMORY;
        pack.noHuntUntil = now + 2 * AFTER_NO_ROUTE;
        return false;
    }

    private static Spot towards(Herd herd, double x, double z) {
        return towards(herd.x, herd.z, x, z);
    }

    private static Spot towards(double fromX, double fromZ, double x, double z) {
        double part = Math.min(1, LEG / Math.max(1, Math.hypot(x - fromX, z - fromZ)));
        return new Spot(fromX + part * (x - fromX), fromZ + part * (z - fromZ));
    }

    /** Hungry wolves find their way to a region with more prey, also when nobody has that land loaded. */
    private boolean roam(Herd pack, Collection<HerdAnimal> animals, long now) {
        Spot better = pack.hunger > Hunting.HUNGRY && populations != null
                ? populations.betterHuntingGround(pack.x, pack.z) : null;
        if (better != null && travel(pack, Activity.TRAVEL, towards(pack, better.x(), better.z()), animals, now)) {
            return true;
        }
        double angle = random.nextDouble(2 * Math.PI);
        double distance = random.nextDouble(30, 70);
        Spot spot = new Spot(pack.x + distance * Math.cos(angle), pack.z + distance * Math.sin(angle));
        return travel(pack, Activity.TRAVEL, spot, animals, now);
    }

    /**
     * Whether a pack can walk up to an animal, such as through an open gate. The search starts at the prey,
     * because a closed pen is much smaller than the land around it.
     */
    private boolean canGetTo(Herd pack, HerdAnimal prey, Collection<HerdAnimal> animals, long now) {
        if (prey.reachCheckedAt == Long.MIN_VALUE || now - prey.reachCheckedAt > REACH_MEMORY) {
            HerdAnimal hunter = animals.stream().filter(animal -> animal.herd == pack)
                    .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - prey.x, animal.z - prey.z))).orElseThrow();
            boolean indoors = isUnderRoof(prey) || isUnderRoof(hunter);
            prey.outOfReach = !(indoors ? land.canWalkIndoors(hunter, prey)
                    : routes.isConnected(prey.x, prey.z, hunter.x, hunter.z));
            prey.reachCheckedAt = now;
        }
        return !prey.outOfReach;
    }

    /**
     * Whether an animal is behind a fence or under a roof. Such animals are probably someone's farm.
     * The result may be up to {@code memory} ticks old.
     */
    boolean isEnclosed(HerdAnimal animal, long now, int memory) {
        if (animal.enclosedCheckedAt == Long.MIN_VALUE || now - animal.enclosedCheckedAt > memory) {
            if (isUnderRoof(animal)) {
                animal.enclosed = true;
                animal.enclosedCheckedAt = now;
            } else {
                RouteFinder.Area area = areaAround(animal.x, animal.z, now, memory);
                animal.enclosed = !area.isOpen();
                // As old as the search itself, or an answer could be passed on forever.
                animal.enclosedCheckedAt = area.foundAt();
            }
        }
        return animal.enclosed;
    }

    private RouteFinder.Area areaAround(double x, double z, long now, int memory) {
        areas.removeIf(area -> now - area.foundAt() > memory);
        for (RouteFinder.Area area : areas) {
            if (area.contains(x, z)) {
                return area;
            }
        }
        RouteFinder.Area found = routes.lastArea(routes.canLeave(x, z, FARM_SIZE), now);
        // Nothing is found from inside a wall or a fence, so that answer is only for this animal.
        if (!found.columns().isEmpty()) {
            areas.add(found);
        }
        if (areas.size() > MOST_AREAS) {
            areas.removeFirst();
        }
        return found;
    }

    /** The way out of the water for a swimming animal, or null. The others that swim nearby can use it too. */
    List<Spot> wayOut(double x, double z, long now) {
        waysOut.removeIf(way -> now - way.foundAt > WAY_OUT_MEMORY);
        for (WayOut way : waysOut) {
            for (int i = 0; i < way.spots.size(); i++) {
                if (way.spots.get(i).distanceTo(x, z) < 2) {
                    return way.spots.subList(i, way.spots.size());
                }
            }
        }
        List<Spot> found = routes.wayOut(x, z);
        if (found != null) {
            waysOut.add(new WayOut(found, now));
        }
        return found;
    }

    boolean isRoomy(double x, double z) {
        return routes.isRoomy(x, z);
    }

    /** Water collects in the valleys, so a herd that knows of none heads for the lowest land around. */
    private Spot lowestAround(double x, double y, double z) {
        Spot lowest = null;
        double lowestHeight = y;
        for (int i = 0; i < SEARCH_CHOICES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(30, 80);
            Spot spot = new Spot(x + distance * Math.cos(angle), z + distance * Math.sin(angle));
            double height = land.height((int) Math.floor(spot.x()), (int) Math.floor(spot.z()));
            if (height < lowestHeight) {
                lowest = spot;
                lowestHeight = height;
            }
        }
        return lowest;
    }

    /** Lets an animal that cannot wait any longer set out by itself, and ends its trip when it is done. */
    void planOwnTrip(HerdAnimal animal, long now) {
        OwnTrip trip = animal.ownTrip;
        if (trip != null) {
            boolean satisfied = trip.reason().urgency(animal.needs) < 0.3F;
            // Nothing to drink at the end means that this was only a guess, so it looks on from there.
            boolean arrived = trip.reason() == OwnTrip.Reason.WATER && !land.canDrink(animal)
                    && trip.destination().distanceTo(animal.x, animal.z) < 3;
            if (!satisfied && !arrived && now < trip.endsAt()) {
                return;
            }
            animal.ownTrip = null;
            if (!satisfied) {
                if (trip.reason() == OwnTrip.Reason.WATER) {
                    avoid(animal, trip.destination());
                }
                animal.noOwnTripsUntil = now + AFTER_NO_ROUTE;
            }
            return;
        }
        Herd herd = animal.herd;
        if (now < animal.noOwnTripsUntil || now < herd.noOwnTripsUntil) {
            return;
        }
        boolean thirsty = animal.needs.thirst() > OWN_WAY && animal.needs.thirst() >= animal.needs.hunger();
        boolean hungry = animal.needs.hunger() > OWN_WAY && !thirsty && !animal.species.isPredator();
        // The herd is already on its way, and this animal can get there with the others.
        boolean helped = thirsty && herd.activity == Activity.DRINK
                && (herd.route == null || Steering.distanceToRoute(animal, herd.route) < JOIN_ROUTE);
        if (!thirsty && !hungry || helped || hungry && land.canEat(animal)) {
            return;
        }
        herd.noOwnTripsUntil = now + BETWEEN_OWN_TRIPS;
        animal.noOwnTripsUntil = now + AFTER_PARTIAL_TRIP;
        List<Spot> route = thirsty ? ownWayToWater(animal) : land.findPasture(animal.species, animal.x, animal.z, random)
                .map(pasture -> route(animal, pasture, false, true)).orElse(null);
        if (route != null) {
            animal.ownTrip = new OwnTrip(thirsty ? OwnTrip.Reason.WATER : OwnTrip.Reason.FOOD, route,
                    now + Math.max(TRIP_TIME, 600 + 20L * route.size()));
        }
    }

    private List<Spot> ownWayToWater(HerdAnimal animal) {
        Spot known = animal.herd.knownWater;
        boolean mayUseKnown = known != null && known.distanceTo(animal.x, animal.z) < WATER_MEMORY
                && animal.poorWater.stream().noneMatch(poor -> poor.distanceTo(known.x(), known.z()) < 8);
        Spot water = mayUseKnown ? known
                : land.findWater(animal.x, animal.y, animal.z, waters.withDangerous(animal.poorWater), random).orElse(null);
        if (water == null) {
            // Along with the herd if that is on its way, because it is safer not to walk alone.
            Spot far = animal.herd.farWater != null ? animal.herd.farWater : farWater(animal.x, animal.z, animal.poorWater);
            List<Spot> leg = far == null ? null : route(animal, towards(animal.x, animal.z, far.x(), far.z()), false, true);
            if (leg != null) {
                return leg;
            }
            animal.poorWater.clear();
            Spot lowest = lowestAround(animal.x, animal.y, animal.z);
            return lowest == null ? null : route(animal, lowest, false, true);
        }
        List<Spot> route = route(animal, water, true, true);
        if (route == null) {
            avoid(animal, water);
        }
        return route;
    }

    private static void avoid(HerdAnimal animal, Spot water) {
        animal.poorWater.add(water);
        if (animal.poorWater.size() > POOR_PLACES) {
            animal.poorWater.removeFirst();
        }
    }

    /** The way from one animal to a place, or null. Under a roof the surface says nothing about the way. */
    private List<Spot> route(HerdAnimal from, Spot to, boolean toWater, boolean mayJump) {
        if (isUnderRoof(from)) {
            return null;
        }
        List<Spot> route = routes.find(from.x, from.z, to, toWater, 0);
        // Trapped, perhaps in a steep pond or on a ledge. Jumping down is better than starving.
        if (route != null || !mayJump) {
            return route;
        }
        route = routes.find(from.x, from.z, to, toWater, JUMP);
        return route != null && routes.isTrap(from.x, from.z, route) ? null : route;
    }

    private boolean isUnderRoof(HerdAnimal animal) {
        double surface = land.height((int) Math.floor(animal.x), (int) Math.floor(animal.z));
        return !(Math.abs(surface - animal.y) < 2);
    }

    private boolean joinOthers(Herd herd, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        Herd closest = null;
        double closestDistance = herd.species.isPredator() ? HOWL_DISTANCE : JOIN_DISTANCE;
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
        if (travel(herd, Activity.TRAVEL, towards(herd, closest.x, closest.z), animals, now)) {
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
        // Under a roof the herd just walks in the right direction.
        if (!isUnderRoof(guide)) {
            route = route(guide, destination, activity == Activity.DRINK, Math.max(herd.hunger, herd.thirst) > 0.9F);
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
