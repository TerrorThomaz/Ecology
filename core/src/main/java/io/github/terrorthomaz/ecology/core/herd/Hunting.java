package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.Collection;

/** When a pack hunts, which animal it chooses, and when it gives up. */
final class Hunting {
    static final float HUNGRY = 0.5F;
    /** How far a pack notices a herd. */
    static final double SCENT = 96;
    /** From this close a pack attacks. */
    static final double ATTACK_FROM = 24;
    private static final int LONGEST_HUNT = 600;
    private static final int STARVING_HUNT = 1_200;
    private static final int AFTER_FAILURE = 1_200;
    private static final int AFTER_BEATING = 2_400;

    private Hunting() {
    }

    /** How many wolves one animal feeds from starving to satisfied. */
    static float meat(Species prey) {
        return prey == Species.COW ? 5 : 3;
    }

    static Herd closestPreyHerd(Herd pack, Collection<Herd> herds, long now) {
        Herd closest = null;
        double closestDistance = SCENT;
        for (Herd herd : herds) {
            double distance = Math.hypot(herd.x - pack.x, herd.z - pack.z);
            if (!herd.species.isPredator() && herd.huntable && now >= herd.outOfReachUntil && distance < closestDistance) {
                closest = herd;
                closestDistance = distance;
            }
        }
        return closest;
    }

    /** Predators take the easy ones: young, or far from the protection of the others. Lower is easier. */
    static double difficulty(Herd pack, HerdAnimal animal) {
        double away = Math.hypot(animal.x - pack.x, animal.z - pack.z);
        double alone = Math.hypot(animal.x - animal.herd.x, animal.z - animal.herd.z);
        boolean guarded = animal.species == Species.COW && animal.young && animal.herd.size > animal.herd.young;
        // Cows with calves fight back, so a pack prefers almost anything else.
        double danger = animal.species == Species.COW && animal.herd.young > 0 ? 15 : 0;
        return away - 1.5 * alone - (animal.young && !guarded ? 10 : 0) + danger;
    }

    static void start(Herd pack, HerdAnimal prey, long now) {
        pack.activity = Activity.HUNT;
        pack.prey = prey;
        pack.destination = null;
        pack.route = null;
        pack.wounds = 0;
        pack.huntEndsAt = now + (pack.hunger > 0.8F ? STARVING_HUNT : LONGEST_HUNT);
        pack.planAgainAt = now + 20;
    }

    /** Ends a hunt that failed. A pack that was beaten off stays away longer than one that was outrun. */
    static boolean isOver(Herd pack, long now) {
        boolean beaten = pack.wounds > pack.size;
        boolean gone = pack.prey == null || pack.prey.removed;
        boolean tooFar = !gone && Math.hypot(pack.prey.x - pack.x, pack.prey.z - pack.z) > 2 * ATTACK_FROM;
        if (!beaten && !gone && !tooFar && now < pack.huntEndsAt) {
            return false;
        }
        pack.prey = null;
        if (pack.hunger > HUNGRY) {
            pack.noHuntUntil = now + (beaten ? AFTER_BEATING : gone ? 0 : AFTER_FAILURE);
        }
        return true;
    }
}
