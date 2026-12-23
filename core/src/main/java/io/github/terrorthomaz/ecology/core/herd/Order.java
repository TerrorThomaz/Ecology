package io.github.terrorthomaz.ecology.core.herd;

/** What one animal should do next. The game carries it out. */
public record Order(Kind kind, double x, double z, double speed) {
    public enum Kind {
        STAY,
        /** Walk towards x, z. */
        WALK,
        /** Eat the grass underfoot. */
        EAT
    }

    public static final Order STAY = new Order(Kind.STAY, 0, 0, 0);
    public static final Order EAT = new Order(Kind.EAT, 0, 0, 0);

    public static Order walk(double x, double z, double speed) {
        return new Order(Kind.WALK, x, z, speed);
    }
}
