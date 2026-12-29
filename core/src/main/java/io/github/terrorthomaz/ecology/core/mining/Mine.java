package io.github.terrorthomaz.ecology.core.mining;

import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Task.Work;
import java.util.ArrayList;
import java.util.List;

/**
 * The mine around one workstation, all on the level of that station. From every side of the station that has room
 * runs a gallery, with side tunnels left and right of it. A tunnel ends where the miner must not dig, and a mine that
 * is dug out stays empty.
 */
public final class Mine {
    static final int GALLERY = 24;
    static final int SIDE_TUNNEL = 12;
    /** Leaves three blocks between side tunnels, so that every ore in between can be seen from one of them. */
    static final int BETWEEN_TUNNELS = 4;
    /** How deep the miner follows ore into a wall. */
    private static final int REACH = 3;
    /** Looking at more would take too long for one turn. */
    private static final int COLUMNS_PER_LOOK = 48;

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final List<Column> PLAN = plan();
    private static final int TUNNELS = PLAN.stream().mapToInt(Column::tunnel).max().orElseThrow() + 1;

    /** A place to walk, two blocks high. Everything is relative to the station, and "from" is the column before it. */
    private record Column(int x, int z, int fromX, int fromZ, int tunnel, int parent, boolean isStart, boolean isJunction) {
    }

    private final int x;
    private final int y;
    private final int z;
    private boolean[] closed = new boolean[TUNNELS];
    private int next;
    private Task unreachable;

    public Mine(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    private static List<Column> plan() {
        List<Column> plan = new ArrayList<>();
        int tunnel = 0;
        for (int[] side : SIDES) {
            int gallery = tunnel++;
            for (int step = 1; step <= GALLERY; step++) {
                int galleryX = side[0] * step;
                int galleryZ = side[1] * step;
                boolean isJunction = step % BETWEEN_TUNNELS == 0;
                plan.add(new Column(galleryX, galleryZ, galleryX - side[0], galleryZ - side[1], gallery, gallery,
                        step == 1, isJunction));
                for (int turn = -1; isJunction && turn <= 1; turn += 2) {
                    int acrossX = side[1] * turn;
                    int acrossZ = side[0] * turn;
                    for (int far = 1; far <= SIDE_TUNNEL; far++) {
                        plan.add(new Column(galleryX + acrossX * far, galleryZ + acrossZ * far,
                                galleryX + acrossX * (far - 1), galleryZ + acrossZ * (far - 1), tunnel, gallery, false, false));
                    }
                    tunnel++;
                }
            }
        }
        return List.copyOf(plan);
    }

    /** The next thing to do. Null when there is nothing, or when the miner has to look further next time. */
    public Task next(Rock rock) {
        for (int looked = 0; looked < COLUMNS_PER_LOOK && next < PLAN.size(); looked++) {
            Column column = PLAN.get(next);
            Task task = closed[column.tunnel] || closed[column.parent] ? null : taskAt(column, rock);
            if (task != null) {
                return task;
            }
            next++;
        }
        return null;
    }

    /** Whether the whole mine has been looked at. */
    public boolean isFinished() {
        return next >= PLAN.size();
    }

    /** Look at everything again, because the world may have changed. */
    public void lookAgain() {
        next = 0;
        closed = new boolean[TUNNELS];
    }

    /** Leave the place that the last task was for as it is. */
    public void skip() {
        next++;
    }

    /** The miner could not get to a task. Something may have fallen behind it, so look again once before giving up. */
    public void cannotReach(Task task) {
        if (task.equals(unreachable)) {
            closed[PLAN.get(next).tunnel] = true;
        } else {
            unreachable = task;
            lookAgain();
        }
    }

    private Task taskAt(Column column, Rock rock) {
        int columnX = x + column.x;
        int columnZ = z + column.z;
        Kind feet = rock.at(columnX, y, columnZ);
        Kind head = rock.at(columnX, y + 1, columnZ);
        boolean isOpen = feet == Kind.OPEN && head == Kind.OPEN;
        // The player decides where to dig, by leaving room on that side of the station.
        if (feet == Kind.CLOSED || head == Kind.CLOSED || column.isStart && !isOpen || !rock.hasFloor(columnX, y, columnZ)) {
            closed[column.tunnel] = true;
            return null;
        }
        if (!isOpen) {
            // Both at once, so that the miner does not dig half a tunnel towards lava.
            if (feet != Kind.OPEN && !rock.isSafe(columnX, y, columnZ)
                    || head != Kind.OPEN && !rock.isSafe(columnX, y + 1, columnZ)) {
                closed[column.tunnel] = true;
                return null;
            }
            return new Task(Work.DIG, columnX, head == Kind.OPEN ? y : y + 1, columnZ, x + column.fromX, z + column.fromZ);
        }
        Task ore = oreAround(columnX, columnZ, rock);
        if (ore != null) {
            return ore;
        }
        return column.isJunction && rock.isDark(columnX, y, columnZ)
                ? new Task(Work.LIGHT, columnX, y, columnZ, columnX, columnZ) : null;
    }

    /** Ore that can be seen from here in a wall or the ceiling. The floor stays, or the miner could not walk on. */
    private Task oreAround(int columnX, int columnZ, Rock rock) {
        for (int[] side : SIDES) {
            for (int height = 0; height <= 1; height++) {
                Task ore = follow(columnX, y + height, columnZ, side[0], 0, side[1], rock);
                if (ore != null) {
                    return ore;
                }
            }
        }
        return follow(columnX, y + 1, columnZ, 0, 1, 0, rock);
    }

    private Task follow(int fromX, int fromY, int fromZ, int stepX, int stepY, int stepZ, Rock rock) {
        for (int far = 1; far <= REACH; far++) {
            int oreX = fromX + stepX * far;
            int oreY = fromY + stepY * far;
            int oreZ = fromZ + stepZ * far;
            Kind kind = rock.at(oreX, oreY, oreZ);
            if (kind == Kind.ORE) {
                return rock.isSafe(oreX, oreY, oreZ) ? new Task(Work.DIG, oreX, oreY, oreZ, fromX, fromZ) : null;
            }
            if (kind != Kind.OPEN) {
                return null;
            }
        }
        return null;
    }
}
