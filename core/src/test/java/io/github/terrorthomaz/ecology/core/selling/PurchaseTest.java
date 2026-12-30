package io.github.terrorthomaz.ecology.core.selling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class PurchaseTest {
    private static final Sale HONEYCOMBS = new Sale(3, 1, false, 8, 2);
    private static final Sale HONEY = new Sale(1, 1, true, 8, 2);
    private static final Sale COBBLESTONE = new Sale(16, 1, false, 2, 1);
    private static final Sale DIAMONDS = new Sale(1, 8, false, 3, 15);

    @Test
    void nothingIsFree() {
        assertNull(Purchase.choose(List.of(HONEYCOMBS, HONEY), 0, 5, 16));
        assertNull(Purchase.choose(List.of(HONEY), 5, 0, 16));
        assertNull(Purchase.choose(List.of(), 5, 5, 16));
    }

    @Test
    void whatIsSoldOutCannotBeBought() {
        assertNull(Purchase.choose(List.of(new Sale(3, 1, false, 0, 2)), 5, 0, 16));
    }

    @Test
    void bottlesAreForHoney() {
        assertEquals(new Purchase(1, 2), Purchase.choose(List.of(HONEYCOMBS, HONEY), 5, 2, 16));
        assertEquals(new Purchase(0, 5), Purchase.choose(List.of(HONEYCOMBS, HONEY), 5, 0, 16));
    }

    @Test
    void theMostSpecialThingThatCanBePaidGoesFirst() {
        assertEquals(new Purchase(1, 2), Purchase.choose(List.of(COBBLESTONE, DIAMONDS), 17, 0, 16));
        assertEquals(new Purchase(0, 1), Purchase.choose(List.of(COBBLESTONE, DIAMONDS), 7, 0, 16));
    }

    @Test
    void nobodyCarriesMoreThanFits() {
        assertEquals(new Purchase(0, 5), Purchase.choose(List.of(HONEYCOMBS), 64, 0, 16));
        assertEquals(new Purchase(0, 1), Purchase.choose(List.of(new Sale(32, 1, false, 4, 1)), 64, 0, 16));
    }
}
