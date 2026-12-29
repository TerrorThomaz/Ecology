package io.github.terrorthomaz.ecology.core.mining;

/**
 * Where one tunnel wants to go and how wide it is, step by step. Chance decides about bends, wider parts and halls, but
 * the same workstation always gets the same course, so that a miner finds its own tunnel again.
 */
final class Course {
    private static final double WOBBLE = 0.35;
    private static final double TURN_CHANCE = 1 / 12.0;
    private static final int TURN_STEPS = 5;
    private static final double SHARPEST_TURN = Math.toRadians(90);
    private static final double GENTLEST_TURN = Math.toRadians(35);
    /** Never back towards the station, or the tunnel would go round in circles. */
    private static final double FARTHEST_FROM_MAIN = Math.toRadians(120);

    private static final double WIDE_CHANCE = 1 / 16.0;
    /** One in three wider parts is a real hall. */
    private static final double HALL_SHARE = 1 / 3.0;
    private static final int WIDE_STEPS = 7;
    private static final double RADIUS = 1.7;
    /** Four blocks from floor to ceiling. */
    private static final double HALF_HEIGHT = 2;
    private static final double WIDER = 0.9;
    private static final double HALL_WIDER = 2.4;
    private static final double HALL_HIGHER = 0.9;

    private final int seedX;
    private final int seedZ;
    private final double main;
    private double angle;
    private double turnPerStep;
    private int turnLeft;
    private double wider;
    private int wideLeft;
    private int step;

    /** The main direction is an angle in radians. */
    Course(int seedX, int seedZ, double main) {
        this.seedX = seedX;
        this.seedZ = seedZ;
        this.main = main;
        angle = main;
    }

    /** Takes the next step, in a direction that may be different from what the course wanted. */
    void advance(double takenAngle) {
        angle = takenAngle;
        step++;
        if (turnLeft > 0) {
            turnLeft--;
        } else if (roll(1) < TURN_CHANCE) {
            turnLeft = TURN_STEPS;
            double turn = GENTLEST_TURN + roll(2) * (SHARPEST_TURN - GENTLEST_TURN);
            turnPerStep = (roll(3) < 0.5 ? -turn : turn) / TURN_STEPS;
        }
        if (wideLeft > 0) {
            wideLeft--;
        } else if (roll(4) < WIDE_CHANCE) {
            wideLeft = WIDE_STEPS;
            wider = roll(5) < HALL_SHARE ? HALL_WIDER : WIDER;
        }
    }

    /** The direction for the next step. */
    double wanted() {
        double wanted = angle + (roll(6) - 0.5) * WOBBLE + (turnLeft > 0 ? turnPerStep : 0);
        return Math.clamp(wanted, main - FARTHEST_FROM_MAIN, main + FARTHEST_FROM_MAIN);
    }

    boolean allows(double direction) {
        return Math.abs(direction - main) <= FARTHEST_FROM_MAIN + 0.001;
    }

    /** Half the width of the oval here. */
    double radius() {
        return RADIUS + wider * swell();
    }

    /** Half the height of the oval here. */
    double halfHeight() {
        return HALF_HEIGHT + (wider == HALL_WIDER ? HALL_HIGHER * swell() : 0);
    }

    /** From 0 to 1 and back over the length of a wider part. */
    private double swell() {
        return Math.sin(Math.PI * wideLeft / (WIDE_STEPS + 1));
    }

    private double roll(int what) {
        return Chance.at(seedX + 31 * step, what, seedZ);
    }
}
