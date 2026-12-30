package io.github.terrorthomaz.ecology.core.beekeeping;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RoundsTest {
    private static final UUID ANNA = new UUID(0, 1);
    private static final UUID BRAM = new UUID(0, 2);
    private static final List<Integer> HIVES = List.of(1, 2, 3, 4, 5, 6);

    private final Rounds<Integer> rounds = new Rounds<>();

    @Test
    void aBetterBeekeeperLooksAfterMoreHives() {
        assertEquals(4, Rounds.most(1));
        assertEquals(8, Rounds.most(5));
        assertEquals(8, Rounds.most(99));
    }

    @Test
    void takesTheNearestHives() {
        assertEquals(List.of(1, 2, 3, 4), rounds.divide(ANNA, HIVES, 4, 0));
    }

    @Test
    void aSecondBeekeeperTakesTheOthers() {
        rounds.divide(ANNA, HIVES, 4, 0);
        assertEquals(List.of(5, 6), rounds.divide(BRAM, HIVES, 4, 10));
        assertEquals(List.of(1, 2, 3, 4), rounds.divide(ANNA, HIVES, 5, 20));
    }

    @Test
    void hivesOfSomeoneWhoIsGoneAreFreeAgain() {
        rounds.divide(ANNA, HIVES, 4, 0);
        assertEquals(List.of(1, 2, 3, 4), rounds.divide(BRAM, HIVES, 4, Rounds.FORGOTTEN + 1));
    }

    @Test
    void aHiveThatIsNoLongerThereMakesRoomForAnother() {
        rounds.divide(ANNA, HIVES, 4, 0);
        assertEquals(List.of(2, 3, 4, 5), rounds.divide(ANNA, List.of(2, 3, 4, 5, 6), 4, 10));
        assertEquals(List.of(6), rounds.divide(BRAM, List.of(2, 3, 4, 5, 6), 4, 10));
    }
}
