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
    /** On good grass a herd is never hungry, but after this long it goes to see something else. */
    private static final int CONTENT_FIELD_TIME = 4_800;
    /** While animals keep reaching the water, the others get this much longer. */
    private static final int WAIT_FOR_DRINKERS = 600;
    private static final int AFTER_PARTIAL_TRIP = 1_200;
    /** Looking for another way is slow, so a herd without one waits before it looks again. */
    private static final int AFTER_NO_ROUTE = 300;
    /** A trip may take longer for as long as the herd gets this many blocks closer each time. */
    private static final double PROGRESS = 5;
    private static final int LONGER_TRIP = 600;
    private static final int SEARCH_CHOICES = 24;
    private static final int VISITED_FIELDS = 4;
    /** A herd that is hungrier than this takes the closest food instead of a long walk. */
    private static final float TOO_HUNGRY_TO_ROAM = 0.6F;
    private static final double JOIN_DISTANCE = 64;
    /** A wolf that lost its pack hears it howl from far away. */
    private static final double HOWL_DISTANCE = 200;
    /** One leg of a longer trip. */
    private static final double LEG = 60;
    private static final double JOIN_ROUTE = 12;
    private static final int REACH_MEMORY = 600;
    private static final int WAY_OUT_MEMORY = 1_200;
    /** Shorter, because an animal that floats on may come closer to the shore. */
    private static final int NO_WAY_OUT_MEMORY = 300;
    /** Swimmers this close together would search the same water. */
    private static final double SAME_WATER = 16;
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

    private final List<NoWayOut> noWaysOut = new ArrayList<>();
    /** Whether this turn has had its slow search. */
    private boolean searched;

    private record WayOut(List<Spot> spots, long foundAt) {
    }

    private record NoWayOut(Spot from, RouteFinder.Area water) {
    }

    HerdPlanner(Land land, Populations populations, KnownWaters waters, RandomGenerator random) {
        this.waters = waters;
        this.populations = populations;
        this.land = land;
        this.random = random;
        this.routes = new RouteFinder(land);
    }

    /** Call before each turn. A turn does one slow search at most, so the budget can stop the next one. */
    void startTurn() {
        searched = false;
    }

    /** Plans as far as one turn allows. As long as the herd has choices left, the plan is not finished. */
    void plan(Herd herd, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        if (herd.choices.isEmpty()) {
            if ((herd.activity == Activity.TRAVEL || herd.activity == Activity.DRINK) && !isTripOver(herd, now)) {
                herd.planAgainAt = now + 40;
                return;
            }
            if (herd.activity == Activity.HUNT && !Hunting.isOver(herd, now)) {
                herd.planAgainAt = now + 20;
                return;
            }
            if (herd.grazingSince == 0) {
                herd.grazingSince = now;
            }
            boolean mayTravel = now >= herd.noTripsUntil;
            herd.choices.first(herd.species.isPredator() ? later -> huntOrRest(herd, others, animals, mayTravel, later)
                    : later -> grazeOrRest(herd, animals, mayTravel, later));
            if (mayTravel && herd.size < Habits.of(herd.species).joinBelow()) {
                herd.choices.first(later -> joinOthers(herd, others, animals, later));
            }
            if (now >= herd.noWaterTripsUntil && wantsWater(herd)) {
                herd.choices.first(later -> goDrink(herd, animals, later));
            }
        }
        choose(herd.choices, now);
    }

    private void choose(Choices choices, long now) {
        while (!searched && !choices.isEmpty()) {
            if (choices.next().isTaken(now)) {
                choices.clear();
            }
        }
    }

    private boolean huntOrRest(Herd pack, Collection<Herd> others, Collection<HerdAnimal> animals, boolean mayTravel, long now) {
        Herd near = Hunting.closestPreyHerd(pack, others, now);
        if (near != null) {
            pack.huntingGround = new Spot(near.x, near.z);
        }
        pack.choices.first(later -> roamOrRest(pack, animals, mayTravel, later));
        return pack.hunger > Hunting.HUNGRY && now >= pack.noHuntUntil && hunt(pack, others, animals, now);
    }

    private boolean roamOrRest(Herd pack, Collection<HerdAnimal> animals, boolean mayTravel, long now) {
        pack.choices.first(later -> {
            boolean lazy = pack.tiredness > 0.8F || land.isNight() || random.nextInt(3) == 0;
            return settle(pack, lazy ? Activity.REST : Activity.GRAZE, later, 300 + random.nextInt(300));
        });
        // A hungry pack that finds nothing here looks elsewhere, also at night.
        boolean wantsToMove = pack.hunger > Hunting.HUNGRY && now >= pack.noHuntUntil - AFTER_NO_ROUTE
                || now - pack.grazingSince > SAME_FIELD_TIME && !land.isNight();
        return mayTravel && wantsToMove && roam(pack, animals, now);
    }

    private boolean grazeOrRest(Herd herd, Collection<HerdAnimal> animals, boolean mayTravel, long now) {
        // A herd that is still hungry at nightfall looks for food first.
        boolean canSleep = herd.hunger < 0.6F;
        if (canSleep && land.isNight() || herd.tiredness > 0.8F) {
            return settle(herd, Activity.REST, now, 400 + random.nextInt(200));
        }
        herd.choices.first(later -> {
            boolean nap = herd.hunger < 0.2F && random.nextFloat() < herd.tiredness;
            return settle(herd, nap ? Activity.REST : Activity.GRAZE, later, 300 + random.nextInt(300));
        });
        boolean fieldIsDone = now - herd.grazingSince > SAME_FIELD_TIME
                || land.pasture(herd.species, herd.x, herd.z, random) < 0.4;
        boolean hungry = herd.hunger > 0.2F && fieldIsDone;
        boolean mayRoam = herd.hunger < TOO_HUNGRY_TO_ROAM && now >= herd.noFarPastureUntil;
        if (mayTravel && (hungry || mayRoam && now - herd.grazingSince > CONTENT_FIELD_TIME)) {
            herd.grazingSince = now;
            herd.choices.first(later -> {
                // Try another direction soon if this place has nothing to offer.
                herd.grazingSince = later - SAME_FIELD_TIME + AFTER_NO_ROUTE;
                return false;
            });
            herd.choices.first(later -> {
                if (!hungry) {
                    return false;
                }
                searched = true;
                land.findPasture(herd.species, herd.x, herd.z, random).ifPresent(pasture ->
                        herd.choices.first(evenLater -> moveOn(herd, pasture, animals, evenLater)));
                return false;
            });
            if (mayRoam) {
                searched = true;
                land.findNewPasture(herd.species, herd.x, herd.z, herd.visited, random).ifPresent(pasture -> {
                    herd.choices.first(later -> {
                        herd.noFarPastureUntil = later + AFTER_FAILED_TRIP;
                        return false;
                    });
                    herd.choices.first(later -> moveOn(herd, pasture, animals, later));
                });
            }
        }
        return false;
    }

    private boolean moveOn(Herd herd, Spot pasture, Collection<HerdAnimal> animals, long now) {
        Spot field = new Spot(herd.x, herd.z);
        if (!travel(herd, Activity.TRAVEL, pasture, animals, now)) {
            return false;
        }
        herd.leaveField(field, VISITED_FIELDS);
        return true;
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
            searched = true;
            herd.knownWater = land.findWater(herd.x, herd.y, herd.z, waters.withDangerous(herd.poorWater), random).orElse(null);
        }
        Spot water = herd.knownWater;
        if (water == null) {
            herd.choices.first(later -> {
                // There is nothing else, so the poor places are worth another try next time.
                herd.poorWater.clear();
                herd.noWaterTripsUntil = later + AFTER_NO_ROUTE;
                Spot lowest = lowestAround(herd.x, herd.y, herd.z);
                return lowest != null && travel(herd, Activity.TRAVEL, lowest, animals, later);
            });
            herd.choices.first(later -> goFar(herd, animals, later));
            return false;
        }
        herd.farWater = null;
        herd.tripWater = water;
        herd.choices.first(later -> {
            waters.forget(water);
            herd.avoid(water, POOR_PLACES);
            herd.noWaterTripsUntil = later + AFTER_NO_ROUTE;
            return false;
        });
        herd.choices.first(later -> travel(herd, Activity.DRINK, water, animals, later));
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
        herd.choices.first(later -> {
            double turn = random.nextBoolean() ? DETOUR : -DETOUR;
            double dx = leg.x() - herd.x;
            double dz = leg.z() - herd.z;
            return travel(herd, Activity.TRAVEL, new Spot(herd.x + dx * Math.cos(turn) - dz * Math.sin(turn),
                    herd.z + dx * Math.sin(turn) + dz * Math.cos(turn)), animals, later);
        });
        herd.choices.first(later -> travel(herd, Activity.TRAVEL, leg, animals, later));
        return false;
    }

    private Spot farWater(double x, double z, List<Spot> avoid) {
        List<Spot> poor = waters.withDangerous(avoid);
        Spot known = waters.closest(x, z, FAR_WATER, poor);
        if (known != null) {
            return known;
        }
        searched = true;
        return land.findFarWater(x, z, poor, random).orElse(null);
    }

    /** Closes in on a herd, or attacks when the pack is near enough. */
    private boolean hunt(Herd pack, Collection<Herd> others, Collection<HerdAnimal> animals, long now) {
        Herd target = Hunting.closestPreyHerd(pack, others, now);
        if (target == null) {
            // Back to where there was prey before, and otherwise anywhere.
            Spot ground = pack.huntingGround;
            pack.huntingGround = null;
            pack.choices.first(later -> {
                pack.noHuntUntil = later + AFTER_NO_ROUTE;
                return false;
            });
            return ground != null && travel(pack, Activity.TRAVEL, ground, animals, now);
        }
        List<HerdAnimal> inReach = animals.stream()
                .filter(animal -> !animal.species.isPredator() && animal.mayBeHunted && animal.herd != null
                        && Math.hypot(animal.x - pack.x, animal.z - pack.z) < Hunting.ATTACK_FROM
                        && Math.abs(animal.y - pack.y) < 8)
                .sorted(Comparator.comparingDouble(animal -> Hunting.difficulty(pack, animal)))
                .limit(4).toList();
        pack.choices.first(later -> {
            // Behind a fence or across a gorge. Try others first, and come back later in case someone left a gate open.
            target.outOfReachUntil = later + OUT_OF_REACH_MEMORY;
            pack.noHuntUntil = later + 2 * AFTER_NO_ROUTE;
            return false;
        });
        for (HerdAnimal prey : inReach.reversed()) {
            pack.choices.first(later -> {
                if (prey.removed || !canGetTo(pack, prey, animals, later)) {
                    return false;
                }
                Hunting.start(pack, prey, later);
                return true;
            });
        }
        HerdAnimal closest = animals.stream().filter(animal -> animal.herd == target && animal.mayBeHunted)
                .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - pack.x, animal.z - pack.z))).orElse(null);
        return inReach.isEmpty() && closest != null
                && travel(pack, Activity.TRAVEL, new Spot(closest.x, closest.z), animals, now);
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
        long arrivedHere = pack.grazingSince;
        pack.grazingSince = now;
        pack.choices.first(later -> {
            pack.grazingSince = arrivedHere;
            return false;
        });
        pack.choices.first(later -> {
            double angle = random.nextDouble(2 * Math.PI);
            double distance = random.nextDouble(30, 70);
            Spot spot = new Spot(pack.x + distance * Math.cos(angle), pack.z + distance * Math.sin(angle));
            return travel(pack, Activity.TRAVEL, spot, animals, later);
        });
        Spot better = pack.hunger > Hunting.HUNGRY && populations != null
                ? populations.betterHuntingGround(pack.x, pack.z) : null;
        return better != null && travel(pack, Activity.TRAVEL, towards(pack, better.x(), better.z()), animals, now);
    }

    /**
     * Whether a pack can walk up to an animal, such as through an open gate. The search starts at the prey,
     * because a closed pen is much smaller than the land around it.
     */
    private boolean canGetTo(Herd pack, HerdAnimal prey, Collection<HerdAnimal> animals, long now) {
        if (prey.reachCheckedAt == Long.MIN_VALUE || now - prey.reachCheckedAt > REACH_MEMORY) {
            HerdAnimal hunter = animals.stream().filter(animal -> animal.herd == pack)
                    .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - prey.x, animal.z - prey.z))).orElseThrow();
            searched = true;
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
        noWaysOut.removeIf(none -> now - none.water.foundAt() > NO_WAY_OUT_MEMORY);
        for (NoWayOut none : noWaysOut) {
            if (none.from.distanceTo(x, z) < SAME_WATER && none.water.contains(x, z)) {
                return null;
            }
        }
        List<Spot> found = routes.wayOut(x, z);
        if (found != null) {
            waysOut.add(new WayOut(found, now));
        } else {
            noWaysOut.add(new NoWayOut(new Spot(x, z), routes.lastArea(false, now)));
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
        if (!animal.choices.isEmpty()) {
            choose(animal.choices, now);
            return;
        }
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
        animal.choices.first(thirsty ? later -> goDrinkAlone(animal) : later -> {
            searched = true;
            land.findPasture(animal.species, animal.x, animal.z, random).ifPresent(pasture ->
                    animal.choices.first(evenLater -> setOut(animal, OwnTrip.Reason.FOOD, pasture, false, 0, evenLater)));
            return false;
        });
        choose(animal.choices, now);
    }

    private boolean goDrinkAlone(HerdAnimal animal) {
        Spot known = animal.herd.knownWater;
        boolean mayUseKnown = known != null && known.distanceTo(animal.x, animal.z) < WATER_MEMORY
                && animal.poorWater.stream().noneMatch(poor -> poor.distanceTo(known.x(), known.z()) < 8);
        searched |= !mayUseKnown;
        Spot water = mayUseKnown ? known
                : land.findWater(animal.x, animal.y, animal.z, waters.withDangerous(animal.poorWater), random).orElse(null);
        if (water == null) {
            animal.choices.first(later -> {
                animal.poorWater.clear();
                Spot lowest = lowestAround(animal.x, animal.y, animal.z);
                return lowest != null && setOut(animal, OwnTrip.Reason.WATER, lowest, false, 0, later);
            });
            // Along with the herd if that is on its way, because it is safer not to walk alone.
            animal.choices.first(later -> {
                Spot far = animal.herd.farWater != null ? animal.herd.farWater : farWater(animal.x, animal.z, animal.poorWater);
                if (far != null) {
                    Spot leg = towards(animal.x, animal.z, far.x(), far.z());
                    animal.choices.first(evenLater -> setOut(animal, OwnTrip.Reason.WATER, leg, false, 0, evenLater));
                }
                return false;
            });
            return false;
        }
        animal.choices.first(later -> {
            avoid(animal, water);
            return false;
        });
        animal.choices.first(later -> setOut(animal, OwnTrip.Reason.WATER, water, true, 0, later));
        return false;
    }

    /** Lets one animal set out alone, unless there is no way. */
    private boolean setOut(HerdAnimal animal, OwnTrip.Reason reason, Spot to, boolean toWater, double deepestDrop, long now) {
        if (isUnderRoof(animal)) {
            return false;
        }
        List<Spot> route = route(animal, to, toWater, deepestDrop);
        if (route == null) {
            if (deepestDrop == 0) {
                animal.choices.first(later -> setOut(animal, reason, to, toWater, JUMP, later));
            }
            return false;
        }
        animal.ownTrip = new OwnTrip(reason, route, now + Math.max(TRIP_TIME, 600 + 20L * route.size()));
        return true;
    }

    private static void avoid(HerdAnimal animal, Spot water) {
        animal.poorWater.add(water);
        if (animal.poorWater.size() > POOR_PLACES) {
            animal.poorWater.removeFirst();
        }
    }

    /**
     * The way from one animal to a place, or null. Whoever finds none may be trapped, perhaps in a steep pond or on a
     * ledge, and can try again with a deeper drop. Jumping down is better than starving.
     */
    private List<Spot> route(HerdAnimal from, Spot to, boolean toWater, double deepestDrop) {
        searched = true;
        List<Spot> route = routes.find(from.x, from.z, to, toWater, deepestDrop);
        return route != null && deepestDrop > 0 && routes.isTrap(from.x, from.z, route) ? null : route;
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
        herd.choices.first(later -> {
            herd.noTripsUntil = later + AFTER_NO_ROUTE;
            return false;
        });
        return travel(herd, Activity.TRAVEL, towards(herd, closest.x, closest.z), animals, now);
    }

    /** Sets out for a place, unless the land shows that there is no way to it. */
    private boolean travel(Herd herd, Activity activity, Spot destination, Collection<HerdAnimal> animals, long now) {
        return travel(herd, activity, destination, animals, 0, now);
    }

    private boolean travel(Herd herd, Activity activity, Spot destination, Collection<HerdAnimal> animals,
            double deepestDrop, long now) {
        HerdAnimal guide = animals.stream().filter(animal -> animal.herd == herd)
                .min(Comparator.comparingDouble(animal -> Math.hypot(animal.x - herd.x, animal.z - herd.z))).orElseThrow();
        List<Spot> route = null;
        // Under a roof the surface says nothing about the way, so the herd just walks in the right direction.
        if (!isUnderRoof(guide)) {
            route = route(guide, destination, activity == Activity.DRINK, deepestDrop);
            if (route == null) {
                if (deepestDrop == 0 && Math.max(herd.hunger, herd.thirst) > 0.9F) {
                    herd.choices.first(later -> travel(herd, activity, destination, animals, JUMP, later));
                }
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

    private static boolean settle(Herd herd, Activity activity, long now, int ticks) {
        herd.activity = activity;
        herd.destination = null;
        herd.route = null;
        herd.planAgainAt = now + ticks;
        return true;
    }
}
