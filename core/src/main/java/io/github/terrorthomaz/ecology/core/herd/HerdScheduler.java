package io.github.terrorthomaz.ecology.core.herd;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.LongSupplier;

/**
 * Shares one time budget over every area in every dimension.
 *
 * <p>Areas take turns, one animal at a time. When time runs out, the animals that are still
 * waiting go first in their area next tick. A crowded area therefore thinks less often,
 * while a quiet area elsewhere does not notice.
 */
public final class HerdScheduler {
    private final long budgetNanos;
    private final LongSupplier clock;
    private long owedNanos;
    private int firstArea;

    /** What happened in the last tick. */
    public record Report(long nanos, int decisions, int waiting) {
    }

    public HerdScheduler(long budgetNanos, LongSupplier clock) {
        this.budgetNanos = budgetNanos;
        this.clock = clock;
    }

    /** Counts work the game did for our orders, such as finding a path, against the next budget. */
    public void charge(long nanos) {
        owedNanos += nanos;
    }

    /** Runs one tick. {@code startedAt} is when the adapter began, so reading positions counts too. */
    public Report tick(Collection<HerdWorld> worlds, long now, long startedAt) {
        // At least one animal per tick always gets a turn, so a slow computer never freezes the herds.
        long stopAt = startedAt + Math.max(0, budgetNanos - owedNanos);
        long charged = owedNanos;
        owedNanos = 0;

        record Turn(HerdWorld world, PriorityQueue<HerdAnimal> area) {
        }

        List<Turn> turns = new ArrayList<>();
        for (HerdWorld world : worlds) {
            world.forgetEmptyAreas();
            world.areas().forEach(area -> turns.add(new Turn(world, area)));
        }
        if (turns.isEmpty()) {
            return new Report(charged + clock.getAsLong() - startedAt, 0, 0);
        }

        int decisions = 0;
        int idleAreas = 0;
        int next = Math.floorMod(firstArea, turns.size());
        while (idleAreas < turns.size() && (decisions == 0 || clock.getAsLong() < stopAt)) {
            Turn turn = turns.get(next);
            next = (next + 1) % turns.size();
            HerdAnimal animal = nextDue(turn.area, now);
            if (animal == null) {
                idleAreas++;
                continue;
            }
            idleAreas = 0;
            turn.world.decide(animal, now);
            decisions++;
        }
        firstArea = next;

        int waiting = 0;
        if (idleAreas < turns.size()) {
            for (Turn turn : turns) {
                for (HerdAnimal animal : turn.area) {
                    if (!animal.removed && animal.dueAt <= now) {
                        waiting++;
                    }
                }
            }
        }
        return new Report(charged + clock.getAsLong() - startedAt, decisions, waiting);
    }

    private static HerdAnimal nextDue(PriorityQueue<HerdAnimal> area, long now) {
        while (!area.isEmpty()) {
            HerdAnimal animal = area.peek();
            if (animal.removed) {
                area.poll();
            } else if (animal.dueAt <= now) {
                return area.poll();
            } else {
                return null;
            }
        }
        return null;
    }
}
