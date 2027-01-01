package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;

/** A group of animals that share one activity and one destination. */
public final class Herd {
    public enum Activity {
        GRAZE,
        REST,
        TRAVEL,
        DRINK,
        /** Only for predators. */
        HUNT
    }

    final int id;
    final Species species;

    int size;
    double x;
    double y;
    double z;
    float hunger;
    float thirst;
    float tiredness;

    /** The young ones, and where they are. */
    int young;
    double youngX;
    double youngZ;

    /** Whether predators may go after any of its members. */
    boolean huntable;
    /** Until then predators ignore it, because they found no way in. */
    long outOfReachUntil;

    /** The animal a pack is after. */
    HerdAnimal prey;
    long huntEndsAt;
    /** Where the pack last noticed prey. */
    Spot huntingGround;
    long noHuntUntil;
    /** How often prey hit back during this hunt. */
    int wounds;

    Activity activity = Activity.GRAZE;
    Spot destination;
    /** The way to the destination that all members share, or null when they just walk in its direction. */
    List<Spot> route;
    long planAgainAt;
    /** What is left to try of a plan that is not finished yet. */
    final Choices choices = new Choices();
    long travelEndsAt;
    /** How near the herd was to its destination when the trip was last extended. */
    double closestSoFar;
    long grazingSince;
    /** The fields it left last, so that it does not walk straight back to them. */
    final List<Spot> visited = new ArrayList<>();
    /** After a long walk that turned out to be impossible, such as in a fenced field, it looks nearby for a while. */
    long noFarPastureUntil;
    /** After a trip that failed, such as in a fenced field, the herd stays put for a while. */
    long noTripsUntil;
    /** The same for water, kept apart so that a dry place does not stop a herd from finding grass. */
    long noWaterTripsUntil;
    Spot knownWater;
    /** The water of the current or last trip to drink. The known water can be forgotten on the way, when an animal drowns. */
    Spot tripWater;
    /** Where a thirsty herd is heading in several legs, because the water is far away. */
    Spot farWater;
    /** When a thirsty member last reached the water on this trip, or 0. */
    long drankAt;
    /** Whether the destination is a place where a member drank, instead of just some water. */
    boolean shoreFound;
    /** Water that the herd could not reach lately, so the next search looks elsewhere. */
    final List<Spot> poorWater = new ArrayList<>();
    /** Members on a trip of their own. The others feel a soft pull to go with them. */
    final List<HerdAnimal> leaders = new ArrayList<>();
    /** Planning a trip is slow, so members set out one after the other. */
    long noOwnTripsUntil;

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

    /** Forgets the known water and remembers that it is no good. */
    void avoid(Spot water, int remember) {
        poorWater.add(water);
        if (poorWater.size() > remember) {
            poorWater.removeFirst();
        }
        knownWater = null;
    }

    /** Remembers a field that it has just left. */
    void leaveField(Spot field, int remember) {
        visited.add(field);
        if (visited.size() > remember) {
            visited.removeFirst();
        }
    }

    /** How far members spread out before they walk back. Grows with the area the herd needs. */
    double comfortRadius() {
        return 3 + Habits.of(species).spread() * Math.sqrt(size);
    }
}
