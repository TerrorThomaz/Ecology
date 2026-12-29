package io.github.terrorthomaz.ecology.core.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Task.Work;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Checks where a miner digs. The station stands at 0, 0, 0 in solid rock. */
class MineTest {
    private record Cell(int x, int y, int z) {
    }

    private static final class Mountain implements Rock {
        private final Map<Cell, Kind> special = new HashMap<>();
        private final Set<Cell> unsafe = new HashSet<>();
        private final Set<Cell> holes = new HashSet<>();
        private final Set<Cell> torches = new HashSet<>();

        void set(int x, int y, int z, Kind kind) {
            special.put(new Cell(x, y, z), kind);
        }

        void open(int x, int z) {
            set(x, 0, z, Kind.OPEN);
            set(x, 1, z, Kind.OPEN);
        }

        @Override
        public Kind at(int x, int y, int z) {
            return special.getOrDefault(new Cell(x, y, z), Kind.ROCK);
        }

        @Override
        public boolean isSafe(int x, int y, int z) {
            return !unsafe.contains(new Cell(x, y, z));
        }

        @Override
        public boolean hasFloor(int x, int y, int z) {
            return !holes.contains(new Cell(x, y, z));
        }

        @Override
        public boolean isDark(int x, int y, int z) {
            return torches.stream().noneMatch(torch -> Math.abs(torch.x - x) + Math.abs(torch.z - z) < 4);
        }
    }

    private final Mountain mountain = new Mountain();
    private final Mine mine = new Mine(0, 0, 0);

    MineTest() {
        set(0, Kind.CLOSED);
        mountain.open(1, 0);
    }

    private void set(int x, Kind kind) {
        mountain.set(x, 0, 0, kind);
    }

    /** Digs everything there is, and returns it in order. */
    private List<Task> digOut() {
        List<Task> done = new ArrayList<>();
        while (!mine.isFinished()) {
            Task task = mine.next(mountain);
            if (task == null) {
                continue;
            }
            assertEquals(Kind.OPEN, mountain.at(task.standX(), 0, task.standZ()), "stands in the rock: " + task);
            if (task.work() == Work.LIGHT) {
                mountain.torches.add(new Cell(task.x(), task.y(), task.z()));
            } else {
                mountain.set(task.x(), task.y(), task.z(), Kind.OPEN);
            }
            done.add(task);
            assertTrue(done.size() < 5000, "never stops");
        }
        return done;
    }

    @Test
    void digsAwayFromTheOpenSideOnTheLevelOfTheStation() {
        List<Task> done = digOut();
        assertEquals(new Task(Work.DIG, 2, 1, 0, 1, 0), done.getFirst());
        assertEquals(new Task(Work.DIG, 2, 0, 0, 1, 0), done.get(1));
        assertTrue(done.stream().allMatch(task -> task.x() > 0 && (task.y() == 0 || task.y() == 1)));
        int columns = Mine.GALLERY - 1 + 2 * Mine.SIDE_TUNNEL * (Mine.GALLERY / Mine.BETWEEN_TUNNELS);
        assertEquals(2 * columns, done.stream().filter(task -> task.work() == Work.DIG).count());
    }

    @Test
    void doesNothingWhenThereIsNoRoomNextToTheStation() {
        set(1, Kind.ROCK);
        assertTrue(digOut().isEmpty());
    }

    @Test
    void takesOreFromTheWallAndFollowsIt() {
        mountain.set(2, 0, 1, Kind.ORE);
        mountain.set(2, 0, 2, Kind.ORE);
        mountain.set(2, 2, 0, Kind.ORE);
        mountain.set(2, -1, 0, Kind.ORE);
        digOut();
        assertEquals(Kind.OPEN, mountain.at(2, 0, 1));
        assertEquals(Kind.OPEN, mountain.at(2, 0, 2));
        assertEquals(Kind.OPEN, mountain.at(2, 2, 0));
        assertEquals(Kind.ORE, mountain.at(2, -1, 0), "the floor should stay");
    }

    @Test
    void endsATunnelAtLavaButDigsTheOthers() {
        mountain.set(4, 0, 3, Kind.CLOSED);
        List<Task> done = digOut();
        assertTrue(done.stream().noneMatch(task -> task.x() == 4 && task.z() > 3));
        assertTrue(done.stream().anyMatch(task -> task.x() == 4 && task.z() == -Mine.SIDE_TUNNEL));
        assertTrue(done.stream().anyMatch(task -> task.x() == Mine.GALLERY));
    }

    @Test
    void leavesTheLastBlockInFrontOfWater() {
        mountain.unsafe.add(new Cell(6, 0, 0));
        mountain.set(3, 0, 1, Kind.ORE);
        mountain.unsafe.add(new Cell(3, 0, 1));
        assertTrue(digOut().stream().allMatch(task -> task.x() < 6));
        assertEquals(Kind.ORE, mountain.at(3, 0, 1));
    }

    @Test
    void nothingBehindTheEndOfAGalleryIsDug() {
        mountain.holes.add(new Cell(6, 0, 0));
        assertTrue(digOut().stream().allMatch(task -> task.x() < 6));
    }

    @Test
    void lightsEveryJunction() {
        assertEquals(Mine.GALLERY / Mine.BETWEEN_TUNNELS, digOut().stream().filter(task -> task.work() == Work.LIGHT).count());
    }

    @Test
    void aFinishedMineStaysEmptyUntilSomethingChanges() {
        digOut();
        mine.lookAgain();
        assertTrue(digOut().isEmpty());
        set(5, Kind.ROCK);
        mine.lookAgain();
        assertEquals(List.of(new Task(Work.DIG, 5, 0, 0, 4, 0)), digOut());
    }

    @Test
    void givesUpATunnelThatItCannotReach() {
        Task first = mine.next(mountain);
        mine.cannotReach(first);
        assertEquals(first, mine.next(mountain));
        mine.cannotReach(first);
        while (!mine.isFinished()) {
            assertNull(mine.next(mountain));
        }
    }

    @Test
    void sellsOnlyWhatItDug() {
        Stock stock = new Stock();
        assertTrue(stock.forSale().isEmpty());
        stock.add("minecraft:raw_iron", 7);
        stock.add("minecraft:coal", 7);
        stock.add("minecraft:dirt", 64);
        Goods iron = stock.forSale().getFirst();
        assertEquals(1, stock.forSale().size(), "coal goes by eight");
        assertEquals(2, stock.sales(iron));
        stock.sold(iron);
        stock.sold(iron);
        assertTrue(stock.forSale().isEmpty());
        assertEquals(1, new Stock(stock.save()).count("minecraft:raw_iron"));
        assertEquals(0, stock.count("minecraft:dirt"));
    }

    @Test
    void stockHasALimit() {
        Stock stock = new Stock();
        stock.add("minecraft:diamond", 1000);
        assertEquals(12, stock.count("minecraft:diamond"));
    }

    @Test
    void plainRockIsKeptOnlySometimes() {
        assertTrue(Stock.isKept(true, 0.99));
        assertTrue(Stock.isKept(false, 0.3));
        assertFalse(Stock.isKept(false, 0.4));
    }

    @Test
    void experiencedMinersDigFaster() {
        assertEquals(100, Skill.digTicks(1));
        assertEquals(60, Skill.digTicks(5));
    }
}
