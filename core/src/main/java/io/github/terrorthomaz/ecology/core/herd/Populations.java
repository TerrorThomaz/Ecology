package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * How many wild animals of each species live in each region of one dimension.
 *
 * <p>Animals that Minecraft has unloaded still count. A region where nobody has been for a day or more
 * catches up as plain numbers when an animal in it is loaded again, so it costs nothing in between.
 */
public final class Populations {
    /** The width of a region in blocks. */
    public static final int REGION = 256;
    static final int DAY = 24_000;
    /** After this many days away the numbers have settled, so counting on makes no difference. */
    private static final int LONGEST_ABSENCE = 60;
    /** How many grazers it takes to feed one wolf. */
    private static final double PREY_PER_WOLF = 8;
    // Per wolf and day, when prey is easy to find.
    private static final double KILLS = 0.25;
    private static final double FEW_PREY = 8;

    /** The place of a region, counted in regions from 0, 0. */
    public record RegionKey(int x, int z) {
        static RegionKey at(double x, double z) {
            return new RegionKey(Math.floorDiv((int) Math.floor(x), REGION), Math.floorDiv((int) Math.floor(z), REGION));
        }
    }

    /**
     * What is saved of one region.
     *
     * @param counts the animals that exist, by the key of their species
     * @param owed the animals that were born (or died, when negative) while nobody was there, and that still have
     *         to appear or disappear; only predators disappear
     */
    public record SavedRegion(int x, int z, long activeAt, Map<String, Integer> counts, Map<String, Integer> owed) {
    }

    private static final class Region {
        final int[] counts = new int[Species.values().length];
        final int[] owed = new int[Species.values().length];
        long activeAt;
    }

    private final Map<RegionKey, Region> regions = new LinkedHashMap<>();
    private final RandomGenerator random;
    private long time;

    public Populations(Collection<SavedRegion> saved, RandomGenerator random) {
        this.random = random;
        for (SavedRegion from : saved) {
            Region region = new Region();
            region.activeAt = from.activeAt;
            for (Species species : Species.values()) {
                region.counts[species.ordinal()] = Math.max(0, from.counts.getOrDefault(species.key(), 0));
                region.owed[species.ordinal()] = owed(species, from.owed.getOrDefault(species.key(), 0));
            }
            regions.put(new RegionKey(from.x, from.z), region);
        }
    }

    public List<SavedRegion> save() {
        List<SavedRegion> saved = new ArrayList<>();
        regions.forEach((key, region) -> {
            SavedRegion now = new SavedRegion(key.x, key.z, region.activeAt, byKey(region.counts), byKey(region.owed));
            if (!now.counts.isEmpty() || !now.owed.isEmpty()) {
                saved.add(now);
            }
        });
        return saved;
    }

    private static Map<String, Integer> byKey(int[] numbers) {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (Species species : Species.values()) {
            if (numbers[species.ordinal()] != 0) {
                result.put(species.key(), numbers[species.ordinal()]);
            }
        }
        return result;
    }

    /** Sets the age of the world in ticks. Unlike the server's own tick count it goes on after a restart. */
    public void setTime(long worldTime) {
        time = worldTime;
    }

    long time() {
        return time;
    }

    /** The number of wild animals in the region around a place. */
    public int count(Species species, double x, double z) {
        Region region = regions.get(RegionKey.at(x, z));
        return region == null ? 0 : region.counts[species.ordinal()];
    }

    /** Counts an animal in another region, or no longer when the new region is null. */
    void move(HerdAnimal animal, RegionKey to) {
        if (to == null ? animal.region == null : to.equals(animal.region)) {
            return;
        }
        int species = animal.species.ordinal();
        Region from = animal.region == null ? null : regions.get(animal.region);
        if (from != null) {
            from.counts[species] = Math.max(0, from.counts[species] - 1);
        }
        if (to != null) {
            region(to).counts[species]++;
        }
        animal.region = to;
    }

    private Region region(RegionKey key) {
        return regions.computeIfAbsent(key, k -> {
            Region region = new Region();
            region.activeAt = time;
            return region;
        });
    }

    /** Keeps the regions with loaded animals up to date, and lets one that was left alone catch up. */
    void refresh(Collection<HerdAnimal> animals) {
        Set<RegionKey> active = new HashSet<>();
        for (HerdAnimal animal : animals) {
            if (animal.region != null) {
                active.add(animal.region);
            }
        }
        for (RegionKey key : active) {
            Region region = region(key);
            long days = (time - region.activeAt) / DAY;
            region.activeAt = time;
            if (days > 0) {
                catchUp(key, region, (int) Math.min(days, LONGEST_ABSENCE));
            }
        }
    }

