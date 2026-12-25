package io.github.terrorthomaz.ecology.core.land;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * What animals did to the ground of one chunk, and since when. Times are world times, so the land also
 * recovers while nobody is there: the next visit finds out how long ago it was.
 */
public final class GroundMemory {
    public static final int DAY = 24_000;
    /** Without new steps, half of the wear is gone after this time. */
    private static final double HALF_LIFE = 3 * DAY;
    /** From here on plants on the route are trodden down. */
    static final float FLATTENS = 3;
    /** From here on nothing grows on the route any more. */
    static final float BARE = 8;
    /** A trail stays until its wear is far below what made it, or it would come and go all the time. */
    private static final float OVERGROWN = 2;
    private static final float FORGOTTEN = 0.5F;
    private static final int GRAZED_GROUND_RESTS = 2 * DAY;
    private static final int DUNG_WORKS = DAY / 2;

    private enum Kind {
        WORN, TRAIL, GRAZED, DUNG, SEEDLING
    }

    /** What a step does to the ground. */
    public enum Step {
        NOTHING, FLATTEN, BARE
    }

    /** What the land does by itself. */
    public enum Change {
        /** An unused trail grows over. */
        TRAIL_REGROWS,
        /** Bare, grazed ground has had its rest. */
        GRASS_REGROWS,
        /** Dung has made the ground fertile. */
        PLANT_SPROUTS,
        /** The young tree is still remembered. The adapter forgets it when it is gone. */
        SEEDLING_STANDS
    }

    /** One change to make. The height is that of the ground, or of the plant for a seedling. */
    public record Due(Change change, int x, int y, int z) {
    }

    /** One column of the chunk as it is written to disk. */
    public record Saved(int column, int y, String kind, float wear, long at) {
    }

    private static final class Patch {
        private int y;
        private Kind kind = Kind.WORN;
        private float wear;
        private long at;

        private float wearAt(long now) {
            return (float) (wear * Math.pow(0.5, Math.max(0, now - at) / HALF_LIFE));
        }
    }

    private final Map<Integer, Patch> patches = new HashMap<>();

    public GroundMemory(List<Saved> saved) {
        for (Saved column : saved) {
            Patch patch = new Patch();
            patch.y = column.y;
            patch.kind = Kind.valueOf(column.kind);
            patch.wear = column.wear;
            patch.at = column.at;
            patches.put(column.column, patch);
        }
    }

    public List<Saved> save() {
        return patches.entrySet().stream().map(entry -> new Saved(entry.getKey(), entry.getValue().y,
                entry.getValue().kind.name(), entry.getValue().wear, entry.getValue().at)).toList();
    }

    public int trails() {
        return count(Kind.TRAIL);
    }

    public int seedlings() {
        return count(Kind.SEEDLING);
    }

    private int count(Kind kind) {
        return (int) patches.values().stream().filter(patch -> patch.kind == kind).count();
    }

    public boolean isEmpty() {
        return patches.isEmpty();
    }

    /** An animal on its way somewhere stepped on this ground. */
    public Step step(int x, int y, int z, long now) {
        Patch patch = at(x, y, z);
        if (patch.kind == Kind.SEEDLING) {
            return Step.NOTHING;
        }
        // A cap, or a busy trail would take weeks to disappear.
        patch.wear = Math.min(2 * BARE, patch.wearAt(now) + 1);
        patch.at = now;
        if (patch.kind == Kind.DUNG) {
            patch.kind = Kind.WORN;
        }
        if (patch.kind != Kind.TRAIL && patch.wear >= BARE) {
            return Step.BARE;
        }
        return patch.wear >= FLATTENS ? Step.FLATTEN : Step.NOTHING;
    }

    /** The ground here has become a trail. */
    public void becameTrail(int x, int z) {
        patches.get(column(x, z)).kind = Kind.TRAIL;
    }

    /** An animal ate the grass down to the soil. */
    public void grazed(int x, int y, int z, long now) {
        Patch patch = at(x, y, z);
        if (patch.kind == Kind.TRAIL || patch.kind == Kind.SEEDLING) {
            return;
        }
        patch.wear = patch.wearAt(now);
        patch.kind = Kind.GRAZED;
        patch.at = now;
    }

    /** An animal left its dung. Ground that has something else going on stays as it is. */
    public void fertilised(int x, int y, int z, long now) {
        if (!patches.containsKey(column(x, z))) {
            Patch patch = at(x, y, z);
            patch.kind = Kind.DUNG;
            patch.at = now;
        }
    }

    /** A young tree took root. */
    public void planted(int x, int y, int z, long now) {
        patches.remove(column(x, z));
        Patch patch = at(x, y, z);
        patch.kind = Kind.SEEDLING;
        patch.at = now;
    }

    /** Whether a tree that the land itself planted stands here. */
    public boolean isSeedling(int x, int y, int z) {
        Patch patch = patches.get(column(x, z));
        return patch != null && patch.kind == Kind.SEEDLING && patch.y == y;
    }

    public void forget(int x, int z) {
        patches.remove(column(x, z));
    }

    /** What is due by now. Everything but seedlings is forgotten at the same time. */
    public List<Due> recover(int chunkX, int chunkZ, long now) {
        List<Due> due = new ArrayList<>();
        for (Iterator<Map.Entry<Integer, Patch>> all = patches.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Integer, Patch> entry = all.next();
            Patch patch = entry.getValue();
            Change change = switch (patch.kind) {
                case TRAIL -> patch.wearAt(now) < OVERGROWN ? Change.TRAIL_REGROWS : null;
                case GRAZED -> now - patch.at >= GRAZED_GROUND_RESTS ? Change.GRASS_REGROWS : null;
                case DUNG -> now - patch.at >= DUNG_WORKS ? Change.PLANT_SPROUTS : null;
                case SEEDLING -> Change.SEEDLING_STANDS;
                case WORN -> null;
            };
            if (change != null) {
                due.add(new Due(change, 16 * chunkX + entry.getKey() % 16, patch.y, 16 * chunkZ + entry.getKey() / 16));
            }
            boolean faded = patch.kind == Kind.WORN && patch.wearAt(now) < FORGOTTEN;
            if (faded || change != null && change != Change.SEEDLING_STANDS) {
                all.remove();
            }
        }
        return due;
    }

    /** What is known about a column. Memories of ground at another height are out of date. */
    private Patch at(int x, int y, int z) {
        Patch patch = patches.computeIfAbsent(column(x, z), key -> new Patch());
        if (patch.y != y) {
            patch = new Patch();
            patch.y = y;
            patches.put(column(x, z), patch);
        }
        return patch;
    }

    private static int column(int x, int z) {
        return Math.floorMod(z, 16) * 16 + Math.floorMod(x, 16);
    }
}
