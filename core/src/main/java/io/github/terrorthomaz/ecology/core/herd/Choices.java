package io.github.terrorthomaz.ecology.core.herd;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What a herd or an animal can still try, best first. Looking for a way is slow, so it does not try everything
 * in one turn, but goes on with the rest in the next one.
 */
final class Choices {
    interface Choice {
        /** Returns true when this is what it does. Otherwise it may have added other choices. */
        boolean isTaken(long now);
    }

    private final Deque<Choice> left = new ArrayDeque<>();

    /** Adds a choice that comes before all the others. */
    void first(Choice choice) {
        left.addFirst(choice);
    }

    Choice next() {
        return left.poll();
    }

    boolean isEmpty() {
        return left.isEmpty();
    }

    void clear() {
        left.clear();
    }
}
