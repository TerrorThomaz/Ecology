package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;

/** A group of animals that share one activity and one destination. */
public final class Herd {
    public enum Activity {
        GRAZE,
        REST,
        TRAVEL,
        DRINK
    }

    final int id;
    final Species species;

    int size;
    double x;
    double y;
    double z;
    float hunger;
    float thirst;
    float highestThirst;
    float tiredness;

    Activity activity = Activity.GRAZE;
    Spot destination;
    long planAgainAt;
    long travelEndsAt;
    long grazingSince;
    /** After a trip that failed, such as in a fenced field, the herd stays put for a while. */
    long noTripsUntil;
    /** The same for water, kept apart so that a dry place does not stop a herd from finding grass. */
    long noWaterTripsUntil;
    Spot knownWater;
    /** When a thirsty member last reached the water on this trip, or 0. */
    long drankAt;
    /** Whether the destination is a place where a member drank, instead of just some water. */
    boolean shoreFound;
    /** Water that part of the herd could not reach, so the next search looks elsewhere. */
    Spot poorWater;
    /** Until then the herd makes no trip for a single thirsty animal. */
    long noStragglerTripsUntil;

    Herd(int id, Species species) {
        this.id = id;
        this.species = species;
    }

    public int id() {
        return id;
    }

    public int size() {
        return size;
    }

    public double x() {
        return x;
    }

    public double z() {
        return z;
    }

    public Species species() {
        return species;
    }

    public float hunger() {
        return hunger;
    }

    public float thirst() {
        return thirst;
    }

    public float tiredness() {
        return tiredness;
    }

    public Activity activity() {
        return activity;
    }

    /** How far members spread out before they walk back. Grows with the area the herd needs. */
    double comfortRadius() {
        return 3 + Habits.of(species).spread() * Math.sqrt(size);
    }
}
