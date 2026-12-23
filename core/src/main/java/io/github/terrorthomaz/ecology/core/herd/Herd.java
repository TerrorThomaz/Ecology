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
    Spot knownWater;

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

    public Activity activity() {
        return activity;
    }

    /** How far members spread out before they walk back. Grows with the area the herd needs. */
    double comfortRadius() {
        return 3 + 1.2 * Math.sqrt(size);
    }
}
