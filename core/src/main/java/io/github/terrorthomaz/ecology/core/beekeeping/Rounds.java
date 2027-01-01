package io.github.terrorthomaz.ecology.core.beekeeping;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Divides the hives of one world among its beekeepers, so that two who live close together do not walk to the same ones.
 *
 * @param <P> a place
 */
public final class Rounds<P> {
    private static final int NOVICE_HIVES = 4;
    /** A hive is free again when its beekeeper has not looked after it for this long, two minutes of play. */
    static final int FORGOTTEN = 2_400;

    private record Care(UUID keeper, long since) {
    }

    private final Map<P, Care> cares = new HashMap<>();

    /** How many hives a beekeeper can look after, for a villager level from 1 to 5. */
    public static int most(int level) {
        return NOVICE_HIVES + Math.clamp(level, 1, 5) - 1;
    }

    /** The hives that this beekeeper looks after from now on: the nearest that nobody else has. */
    public List<P> divide(UUID keeper, List<P> nearestFirst, int most, long now) {
        cares.values().removeIf(care -> care.keeper.equals(keeper) || now - care.since > FORGOTTEN);
        List<P> own = new ArrayList<>();
        for (P hive : nearestFirst) {
            if (own.size() < most && !cares.containsKey(hive)) {
                own.add(hive);
                cares.put(hive, new Care(keeper, now));
            }
        }
        return own;
    }
}
