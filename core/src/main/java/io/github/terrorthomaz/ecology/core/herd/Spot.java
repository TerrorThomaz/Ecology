package io.github.terrorthomaz.ecology.core.herd;

/** A place in the world. The height is NaN when it is not known, and distances ignore it. */
public record Spot(double x, double y, double z) {
    public Spot(double x, double z) {
        this(x, Double.NaN, z);
    }

    public double distanceTo(double otherX, double otherZ) {
        return Math.hypot(x - otherX, z - otherZ);
    }
}
