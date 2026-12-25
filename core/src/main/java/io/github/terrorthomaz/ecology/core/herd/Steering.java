package io.github.terrorthomaz.ecology.core.herd;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The boids rules for one land animal: keep some space, follow the neighbours, stay with the herd.
 * See docs/BOIDS.md. Unlike birds, land animals mostly stand still and take short walks.
 */
final class Steering {
    /** From here on, a thirsty animal walks to the water by itself. */
    private static final double NEAR_WATER = 16;
    private static final double PULL_DISTANCE = 32;
    private static final double SHORTEST_WALK = 3.5;

    private Steering() {
    }

    static Order choose(HerdAnimal animal, Herd herd, List<HerdAnimal> neighbours, Land land, RandomGenerator random) {
        double centreX = herd.x - animal.x;
        double centreZ = herd.z - animal.z;
        double fromCentre = Math.hypot(centreX, centreZ);
        double comfort = herd.comfortRadius();

        Push push = new Push();
        push.keepSpace(animal, neighbours);

        if (animal.ownTrip != null) {
            if (animal.ownTrip.reason() == OwnTrip.Reason.FOOD && land.canEat(animal)) {
                return Order.EAT;
            }
            return followRoute(animal, animal.ownTrip.route(), 1.0, push, land, random);
        }
        if (herd.activity == Herd.Activity.DRINK && animal.needs.thirst() < 0.1F) {
            // Done drinking: step back and make room at the water.
            push.towards(animal.x - herd.destination.x(), animal.z - herd.destination.z(), 0.3);
            return fromCentre < comfort && random.nextBoolean() ? push.walk(animal, 3, 0.9) : Order.STAY;
        }

        // Before anything else, so an animal that cannot reach its herd does not starve on the way.
        boolean settled = herd.activity == Herd.Activity.GRAZE || herd.activity == Herd.Activity.REST;
        if (settled && animal.needs.hunger() > 0.7F && land.canEat(animal)) {
            return Order.EAT;
        }

        if (settled) {
            HerdAnimal leader = leaderToFollow(animal, herd, random);
            if (leader != null) {
                push.towards(leader.x - animal.x, leader.z - animal.z, 1);
                return push.walk(animal, 6, 1.0);
            }
        }

        switch (herd.activity) {
            case TRAVEL, DRINK -> {
                if (herd.route != null) {
                    boolean behind = fromCentre > 2 * comfort;
                    return followRoute(animal, herd.route, behind ? 1.2 : 1.0, push, land, random);
                }
                double left = herd.destination.distanceTo(animal.x, animal.z);
                if (herd.activity == Herd.Activity.DRINK && left < NEAR_WATER) {
                    if (!Double.isNaN(herd.destination.y())) {
                        return Order.walkExactly(herd.destination.x(), herd.destination.y(), herd.destination.z(), 1.0);
                    }
                    // Waiting for the herd here would keep the ones at the back away from the water.
                    push.towards(herd.destination.x() - animal.x, herd.destination.z() - animal.z, 1);
                    return push.walk(animal, Math.clamp(left, 2, 7), 1.0);
                }
                push.towards(herd.destination.x() - animal.x, herd.destination.z() - animal.z, 1);
                push.towards(centreX, centreZ, 0.6 * Math.min(1, fromCentre / comfort));
                push.follow(neighbours, 0.5);
                return push.walk(animal, 7, fromCentre > 2 * comfort ? 1.2 : 1.0);
            }
            case REST -> {
                if (fromCentre > comfort) {
                    push.towards(centreX, centreZ, 1);
                    return push.walk(animal, Math.min(6, fromCentre), 1.0);
                }
                return Order.STAY;
            }
            case GRAZE -> {
                if (fromCentre > 1.3 * comfort) {
                    push.towards(centreX, centreZ, 1);
                    return push.walk(animal, Math.min(7, fromCentre), fromCentre > 3 * comfort ? 1.2 : 1.0);
                }
                if (animal.needs.hunger() > 0.2F && land.canEat(animal)) {
                    return Order.EAT;
                }
                if (random.nextFloat() < 0.55F) {
                    return Order.STAY;
                }
                double angle = random.nextDouble(2 * Math.PI);
                push.towards(Math.cos(angle), Math.sin(angle), 1);
                push.follow(neighbours, 0.3);
                push.towards(centreX, centreZ, 0.3 * fromCentre / comfort);
                return push.walk(animal, 2 + random.nextInt(3), 0.9);
            }
            case HUNT -> {
                // Close by, the game's own attack takes over.
                HerdAnimal prey = herd.prey;
                if (prey == null || Math.hypot(prey.x - animal.x, prey.z - animal.z) < Hunting.ATTACK_FROM) {
                    return Order.STAY;
                }
                push.towards(prey.x - animal.x, prey.z - animal.z, 1);
                return push.walk(animal, 10, 1.2);
            }
        }
        throw new IllegalStateException("No steering for " + herd.activity);
    }

