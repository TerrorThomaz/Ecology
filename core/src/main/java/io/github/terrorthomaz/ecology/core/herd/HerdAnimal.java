package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;

/** The core's view of one animal. The adapter reports where it is and carries out its orders. */
public final class HerdAnimal {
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
