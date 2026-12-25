package io.github.terrorthomaz.ecology.core.land;

import java.util.HashMap;
import java.util.Map;

/** Limits how much the land may change per day in each region of 256 by 256 blocks. */
public final class RegionBudget {
    private static final int REGION = 256;

    private record Region(int x, int z) {
    }

    private final int perDay;
    private final Map<Region, Integer> used = new HashMap<>();
    private long day = -1;

    public RegionBudget(int perDay) {
        this.perDay = perDay;
    }

    public boolean hasLeft(int x, int z, long now) {
        if (now / GroundMemory.DAY != day) {
            day = now / GroundMemory.DAY;
            used.clear();
        }
        return used.getOrDefault(region(x, z), 0) < perDay;
    }

    public void use(int x, int z) {
        used.merge(region(x, z), 1, Integer::sum);
    }

    private static Region region(int x, int z) {
        return new Region(Math.floorDiv(x, REGION), Math.floorDiv(z, REGION));
    }
}
