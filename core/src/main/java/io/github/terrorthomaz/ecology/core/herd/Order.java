package io.github.terrorthomaz.ecology.core.herd;

/** What one animal should do next. The game carries it out. A walk without a known height has NaN as its y. */
public record Order(Kind kind, double x, double y, double z, double speed) {
    public enum Kind {
        STAY,
        /** Walk towards x, z. */
        WALK,
        /** Eat the food underfoot. */
        EAT,
        /** Attack the animal that is a threat. */
        FIGHT
    }

    public static final Order STAY = new Order(Kind.STAY, 0, 0, 0, 0);
    public static final Order EAT = new Order(Kind.EAT, 0, 0, 0, 0);

    public static final Order FIGHT = new Order(Kind.FIGHT, 0, 0, 0, 0);

    /** Go roughly this way. */
    public static Order walk(double x, double z, double speed) {
        return new Order(Kind.WALK, x, Double.NaN, z, speed);
    }

    /** Go to this very place. The game looks for a route, which costs more but finds the way around obstacles. */
    public static Order walkExactly(double x, double y, double z, double speed) {
        return new Order(Kind.WALK, x, y, z, speed);
    }

    public boolean isExact() {
        return !Double.isNaN(y);
    }
}