    /** How much room there is for young, from 1 (an empty region) to 0 (a full one). */
    double room(Species species, RegionKey key) {
        if (species.isPredator()) {
            // Packs roam, so the prey of the regions around counts too.
            double capacity = around(key, false) / PREY_PER_WOLF;
            return capacity <= 0 ? 0 : Math.max(0, 1 - around(key, true) / capacity);
        }
        Region region = regions.get(key);
        return region == null ? 1 : Math.max(0, 1 - (double) total(region, species) / Habits.of(species).perRegion());
    }

    private double around(RegionKey key, boolean predators) {
        double sum = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Region region = regions.get(new RegionKey(key.x + dx, key.z + dz));
                for (Species species : Species.values()) {
                    if (region != null && species.isPredator() == predators) {
                        sum += total(region, species);
                    }
                }
            }
        }
        return sum;
    }

    /** The middle of a neighbouring region with clearly more prey than this one, or null. */
    Spot betterHuntingGround(double x, double z) {
        RegionKey here = RegionKey.at(x, z);
        // Two more than here, so that a pack does not walk back and forth over every lamb.
        int most = preyIn(here) + 2;
        Spot best = null;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                RegionKey key = new RegionKey(here.x + dx, here.z + dz);
                if (preyIn(key) > most) {
                    most = preyIn(key);
                    best = new Spot((key.x + 0.5) * REGION, (key.z + 0.5) * REGION);
                }
            }
        }
        return best;
    }

    private int preyIn(RegionKey key) {
        Region region = regions.get(key);
        int prey = 0;
        for (Species species : Species.values()) {
            prey += region == null || species.isPredator() ? 0 : region.counts[species.ordinal()];
        }
        return prey;
    }

    private static int total(Region region, Species species) {
        return Math.max(0, region.counts[species.ordinal()] + region.owed[species.ordinal()]);
    }

    /**
     * Sheep, cows and pigs never disappear, because they can be someone's: a large pasture looks like open land.
     * Nobody keeps wild wolves.
     */
    private static int owed(Species species, int change) {
        return species.isPredator() ? change : Math.max(0, change);
    }

    private void catchUp(RegionKey key, Region region, int days) {
        double[] numbers = new double[Species.values().length];
        double preyHere = 0;
        for (Species species : Species.values()) {
            numbers[species.ordinal()] = total(region, species);
            preyHere += species.isPredator() ? 0 : total(region, species);
        }
        after(numbers, around(key, false) - preyHere, days);
        for (Species species : Species.values()) {
            int i = species.ordinal();
            // Rounded at random, so that small changes are not always lost.
            region.owed[i] = owed(species, (int) Math.floor(numbers[i] + random.nextDouble()) - region.counts[i]);
        }
    }

    /**
     * The same births, hunting and hunger as for loaded animals, as sums per day.
     *
     * @param numbers the animals per species, replaced by the result
     * @param preyNearby prey in other regions, which also feeds the predators
     */
    static void after(double[] numbers, double preyNearby, int days) {
        for (int day = 0; day < days; day++) {
            double prey = 0;
            double hunters = 0;
            for (Species species : Species.values()) {
                if (species.isPredator()) {
                    hunters += numbers[species.ordinal()];
                } else {
                    prey += numbers[species.ordinal()];
                }
            }
            double share = prey + preyNearby == 0 ? 0 : prey / (prey + preyNearby);
            double killed = Math.min(prey, share * hunters * KILLS * prey / (prey + FEW_PREY));
            for (Species species : Species.values()) {
                int i = species.ordinal();
                double number = numbers[i];
                double limit = species.isPredator() ? (prey + preyNearby) / PREY_PER_WOLF : Habits.of(species).perRegion();
                double change;
                if (number > limit) {
                    // More than the land feeds, so some starve.
                    change = (limit - number) * 0.25;
                } else {
                    change = number < 2 ? 0 : number * (1 - number / limit) / Habits.of(species).daysBetweenYoung();
                }
                if (!species.isPredator() && prey > 0) {
                    change -= killed * number / prey;
                }
                numbers[i] = Math.max(0, number + change);
            }
        }
    }

    /**
     * Takes one animal off the list of those that still have to appear or disappear.
     *
     * @return 1 when one should appear, -1 when one should disappear, or 0
     */
    int settleOne(Species species, RegionKey key, boolean canAppear) {
        Region region = regions.get(key);
        int owed = region == null ? 0 : region.owed[species.ordinal()];
        if (owed == 0 || owed > 0 && !canAppear) {
            return 0;
        }
        int one = Integer.signum(owed);
        region.owed[species.ordinal()] -= one;
        return one;
    }
}
