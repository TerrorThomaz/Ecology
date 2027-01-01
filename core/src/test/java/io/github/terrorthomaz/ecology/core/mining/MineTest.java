package io.github.terrorthomaz.ecology.core.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Task.Work;
import java.util.ArrayList;
import java.util.Comparator;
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
        private final Set<Cell> holes = new HashSet<>();
        private final Set<Cell> torches = new HashSet<>();
        private final Set<Cell> floorsAsked = new HashSet<>();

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
        public String gives(int x, int y, int z) {
            return at(x, y, z) == Kind.ORE ? "minecraft:diamond" : "minecraft:cobblestone";
        }

        @Override
        public boolean isSafe(int x, int y, int z) {
            return true;
        }

        @Override
        public boolean hasFloor(int x, int y, int z) {
            floorsAsked.add(new Cell(x, y, z));
            return !holes.contains(new Cell(x, y, z));
        }

        @Override
        public boolean isDark(int x, int y, int z) {
            return torches.stream().noneMatch(torch -> Math.abs(torch.x - x) + Math.abs(torch.z - z) < 4);
        }
    }

    private final Mountain mountain = new Mountain();
    private final Stock stock = new Stock();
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
        return digOut(mine, mountain, stock);
    }

    private static List<Task> digOut(Mine mine, Mountain mountain, Stock stock) {
        List<Task> done = new ArrayList<>();
        while (!mine.isFinished()) {
            Task task = mine.next(mountain, stock);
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

    private static boolean isDug(Task task) {
        return task.work() == Work.DIG;
    }

    /** The tunnels of several stations, each in its own mountain. */
    private static List<List<Task>> tunnels() {
        List<List<Task>> tunnels = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            Mountain rock = new Mountain();
            rock.open(1000 * i + 1, 0);
            rock.set(1000 * i, 0, 0, Kind.CLOSED);
            tunnels.add(digOut(new Mine(1000 * i, 0, 0), rock, new Stock()));
        }
        return tunnels;
    }

    @Test
    void theTunnelIsOvalAndStaysOnTheLevelOfTheStation() {
        for (List<Task> tunnel : tunnels()) {
            assertTrue(tunnel.stream().allMatch(task -> task.y() >= 0 && task.y() <= 5), "no deeper and not too high");
            long[] perHeight = new long[6];
            tunnel.stream().filter(MineTest::isDug).forEach(task -> perHeight[task.y()]++);
            assertTrue(perHeight[1] > perHeight[0], "it should be widest above the floor");
            assertTrue(perHeight[1] > perHeight[3], "and round at the top");
        }
    }

    @Test
    void theTunnelIsFourBlocksHigh() {
        for (List<Task> tunnel : tunnels()) {
            Set<Cell> dug = new HashSet<>();
            tunnel.stream().filter(MineTest::isDug).forEach(task -> dug.add(new Cell(task.x(), task.y(), task.z())));
            Set<Cell> way = new HashSet<>();
            tunnel.forEach(task -> way.add(new Cell(task.standX(), 0, task.standZ())));
            long high = way.stream().filter(place -> dug.contains(new Cell(place.x, 3, place.z))).count();
            assertTrue(high >= way.size() * 0.9, "only " + high + " of " + way.size() + " places are four blocks high");
        }
    }

    @Test
    void tunnelsTurnAndSomeHaveHalls() {
        List<List<Task>> tunnels = tunnels();
        long turning = tunnels.stream().filter(tunnel -> tunnel.stream().anyMatch(task -> Math.abs(task.z()) > 12)).count();
        long halls = tunnels.stream().filter(tunnel -> tunnel.stream().anyMatch(task -> isDug(task) && task.y() == 4)).count();
        assertTrue(turning >= 4, "only " + turning + " of 12 tunnels turn");
        assertTrue(halls >= 2 && halls < 12, halls + " of 12 tunnels have a hall");
        assertTrue(tunnels.stream().mapToInt(List::size).distinct().count() > 6, "they should differ");
    }

    @Test
    void theSameStationAlwaysGetsTheSameTunnel() {
        assertEquals(tunnels(), tunnels());
    }

    @Test
    void doesNothingWhenThereIsNoRoomNextToTheStation() {
        set(1, Kind.ROCK);
        assertTrue(digOut().isEmpty());
    }

    @Test
    void startsAnotherTunnelOnTheNextOpenSide() {
        mountain.open(-1, 0);
        List<Task> done = digOut();
        assertTrue(done.stream().anyMatch(task -> task.x() > 10));
        assertTrue(done.stream().anyMatch(task -> task.x() < -10));
    }

    @Test
    void bendsAwayFromLava() {
        for (int z = -80; z <= 80; z++) {
            for (int y = 0; y <= 8; y++) {
                mountain.set(12, y, z, Kind.CLOSED);
            }
        }
        List<Task> done = digOut();
        assertTrue(done.stream().allMatch(task -> task.x() < 12));
        int farthest = done.stream().mapToInt(task -> Math.abs(task.z())).max().orElseThrow();
        assertTrue(farthest > 20, "it should go on along the lava, but got " + farthest);
    }

    @Test
    void stopsWhereItCannotGoOn() {
        for (int z = -40; z <= 40; z++) {
            for (int x = -40; x <= 60; x++) {
                if (x > 6 || Math.abs(z) > 3) {
                    mountain.holes.add(new Cell(x, 0, z));
                }
            }
        }
        List<Task> done = digOut();
        assertFalse(done.isEmpty());
        assertTrue(done.stream().allMatch(task -> task.standX() <= 6 && Math.abs(task.standZ()) <= 3));
        assertTrue(done.stream().filter(task -> task.y() == 0).allMatch(task -> task.x() <= 6 && Math.abs(task.z()) <= 3),
                "it should not open the edge of a drop");
    }

    @Test
    void takesWantedOreFromTheWallAndLeavesTheFloor() {
        for (int x = 1; x <= 20; x++) {
            for (int z = -12; z <= 12; z++) {
                mountain.set(x, -1, z, Kind.ORE);
                mountain.set(x, 3, z, Kind.ORE);
            }
        }
        List<Task> done = digOut();
        assertTrue(done.stream().noneMatch(task -> task.y() < 0), "the floor should stay");
        assertTrue(done.stream().filter(task -> task.y() == 3).count() >= 8, "diamonds in the ceiling should go");
    }

    @Test
    void leavesOreInTheWallWhenItHasEnough() {
        mountain.set(2, 3, 0, Kind.ORE);
        stock.add("minecraft:diamond", 1000);
        digOut();
        assertEquals(Kind.OPEN, mountain.at(2, 2, 0), "the miner should be able to reach it");
        assertEquals(Kind.ORE, mountain.at(2, 3, 0));
    }

    @Test
    void lightsTheTunnel() {
        assertEquals(Mine.LENGTH / 8, digOut().stream().filter(task -> task.work() == Work.LIGHT).count());
    }

    /** Halls and bends come in many combinations, and a miner should not get stuck in any of them. */
    @Test
    void everyTunnelEndsAndIsLit() {
        for (int i = 0; i < 400; i++) {
            Mountain rock = new Mountain();
            int x = 977 * i;
            int z = -311 * i;
            rock.open(x + 1, z);
            rock.set(x, 0, z, Kind.CLOSED);
            List<Task> done = digOut(new Mine(x, 0, z), rock, new Stock());
            assertTrue(done.stream().anyMatch(task -> task.work() == Work.LIGHT), "no torch near " + x + ", " + z);
        }
    }

    @Test
    void aFinishedMineStaysEmptyUntilSomethingChanges() {
        digOut();
        mine.lookAgain();
        assertTrue(digOut().isEmpty());
        set(2, Kind.ROCK);
        mine.lookAgain();
        assertEquals(List.of(new Task(Work.DIG, 2, 0, 0, 1, 0)), digOut());
    }

    @Test
    void givesUpATunnelThatItCannotReach() {
        Task first = mine.next(mountain, stock);
        mine.cannotReach(first);
        assertEquals(first, mine.next(mountain, stock));
        mine.cannotReach(first);
        while (!mine.isFinished()) {
            assertNull(mine.next(mountain, stock));
        }
    }

    /** Otherwise it would walk to and fro between the two for ever, and never try the sides where it can dig. */
    @Test
    void triesTheOtherSidesWhenItCannotReachTwoOfThem() {
        mountain.open(0, 1);
        mountain.open(-1, 0);
        for (int tries = 0; tries < 20; tries++) {
            Task task = mine.next(mountain, stock);
            assertTrue(task != null);
            if (task.standX() < 0) {
                return;
            }
            mine.cannotReach(task);
        }
        throw new AssertionError("it should get to the third side");
    }

    /** Land that is not loaded counts as closed, and looking for a floor there would make the server wait for it. */
    @Test
    void asksNothingMoreAboutClosedLand() {
        for (int x = 6; x <= 60; x++) {
            for (int y = -1; y <= 8; y++) {
                for (int z = -60; z <= 60; z++) {
                    mountain.set(x, y, z, Kind.CLOSED);
                }
            }
        }
        digOut();
        assertTrue(mountain.floorsAsked.stream().allMatch(floor -> mountain.at(floor.x, floor.y, floor.z) != Kind.CLOSED));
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
        assertEquals(8, stock.count("minecraft:diamond"));
    }

    @Test
    void takesLessOfWhatIsCommon() {
        List<String> rareToCommon = List.of("minecraft:diamond", "minecraft:raw_iron", "minecraft:redstone",
                "minecraft:raw_copper", "minecraft:cobblestone");
        List<Integer> taken = rareToCommon.stream().map(item -> {
            int wanted = 0;
            for (int i = 0; i < 1000; i++) {
                wanted += new Stock().wants(item, i % 10, i / 100, i / 10 % 10) ? 1 : 0;
            }
            return wanted;
        }).toList();
        assertEquals(1000, taken.getFirst());
        assertEquals(taken.stream().sorted(Comparator.reverseOrder()).toList(), taken);
        assertTrue(taken.getLast() > 100 && taken.getLast() < 230, "a sixth of the cobblestone: " + taken);
        assertFalse(new Stock().wants("minecraft:dirt", 0, 0, 0));
    }

    @Test
    void experiencedMinersDigFaster() {
        assertEquals(60, Skill.digTicks(1));
        assertEquals(32, Skill.digTicks(5));
    }
}
