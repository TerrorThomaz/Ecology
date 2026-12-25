package io.github.terrorthomaz.ecology.core.herd;

/** Counts how long an animal has been without food or water, or has been well. */
final class PainClock {
    /** An animal at its limit loses one health point per this many ticks, so a sheep lasts a day. */
    static final int HURTS_EVERY = 3_000;
    private static final int RECOVERS_EVERY = 3_000;
    private static final float WELL_FED = 0.5F;

    private long suffering;
    private long recovering;

    /** Lets time pass, and returns what that does to the animal's health, or null. */
    LifeEvent.Kind pass(Needs needs, long ticks) {
        if (needs.hunger() >= 1 || needs.thirst() >= 1) {
            recovering = 0;
            suffering += ticks;
            if (suffering >= HURTS_EVERY) {
                suffering = 0;
                return needs.thirst() >= 1 ? LifeEvent.Kind.THIRST : LifeEvent.Kind.HUNGER;
            }
            return null;
        }
        suffering = 0;
        if (needs.hunger() < WELL_FED && needs.thirst() < WELL_FED) {
            recovering += ticks;
            if (recovering >= RECOVERS_EVERY) {
                recovering = 0;
                return LifeEvent.Kind.RECOVERY;
            }
        }
        return null;
    }
}
