package io.github.terrorthomaz.ecology.core.herd;

import java.util.List;

/**
 * A trip that one animal makes by itself, because it cannot wait for its herd. The others are free to follow.
 *
 * @param reason what it lacks
 * @param route the way there from where the animal set out
 */
record OwnTrip(Reason reason, List<Spot> route, long endsAt) {
    enum Reason {
        FOOD,
        WATER;

        float urgency(Needs needs) {
            return this == FOOD ? needs.hunger() : needs.thirst();
        }
    }

    Spot destination() {
        return route.getLast();
    }
}
