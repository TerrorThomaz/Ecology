package io.github.terrorthomaz.ecology.core.herd;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Places in one dimension where some animal drank, which every herd can find its way back to.
 * One place per square of land is enough, so this stays small however long the world exists.
 */
public final class KnownWaters {
    private static final int SQUARE = 64;
    private static final int MOST = 2_000;
    private static final int MOST_DEATHS = 100;
    private static final double NEAR = 24;

    private record Square(int x, int z) {
        static Square of(Spot spot) {
            return new Square(Math.floorDiv((int) Math.floor(spot.x()), SQUARE), Math.floorDiv((int) Math.floor(spot.z()), SQUARE));
        }
    }

    private final Map<Square, Spot> places = new LinkedHashMap<>();
    /** Where animals drowned. Not saved, so a place gets another chance after a restart. */
    private final List<Spot> deaths = new ArrayList<>();
    private final List<Spot> dangerous = new ArrayList<>();

    public KnownWaters(Collection<Spot> saved) {
        saved.forEach(this::remember);
    }

    public List<Spot> all() {
        return List.copyOf(places.values());
    }

    /** One animal can have bad luck, but after a second one no herd goes there any more. */
    void drowned(Spot place) {
        if (deaths.stream().anyMatch(other -> other.distanceTo(place.x(), place.z()) < NEAR)) {
            dangerous.add(place);
            places.values().removeIf(water -> water.distanceTo(place.x(), place.z()) < NEAR);
        }
        deaths.add(place);
        if (deaths.size() > MOST_DEATHS) {
            deaths.removeFirst();
        }
        if (dangerous.size() > MOST_DEATHS) {
            dangerous.removeFirst();
        }
    }

    /** The given places and the dangerous ones. */
    List<Spot> withDangerous(List<Spot> avoid) {
        if (dangerous.isEmpty()) {
            return avoid;
        }
        List<Spot> all = new ArrayList<>(avoid);
        all.addAll(dangerous);
        return all;
    }

    void remember(Spot water) {
        if (dangerous.stream().anyMatch(place -> place.distanceTo(water.x(), water.z()) < NEAR)) {
            return;
        }
        if (places.putIfAbsent(Square.of(water), water) == null && places.size() > MOST) {
            places.remove(places.keySet().iterator().next());
        }
    }

    /** A herd could not drink there. When another one can, it will be remembered again. */
    void forget(Spot water) {
        places.values().removeIf(place -> place.distanceTo(water.x(), water.z()) < 8);
    }

    /** The closest place, or null when there is none within {@code reach} that is not in {@code avoid}. */
    Spot closest(double x, double z, double reach, List<Spot> avoid) {
        Spot closest = null;
        double closestDistance = reach;
        for (Spot place : places.values()) {
            double distance = place.distanceTo(x, z);
            if (distance < closestDistance && avoid.stream().noneMatch(poor -> poor.distanceTo(place.x(), place.z()) < NEAR)) {
                closest = place;
                closestDistance = distance;
            }
        }
        return closest;
    }
}
