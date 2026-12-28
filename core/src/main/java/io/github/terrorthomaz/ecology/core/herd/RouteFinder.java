package io.github.terrorthomaz.ecology.core.herd;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds a way over the surface for a whole herd, one step per column of blocks.
 *
 * <p>A herd plans once per trip and all members share the result, so this may look much farther
 * than an animal could for itself. It only takes steps that can also be walked back.
 */
final class RouteFinder {
    /** How far a route may lead away from its start, in blocks. */
    private static final int REACH = 140;
    private static final int SIZE = 2 * REACH + 1;
    private static final int MOST_STEPS = 6_000;
    private static final double STEP_HEIGHT = 1.01;
    /** Swimming is possible, but walking around is better. */
    private static final float SWIMMING_COST = 4;
    /** A route that meets trodden ground stays on it, so routes come together and become trails. */
    private static final float TRAIL_COST = 0.6F;
    /** A crowd pushes its members over the edge, so a cliff or lava is worth a long way around. */
    private static final float DANGER_COST = 8;
    private static final double DEADLY_DROP = 3.5;
    /** Drinking animals wander and swim about, so a cliff or stream this close to the shore will cost lives. */
    private static final int CALM_SHORE = 8;
    /** From a higher bank an animal can drink, but it cannot climb back when it falls in. */
    private static final double HIGHEST_BANK = 1.01;
    /** An animal that can get to this many columns is not trapped. */
    private static final int OPEN_LAND = 400;
    /** Land of this many columns is more than a ledge. */
    private static final int ROOMY = 60;
    /** How much longer to look for a calm shore once there is a poor one. */
    private static final int STEPS_FOR_CALM_SHORE = 1_500;
    /** Slightly too eager on purpose: a route that is a little longer is found much sooner. */
    private static final float EAGERNESS = 1.3F;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    private static final byte UNKNOWN = 0;
    private static final byte LAND = 1;
    private static final byte WATER = 2;
    private static final byte BLOCKED = 3;

    private final Land land;
    private final byte[] kinds = new byte[SIZE * SIZE];
    private final boolean[] trails = new boolean[SIZE * SIZE];
    private final float[] heights = new float[SIZE * SIZE];
    private final float[] costs = new float[SIZE * SIZE];
    private final int[] cameFrom = new int[SIZE * SIZE];
    private final boolean[] done = new boolean[SIZE * SIZE];
    private int[] heap = new int[1024];
    private float[] heapKeys = new float[1024];
    private int heapSize;
    private int originX;
    private int originZ;

    RouteFinder(Land land) {
        this.land = land;
    }

    /**
     * Returns the way to {@code goal}, or null when there is none.
     *
     * @param toWater stop at the first good shore along the way, wherever it is
     * @param deepestDrop how far an animal may jump down; more than one block is a way without return
     */
    List<Spot> find(double fromX, double fromZ, Spot goal, boolean toWater, double deepestDrop) {
        return find(fromX, fromZ, goal, toWater, deepestDrop, 3);
    }

    /** Whether there is a way between two animals, right up to the second one. */
    boolean isConnected(double fromX, double fromZ, double toX, double toZ) {
        return find(fromX, fromZ, new Spot(toX, toZ), false, 0, 1) != null;
    }

    private List<Spot> find(double fromX, double fromZ, Spot goal, boolean toWater, double deepestDrop, double closeEnough) {
        int startX = (int) Math.floor(fromX);
        int startZ = (int) Math.floor(fromZ);
        prepare(startX, startZ);

        int goalX = (int) Math.floor(goal.x());
        int goalZ = (int) Math.floor(goal.z());
        int start = index(startX, startZ);
        if (look(start) == BLOCKED) {
            return null;
        }
        costs[start] = 0;
        cameFrom[start] = -1;
        push(start, 0);
        int poorShore = -1;
        int mostSteps = MOST_STEPS;
        for (int steps = 0; steps < mostSteps && heapSize > 0; steps++) {
            int here = pop();
            if (done[here]) {
                steps--;
                continue;
            }
            done[here] = true;
            int column = here % SIZE;
            int row = here / SIZE;
            boolean arrived = toWater ? isShore(here, column, row)
                    : kinds[here] == LAND && Math.hypot(originX + column - goalX, originZ + row - goalZ) < closeEnough;
            if (arrived && toWater && !(hasLowBank(here, column, row) && isCalm(column, row))) {
                if (poorShore < 0) {
                    poorShore = here;
                    mostSteps = Math.min(MOST_STEPS, steps + STEPS_FOR_CALM_SHORE);
                }
            } else if (arrived) {
                return trace(here);
            }
            if (column == 0 || row == 0 || column == SIZE - 1 || row == SIZE - 1) {
                continue;
            }
            for (int i = 0; i < DX.length; i++) {
                int next = here + DX[i] + DZ[i] * SIZE;
                if (done[next] || !canStep(here, next, deepestDrop)) {
                    continue;
                }
                boolean diagonal = i >= 4;
                // Do not cut corners along a cliff or a wall.
                if (diagonal && !(canStep(here, here + DX[i], 1) && canStep(here, here + DZ[i] * SIZE, 1))) {
                    continue;
                }
                float cost = costs[here] + (diagonal ? 1.414F : 1) * stepCost(next);
                if (cost < costs[next]) {
                    costs[next] = cost;
                    cameFrom[next] = here;
                    double left = Math.hypot(originX + next % SIZE - goalX, originZ + next / SIZE - goalZ);
                    push(next, cost + EAGERNESS * (float) left);
                }
            }
        }
        return poorShore < 0 ? null : trace(poorShore);
    }

