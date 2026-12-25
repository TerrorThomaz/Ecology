package io.github.terrorthomaz.ecology.core.herd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.Species;
import org.junit.jupiter.api.Test;

class PetTest {
    private static final int DAY = 24_000;

    private static int pains(Pet pet, int days, boolean cared) {
        int pains = 0;
        for (int tick = 0; tick < days * DAY; tick += 100) {
            LifeEvent.Kind kind = pet.live(100, false);
            pains += kind == LifeEvent.Kind.HUNGER || kind == LifeEvent.Kind.THIRST ? 1 : 0;
            if (cared && tick % (DAY / 2) == 0) {
                pet.setNeeds(pet.needs().afterDrink().afterHandFeeding());
            }
        }
        return pains;
    }

    @Test
    void aForgottenDogSuffersAndACaredForOneDoesNot() {
        assertEquals(0, pains(new Pet(Species.WOLF, Needs.START), 10, true));
        int pains = pains(new Pet(Species.WOLF, Needs.START), 4, false);
        assertTrue(pains >= 20, "pains: " + pains);
    }

    @Test
    void aDogEatsWhatItCatches() {
        Pet pet = new Pet(Species.WOLF, new Needs(0.9F, 0, 0));
        pet.ate(0.5F);
        assertEquals(0.4F, pet.needs().hunger(), 0.01F);
    }
}
