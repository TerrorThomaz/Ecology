package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/** The core's view of one animal. The adapter reports where it is and carries out its orders. */
public final class HerdAnimal {
    /** In steps of its route. */
    private static final int LONG_TRIP = 16;

    final int id;
    final Species species;

    double x;
    double y;
    double z;
    /** Direction of travel, or zero when standing still. */
    double headingX;
    double headingZ;
    double playerDistance;
    boolean swimming;

    Needs needs;
    Herd herd;
    /** Set while the animal goes its own way. */
    OwnTrip ownTrip;
    long noOwnTripsUntil;
    /** What is left to try for a trip of its own. */
    final Choices choices = new Choices();
    boolean young;
    /** Badly hurt, so it stays out of a fight. */
    boolean weak;
    /** The turns of the area this animal waits in. */
    PriorityQueue<HerdAnimal> queue;

    /** What frightened it, or null when that was not an animal the ecology knows. */
    HerdAnimal threat;
    double threatX;
    double threatZ;
    long afraidUntil;
    /** How strong the alarm still is. It fades with every animal that passes it on. */
    float alarm;

    /** The last result of the search for a fence, see {@link HerdPlanner}. */
    boolean enclosed;
    long enclosedCheckedAt = Long.MIN_VALUE;
    boolean mayBeHunted = true;
    /** The last result of a predator's search for a way in. */
    boolean outOfReach;
    long reachCheckedAt = Long.MIN_VALUE;
    /** Whether a player has named, leashed or saddled it. */
    boolean marked;
    /** Where it is counted, or null when it is not counted as a wild animal. */
    Populations.RegionKey region;
    /** In world time, see {@link Populations#setTime}. 0 means not decided yet. */
    long noYoungUntil;
    final PainClock clock = new PainClock();
    /** Water that this animal could not reach lately. */
    final List<Spot> poorWater = new ArrayList<>();
    long decidedAt;
    long dueAt;
    boolean removed;

    private Order order = Order.STAY;
    private int orderNumber;

    public HerdAnimal(int id, Species species, Needs needs, double x, double y, double z) {
        this.id = id;
        this.species = species;
        this.needs = needs;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** Reports the current position and the distance to the closest player. */
    public void moveTo(double newX, double newY, double newZ, double newPlayerDistance) {
        double dx = newX - x;
        double dz = newZ - z;
        double moved = Math.hypot(dx, dz);
        headingX = moved > 0.05 ? dx / moved : 0;
        headingZ = moved > 0.05 ? dz / moved : 0;
        x = newX;
        y = newY;
        z = newZ;
        playerDistance = newPlayerDistance;
    }

    /** Reports whether the animal is in the water instead of on land. */
    public void setSwimming(boolean swimming) {
        this.swimming = swimming;
    }

    public void setYoung(boolean young) {
        this.young = young;
    }

    public void setWeak(boolean weak) {
        this.weak = weak;
    }

    /** Reports whether predators may choose this animal. */
    public void setMayBeHunted(boolean mayBeHunted) {
        this.mayBeHunted = mayBeHunted;
    }

    /** Reports whether the animal carries a sign of an owner. */
    public void setMarked(boolean marked) {
        this.marked = marked;
    }

    /** Restores what was saved, so that an animal is not counted twice. */
    public void restore(Populations.RegionKey savedRegion, long savedNoYoungUntil) {
        region = savedRegion;
        noYoungUntil = savedNoYoungUntil;
    }

    public Populations.RegionKey region() {
        return region;
    }

    public long noYoungUntil() {
        return noYoungUntil;
    }

    public int id() {
        return id;
    }

    /** What this animal is hunting with its pack, or null. A badly hurt one leaves it to the others. */
    public HerdAnimal prey() {
        return !weak && herd != null && herd.activity == Herd.Activity.HUNT ? herd.prey : null;
    }

    /** The animal it is afraid of, or null. */
    public HerdAnimal threat() {
        return threat;
    }

    public boolean isAfraid(long now) {
        return now < afraidUntil;
    }

    public Species species() {
        return species;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public Needs needs() {
        return needs;
    }

    public void setNeeds(Needs needs) {
        this.needs = needs;
    }

    public void finishedMeal() {
        needs = needs.afterMeal();
    }

    public Order order() {
        return order;
    }

    /** Changes with every new order, so the adapter can tell a repeated order from an old one. */
    public int orderNumber() {
        return orderNumber;
    }

    /** The herd this animal belongs to, or null until the first grouping. */
    public Herd herd() {
        return herd;
    }

    /** Whether the animal has left the herd's plan because it is too hungry or thirsty to wait. */
    public boolean leadsTheWay() {
        return ownTrip != null;
    }

    /** Whether it follows a planned route, which may lead through a river. */
    public boolean isUnderway() {
        boolean hasRoute = ownTrip != null || herd != null && herd.route != null;
        return hasRoute && order.kind() == Order.Kind.WALK && order.isExact();
    }

    /** Whether its steps count towards a trail. Animals that shuffle about in a field do not make one. */
    public boolean wearsTrail() {
        List<Spot> route = ownTrip != null ? ownTrip.route() : herd == null ? null : herd.route;
        return isUnderway() && !swimming && !enclosed && !marked && route.size() >= LONG_TRIP;
    }

    /** Whether it is on its way to a drink or having one, with its herd or alone. */
    public boolean isDrinking() {
        boolean onTrip = ownTrip != null ? ownTrip.reason() == OwnTrip.Reason.WATER
                : herd != null && herd.activity == Herd.Activity.DRINK;
        return onTrip && needs.thirst() > 0.1F;
    }

    void give(Order newOrder) {
        order = newOrder;
        orderNumber++;
    }
}