    /**
     * The way from the water to the closest land with room to live on, or null when there is none. A ledge
     * under a steep bank is no use, because an animal can only go back into the water from there.
     */
    List<Spot> wayOut(double fromX, double fromZ) {
        int startX = (int) Math.floor(fromX);
        int startZ = (int) Math.floor(fromZ);
        prepare(startX, startZ);
        int start = index(startX, startZ);
        if (look(start) == BLOCKED) {
            return null;
        }
        Set<Integer> tooSmall = new HashSet<>();
        costs[start] = 0;
        cameFrom[start] = -1;
        push(start, 0);
        for (int steps = 0; steps < MOST_STEPS && heapSize > 0; steps++) {
            int here = pop();
            if (done[here]) {
                steps--;
                continue;
            }
            done[here] = true;
            if (kinds[here] == LAND && !tooSmall.contains(here) && isRoomy(here, tooSmall)) {
                return trace(here);
            }
            int column = here % SIZE;
            int row = here / SIZE;
            if (column == 0 || row == 0 || column == SIZE - 1 || row == SIZE - 1) {
                continue;
            }
            for (int i = 0; i < 4; i++) {
                int next = here + DX[i] + DZ[i] * SIZE;
                if (done[next] || !canStep(here, next, 1)) {
                    continue;
                }
                float cost = costs[here] + stepCost(next);
                if (cost < costs[next]) {
                    costs[next] = cost;
                    cameFrom[next] = here;
                    push(next, cost);
                }
            }
        }
        return null;
    }

    /** Whether there is enough land around this column to live on, without swimming. */
    boolean isRoomy(double x, double z) {
        int column = (int) Math.floor(x);
        int row = (int) Math.floor(z);
        prepare(column, row);
        int here = index(column, row);
        return look(here) == LAND && isRoomy(here, new HashSet<>());
    }

    private boolean isRoomy(int start, Set<Integer> tooSmall) {
        Set<Integer> found = new HashSet<>(Set.of(start));
        Deque<Integer> open = new ArrayDeque<>(found);
        while (!open.isEmpty()) {
            int here = open.poll();
            if (found.size() >= ROOMY) {
                return true;
            }
            int column = here % SIZE;
            int row = here / SIZE;
            for (int i = 0; i < 4; i++) {
                int next = clampedIndex(column + DX[i], row + DZ[i]);
                if (look(next) == LAND && canStep(here, next, 1) && found.add(next)) {
                    open.add(next);
                }
            }
        }
        tooSmall.addAll(found);
        return false;
    }

    /** Whether a route leads from open land into something like a sinkhole, which nobody gets out of again. */
    boolean isTrap(double fromX, double fromZ, List<Spot> route) {
        Spot end = route.getLast();
        return !canLeave(end.x(), end.z(), OPEN_LAND) && canLeave(fromX, fromZ, OPEN_LAND);
    }

    /** Whether an animal can walk to at least this many columns, which it cannot inside a fence. */
    boolean canLeave(double fromX, double fromZ, int columns) {
        int startX = (int) Math.floor(fromX);
        int startZ = (int) Math.floor(fromZ);
        prepare(startX, startZ);
        int start = index(startX, startZ);
        if (look(start) == BLOCKED) {
            return false;
        }
        int found = 0;
        done[start] = true;
        push(start, 0);
        while (heapSize > 0) {
            int here = pop();
            if (++found >= columns) {
                return true;
            }
            int column = here % SIZE;
            int row = here / SIZE;
            if (column == 0 || row == 0 || column == SIZE - 1 || row == SIZE - 1) {
                continue;
            }
            for (int i = 0; i < 4; i++) {
                int next = here + DX[i] + DZ[i] * SIZE;
                if (!done[next] && canStep(here, next, 1)) {
                    done[next] = true;
                    push(next, found);
                }
            }
        }
        return false;
    }

    /** The columns that the last {@link #canLeave} found. An animal in any of them gets the same answer. */
    Area lastArea(boolean isOpen, long now) {
        BitSet columns = new BitSet();
        for (int i = 0; i < done.length; i++) {
            if (done[i]) {
                columns.set(i);
            }
        }
        return new Area(originX, originZ, columns, isOpen, now);
    }