    /**
     * A member that sets out by itself pulls softly on the others. Those that lack the same thing are more
     * likely to come along, so a single animal can get a thirsty herd moving but leaves a content one in peace.
     */
    private static HerdAnimal leaderToFollow(HerdAnimal animal, Herd herd, RandomGenerator random) {
        for (HerdAnimal leader : herd.leaders) {
            double distance = Math.hypot(leader.x - animal.x, leader.z - animal.z);
            if (leader == animal || leader.ownTrip == null || distance < 4 || distance > PULL_DISTANCE) {
                continue;
            }
            float need = leader.ownTrip.reason().urgency(animal.needs);
            // Resting animals only get up for something they want themselves.
            boolean staysDown = herd.activity == Herd.Activity.REST && need < 0.4F;
            if (!staysDown && random.nextDouble() < Math.max(0.1, need) * (1 - distance / PULL_DISTANCE)) {
                return leader;
            }
        }
        return null;
    }

    static double distanceToRoute(HerdAnimal animal, List<Spot> route) {
        double distance = Double.MAX_VALUE;
        for (Spot spot : route) {
            distance = Math.min(distance, spot.distanceTo(animal.x, animal.z));
        }
        return distance;
    }

    /** Walks to a point a little farther along the route, seen from wherever this animal joined it. */
    private static Order followRoute(HerdAnimal animal, List<Spot> route, double speed, Push space, Land land,
            RandomGenerator random) {
        int closest = 0;
        double distance = Double.MAX_VALUE;
        for (int i = 0; i < route.size(); i++) {
            double here = route.get(i).distanceTo(animal.x, animal.z);
            // Later points win a tie, so nobody walks back where the route bends.
            if (here <= distance + 0.5) {
                closest = i;
                distance = Math.min(distance, here);
            }
        }
        // Animals far from the route first walk to it.
        int ahead = distance > 8 ? 0 : 4 + random.nextInt(6);
        int target = Math.min(closest + ahead, route.size() - 1);
        // Where the route winds, a point farther along it can still be so close that the animal would not move.
        while (target < route.size() - 1 && route.get(target).distanceTo(animal.x, animal.z) < SHORTEST_WALK) {
            target++;
        }
        Spot next = route.get(target);
        // Beside each other instead of in one spot, but on a trail one behind the other.
        int aside = land.isTrail((int) Math.floor(next.x()), (int) Math.floor(next.z())) ? 1 : 4;
        return Order.walkExactly(next.x() + aside * space.x, next.y(), next.z() + aside * space.z, speed);
    }

    /** Adds up the directions an animal is pulled in. */
    static final class Push {
        private double x;
        private double z;

        void towards(double dx, double dz, double weight) {
            double length = Math.hypot(dx, dz);
            if (length > 1.0E-4) {
                x += dx / length * weight;
                z += dz / length * weight;
            }
        }

        void keepSpace(HerdAnimal animal, List<HerdAnimal> neighbours) {
            double space = Habits.of(animal.species).personalSpace();
            for (HerdAnimal other : neighbours) {
                double dx = animal.x - other.x;
                double dz = animal.z - other.z;
                double distance = Math.hypot(dx, dz);
                if (distance < space) {
                    towards(dx, dz, 0.4 * (space - distance) / space);
                }
            }
        }

        void follow(List<HerdAnimal> neighbours, double weight) {
            double sumX = 0;
            double sumZ = 0;
            for (HerdAnimal other : neighbours) {
                sumX += other.headingX;
                sumZ += other.headingZ;
            }
            towards(sumX, sumZ, weight);
        }

        Order walk(HerdAnimal animal, double distance, double speed) {
            double length = Math.hypot(x, z);
            if (length < 1.0E-4) {
                return Order.STAY;
            }
            return Order.walk(animal.x + x / length * distance, animal.z + z / length * distance, speed);
        }
    }
}
