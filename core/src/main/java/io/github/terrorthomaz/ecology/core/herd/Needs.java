package io.github.terrorthomaz.ecology.core.herd;

/** What an animal lacks, from 0 (satisfied) to 1 (urgent). */
public record Needs(float hunger, float thirst, float tiredness) {
    /** Where animals start when they have no saved needs yet. */
    public static final Needs START = new Needs(0.3F, 0.2F, 0.2F);

    // Ticks from satisfied to urgent. A Minecraft day is 24,000 ticks.
    private static final float THIRSTY_AFTER = 16_000;
    private static final float TIRED_AFTER = 18_000;
    private static final float RESTED_AFTER = 8_000;
    // Close to how often an unmodded sheep eats, so wool grows back at a similar pace.
    private static final float MEAL = 0.15F;
    private static final float HAND_FED = 0.5F;

    public Needs {
        hunger = clamp(hunger);
        thirst = clamp(thirst);
        tiredness = clamp(tiredness);
    }

    public Needs after(long ticks, boolean resting, float hungryAfter) {
        // A resting body uses less.
        float effort = resting ? 0.5F : 1;
        return new Needs(
                hunger + effort * ticks / hungryAfter,
                thirst + effort * ticks / THIRSTY_AFTER,
                tiredness + (resting ? -ticks / RESTED_AFTER : ticks / TIRED_AFTER));
    }

    public Needs afterMeal() {
        return new Needs(hunger - MEAL, thirst, tiredness);
    }

    /** Meat fills much more than a mouthful of grass. */
    Needs afterMeat(float amount) {
        return new Needs(hunger - amount, thirst, tiredness);
    }

    /** What a player brings, such as wheat, is worth several mouthfuls of grass. */
    public Needs afterHandFeeding() {
        return new Needs(hunger - HAND_FED, thirst, tiredness);
    }

    public Needs afterDrink() {
        return new Needs(hunger, 0, tiredness);
    }

    private static float clamp(float value) {
        return Math.clamp(value, 0F, 1F);
    }
}
