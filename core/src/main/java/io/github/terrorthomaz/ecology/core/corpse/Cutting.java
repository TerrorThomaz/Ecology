package io.github.terrorthomaz.ecology.core.corpse;

/** How far players are with cutting the next piece off a corpse with one kind of tool. Times are in ticks. */
public final class Cutting {
    static final int TICKS_PER_PIECE = 12;
    /** Holding the use button gives a stroke every four ticks. A longer pause than this means starting the piece again. */
    static final int LONGEST_PAUSE = 8;

    private boolean started;
    private long startedAt;
    private long lastStroke;

    /** One stroke with a tool. Returns whether it cuts a piece loose. */
    public boolean stroke(long now) {
        if (!started || now - lastStroke > LONGEST_PAUSE) {
            started = true;
            startedAt = now;
        }
        lastStroke = now;
        if (now - startedAt < TICKS_PER_PIECE) {
            return false;
        }
        startedAt = now;
        return true;
    }
}
