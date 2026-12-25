package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Steering.Push;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * What an animal does when it is afraid. Sheep bunch up and run, cows put themselves between the danger
 * and their calves, and pigs run in all directions or turn around and bite.
 */
final class Fear {
    /** How far an animal notices a pack on the hunt. */
    static final double NOTICE = 14;
    static final int LASTS = 200;
    /** The part of an alarm that is left for the next animal, and what is too weak to care about. */
    static final float FADES = 0.85F;
    static final float FAINT = 0.3F;
    private static final double SAFE_DISTANCE = 28;
    private static final double STEP = 10;

    private Fear() {
    }

    static Order react(HerdAnimal animal, Herd herd, List<HerdAnimal> neighbours, RandomGenerator random) {
        double dx = animal.x - animal.threatX;
        double dz = animal.z - animal.threatZ;
        double distance = Math.hypot(dx, dz);
        // An enemy that is badly hurt has had enough, so it is left to limp away.
        boolean canFight = !animal.young && animal.threat != null && !animal.threat.removed && !animal.threat.weak;
        double speed = Habits.of(animal.species).flightSpeed();

        if (canFight && animal.species == Species.COW && herd.young > 0
                && Math.hypot(herd.youngX - animal.x, herd.youngZ - animal.z) < 20) {
            if (distance < 5) {
                return Order.FIGHT;
            }
            // Between the calves and the danger.
            double towardsX = animal.threatX - herd.youngX;
            double towardsZ = animal.threatZ - herd.youngZ;
            double length = Math.max(0.1, Math.hypot(towardsX, towardsZ));
            return Order.walk(herd.youngX + 3 * towardsX / length, herd.youngZ + 3 * towardsZ / length, speed);
        }
        if (canFight && animal.species == Species.PIG && distance < 4 && random.nextInt(3) > 0) {
            return Order.FIGHT;
        }
        if (distance > SAFE_DISTANCE) {
            return Order.STAY;
        }

        Push push = new Push();
        if (animal.species == Species.PIG) {
            double turn = random.nextDouble(-1.3, 1.3);
            push.towards(dx * Math.cos(turn) - dz * Math.sin(turn), dx * Math.sin(turn) + dz * Math.cos(turn), 1);
        } else {
            push.towards(dx, dz, 1);
            push.towards(herd.x - animal.x, herd.z - animal.z, 0.5);
            push.follow(neighbours, 0.5);
        }
        return push.walk(animal, STEP, speed);
    }
}
