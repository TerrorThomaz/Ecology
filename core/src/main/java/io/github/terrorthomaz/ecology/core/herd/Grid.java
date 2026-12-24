package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Sorts animals into 8 by 8 block cells, so looking around never means looking at everyone. */
final class Grid {
    static final int CELL = 8;
    /** Following the nearest few is enough, and keeps a packed field from costing more per animal. */
    private static final int NEIGHBOURS = 6;
    private static final int LOOK_AT = 32;

    record Cell(Species species, int x, int z) {
        static Cell of(HerdAnimal animal) {
            return new Cell(animal.species, Math.floorDiv((int) Math.floor(animal.x), CELL),
                    Math.floorDiv((int) Math.floor(animal.z), CELL));
        }
    }

    private final Map<Cell, List<HerdAnimal>> cells = new HashMap<>();

    void rebuild(Collection<HerdAnimal> animals) {
        cells.clear();
        for (HerdAnimal animal : animals) {
            cells.computeIfAbsent(Cell.of(animal), cell -> new ArrayList<>()).add(animal);
        }
    }

    Map<Cell, List<HerdAnimal>> cells() {
        return cells;
    }

    void forEachPreyNear(HerdAnimal hunter, double distance, Consumer<HerdAnimal> action) {
        int reach = (int) Math.ceil(distance / CELL);
        Cell centre = Cell.of(hunter);
        for (Species species : Species.values()) {
            for (int dx = -reach; dx <= reach && !species.isPredator(); dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    for (HerdAnimal animal : cells.getOrDefault(new Cell(species, centre.x + dx, centre.z + dz), List.of())) {
                        if (!animal.removed && Math.hypot(animal.x - hunter.x, animal.z - hunter.z) < distance) {
                            action.accept(animal);
                        }
                    }
                }
            }
        }
    }

    /** The nearest few animals of the same species, from a bounded number of candidates. */
    List<HerdAnimal> neighbours(HerdAnimal animal) {
        HerdAnimal[] nearest = new HerdAnimal[NEIGHBOURS];
        double[] distances = new double[NEIGHBOURS];
        Arrays.fill(distances, CELL * CELL);
        int found = 0;
        int budget = LOOK_AT;
        Cell centre = Cell.of(animal);
        for (int ring = 0; ring < 9 && budget > 0; ring++) {
            // Own cell first, then the eight around it.
            int dx = ring == 0 ? 0 : (ring - 1 < 4 ? ring - 1 : ring) % 3 - 1;
            int dz = ring == 0 ? 0 : (ring - 1 < 4 ? ring - 1 : ring) / 3 - 1;
            List<HerdAnimal> cell = cells.get(new Cell(animal.species, centre.x + dx, centre.z + dz));
            if (cell == null) {
                continue;
            }
            // Start at a different place for each animal, so a crowd does not all watch the same few.
            int start = Math.floorMod(animal.id, cell.size());
            for (int i = 0; i < cell.size() && budget > 0; i++) {
                HerdAnimal other = cell.get((start + i) % cell.size());
                if (other == animal || other.removed) {
                    continue;
                }
                budget--;
                double ox = other.x - animal.x;
                double oz = other.z - animal.z;
                double distance = ox * ox + oz * oz;
                if (distance >= distances[NEIGHBOURS - 1]) {
                    continue;
                }
                int slot = Math.min(found, NEIGHBOURS - 1);
                while (slot > 0 && distances[slot - 1] > distance) {
                    distances[slot] = distances[slot - 1];
                    nearest[slot] = nearest[slot - 1];
                    slot--;
                }
                distances[slot] = distance;
                nearest[slot] = other;
                found = Math.min(found + 1, NEIGHBOURS);
            }
        }
        return Arrays.asList(nearest).subList(0, found);
    }
}
