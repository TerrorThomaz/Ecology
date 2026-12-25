package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;

/** A tamed animal. It lives with a player instead of in a herd, but it still needs food and water. */
public final class Pet {
    private final Species species;
    private final PainClock clock = new PainClock();
    private Needs needs;

    public Pet(Species species, Needs needs) {
        this.species = species;
        this.needs = needs;
    }

    public Needs needs() {
        return needs;
    }

    public void setNeeds(Needs needs) {
        this.needs = needs;
    }

    /** What it caught fills it as it would fill a wild pack of one. */
    public void ate(float meat) {
        needs = needs.afterMeat(meat);
    }

    /** Lets time pass, and returns what that does to its health, or null. */
    public LifeEvent.Kind live(long ticks, boolean resting) {
        needs = needs.after(ticks, resting, Habits.of(species).hungryAfter());
        return clock.pass(needs, ticks);
    }
}
