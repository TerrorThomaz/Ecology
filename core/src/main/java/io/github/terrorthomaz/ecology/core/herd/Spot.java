package io.github.terrorthomaz.ecology.core.herd;

/** A place on the map. Herding ignores height; the game finds the ground. */
public record Spot(double x, double z) {
    public double distanceTo(double otherX, double otherZ) {
        return Math.hypot(x - otherX, z - otherZ);
    }
}
