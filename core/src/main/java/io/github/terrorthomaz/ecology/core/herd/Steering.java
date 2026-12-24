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

    private Steering() {
    }

    static Order choose(HerdAnimal animal, Herd herd, List<HerdAnimal> neighbours, Land land, RandomGenerator random) {
        double centreX = herd.x - animal.x;
        double centreZ = herd.z - animal.z;
        double fromCentre = Math.hypot(centreX, centreZ);
        double comfort = herd.comfortRadius();

        Push push = new Push();
        push.keepSpace(animal, neighbours);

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

        switch (herd.activity) {
            case TRAVEL, DRINK -> {
                if (herd.route != null) {
                    return followRoute(animal, herd, push, random);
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
        }
        throw new IllegalStateException("No steering for " + herd.activity);
    }

    /** Walks to a point a little farther along the route, seen from wherever this animal joined it. */
    private static Order followRoute(HerdAnimal animal, Herd herd, Push space, RandomGenerator random) {
        List<Spot> route = herd.route;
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
        Spot next = route.get(Math.min(closest + ahead, route.size() - 1));
        boolean behind = Math.hypot(herd.x - animal.x, herd.z - animal.z) > 2 * herd.comfortRadius();
        // Beside each other instead of in one spot.
        return Order.walkExactly(next.x() + 4 * space.x, next.y(), next.z() + 4 * space.z, behind ? 1.2 : 1.0);
    }

    /** Adds up the directions an animal is pulled in. */
    private static final class Push {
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