    /** Land where an animal can walk from every column to every other one, and whether it goes on from there. */
    record Area(int originX, int originZ, BitSet columns, boolean isOpen, long foundAt) {
        boolean contains(double x, double z) {
            int column = (int) Math.floor(x) - originX;
            int row = (int) Math.floor(z) - originZ;
            return column >= 0 && row >= 0 && column < SIZE && row < SIZE && columns.get(row * SIZE + column);
        }
    }

    private void prepare(int startX, int startZ) {
        originX = startX - REACH;
        originZ = startZ - REACH;
        Arrays.fill(kinds, UNKNOWN);
        Arrays.fill(costs, Float.MAX_VALUE);
        Arrays.fill(done, false);
        heapSize = 0;
    }

    private static int clampedIndex(int column, int row) {
        return Math.clamp(row, 0, SIZE - 1) * SIZE + Math.clamp(column, 0, SIZE - 1);
    }

    private int index(int x, int z) {
        return (z - originZ) * SIZE + x - originX;
    }

    private boolean isShore(int here, int column, int row) {
        if (kinds[here] != LAND) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            int beside = clampedIndex(column + DX[i], row + DZ[i]);
            if (!isDangerous(here) && look(beside) == WATER && Math.abs(heights[here] - heights[beside]) <= 1.6) {
                return true;
            }
        }
        return false;
    }

    private boolean hasLowBank(int here, int column, int row) {
        for (int i = 0; i < 4; i++) {
            int beside = clampedIndex(column + DX[i], row + DZ[i]);
            if (look(beside) == WATER && heights[here] - heights[beside] <= HIGHEST_BANK) {
                return true;
            }
        }
        return false;
    }

    private boolean isCalm(int column, int row) {
        float height = heights[row * SIZE + column];
        for (int dz = -CALM_SHORE; dz <= CALM_SHORE; dz++) {
            for (int dx = -CALM_SHORE; dx <= CALM_SHORE; dx++) {
                int near = clampedIndex(column + dx, row + dz);
                if (look(near) == BLOCKED || height - heights[near] > 2 * DEADLY_DROP) {
                    return false;
                }
            }
        }
        return true;
    }

    private float stepCost(int to) {
        return (kinds[to] == WATER ? SWIMMING_COST : trails[to] ? TRAIL_COST : 1) + (isDangerous(to) ? DANGER_COST : 0);
    }

    /** Whether a deep drop, or something no animal may touch, is within two blocks. */
    private boolean isDangerous(int index) {
        int column = index % SIZE;
        int row = index / SIZE;
        for (int i = 0; i < 4; i++) {
            for (int far = 1; far <= 2; far++) {
                int beside = clampedIndex(column + far * DX[i], row + far * DZ[i]);
                if (look(beside) == BLOCKED || heights[index] - heights[beside] > DEADLY_DROP) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canStep(int from, int to, double deepestDrop) {
        if (look(to) == BLOCKED) {
            return false;
        }
        double rise = heights[to] - heights[from];
        return rise <= STEP_HEIGHT && -rise <= Math.max(STEP_HEIGHT, deepestDrop);
    }

    /** Asks the world about a column the first time it is needed. */
    private byte look(int index) {
        if (kinds[index] == UNKNOWN) {
            int x = originX + index % SIZE;
            int z = originZ + index / SIZE;
            double height = land.height(x, z);
            heights[index] = (float) height;
            kinds[index] = Double.isNaN(height) ? BLOCKED : land.isWater(x, z) ? WATER : LAND;
            trails[index] = kinds[index] == LAND && land.isTrail(x, z);
        }
        return kinds[index];
    }

    private List<Spot> trace(int end) {
        List<Spot> route = new ArrayList<>();
        for (int at = end; at >= 0; at = cameFrom[at]) {
            route.add(new Spot(originX + at % SIZE + 0.5, heights[at], originZ + at / SIZE + 0.5));
        }
        Collections.reverse(route);
        return route;
    }

    private void push(int value, float key) {
        if (heapSize == heap.length) {
            heap = Arrays.copyOf(heap, 2 * heapSize);
            heapKeys = Arrays.copyOf(heapKeys, 2 * heapSize);
        }
        int at = heapSize++;
        while (at > 0 && heapKeys[(at - 1) / 2] > key) {
            heap[at] = heap[(at - 1) / 2];
            heapKeys[at] = heapKeys[(at - 1) / 2];
            at = (at - 1) / 2;
        }
        heap[at] = value;
        heapKeys[at] = key;
    }

    private int pop() {
        int result = heap[0];
        heapSize--;
        int value = heap[heapSize];
        float key = heapKeys[heapSize];
        int at = 0;
        while (2 * at + 1 < heapSize) {
            int child = 2 * at + 1;
            if (child + 1 < heapSize && heapKeys[child + 1] < heapKeys[child]) {
                child++;
            }
            if (heapKeys[child] >= key) {
                break;
            }
            heap[at] = heap[child];
            heapKeys[at] = heapKeys[child];
            at = child;
        }
        heap[at] = value;
        heapKeys[at] = key;
        return result;
    }
}
