package io.github.terrorthomaz.ecology.core.mining;

import io.github.terrorthomaz.ecology.core.mining.Rock.Kind;
import io.github.terrorthomaz.ecology.core.mining.Task.Work;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The mine around one workstation, on the level of that station: an oval tunnel with a flat floor that follows a
 * {@link Course}. Where the rock ends it bends away, and when it can go no further the next one starts on another side
 * of the station that has room. A mine that is dug out stays empty.
 */
public final class Mine {
    static final int LENGTH = 48;
    private static final int SIDES = 4;
    /** How deep the miner follows ore into a wall. */
    private static final int REACH = 2;
    private static final int BETWEEN_TORCHES = 8;
    /** A torch farther to the side would leave the middle of a hall dark. */
    private static final int FARTHEST_TORCH = 3;
    /** Makes the walls uneven, as if they were cut by hand. */
    private static final double ROUGHNESS = 0.3;
    /** When something is in the way, the tunnel tries small bends to both sides first and then sharper ones. */
    private static final double BEND = 0.25;
    private static final int BENDS = 22;
    /** Looking further would take too long for one turn. */
    private static final int STEPS_PER_LOOK = 8;

    /** A place on the floor. */
    private record Place(int x, int z) {
    }

    /** A block of the oval, or in the wall around it, where only ore is of interest. */
    private record Cell(int x, int y, int z, double distance, boolean isWall) {
    }

    private final int x;
    private final int y;
    private final int z;
    private int side;
    private int step;
    private Course course;
    /** The exact middle of the tunnel, where the last step ended. */
    private double middleX;
    private double middleZ;
    private Place last;
    /** The step that the miner works on, or null when that is not decided yet. */
    private Place ahead;
    private double aheadX;
    private double aheadZ;
    private double aheadAngle;
    /** Only for a step to a diagonal neighbour: the block next to both, to walk round the corner. */
    private Place corner;
    private List<Cell> cells = List.of();
    private int nextCell;
    /** What the miner could not get to in this round. */
    private final Set<Task> unreachable = new HashSet<>();

    public Mine(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
        startSide(0);
    }

    private void startSide(int newSide) {
        side = newSide;
        step = 0;
        course = new Course(x + 7 * side, z, side * Math.PI / 2);
        middleX = x;
        middleZ = z;
        last = new Place(x, z);
        ahead = null;
    }

    /** The next thing to do. Null when there is nothing, or when the miner has to look further next time. */
    public Task next(Rock rock, Stock stock) {
        for (int looked = 0; looked < STEPS_PER_LOOK && !isFinished(); looked++) {
            if ((ahead == null || !canWalkOn(rock)) && !choose(rock)) {
                startSide(side + 1);
                continue;
            }
            Task task = taskHere(rock, stock);
            if (task != null) {
                return task;
            }
            finishStep();
        }
        return null;
    }

    /** Whether the whole mine has been looked at. */
    public boolean isFinished() {
        return side >= SIDES;
    }

    /** Look at everything again, because the world may have changed. */
    public void lookAgain() {
        unreachable.clear();
        startSide(0);
    }

    /** Leave this part of the tunnel as it is. */
    public void skip() {
        finishStep();
    }

    /** The miner could not get to a task. Something may have fallen behind it, so look again once before giving up. */
    public void cannotReach(Task task) {
        startSide(unreachable.add(task) ? 0 : side + 1);
    }

    private void finishStep() {
        last = ahead;
        middleX = aheadX;
        middleZ = aheadZ;
        course.advance(aheadAngle);
        ahead = null;
        if (++step > LENGTH) {
            startSide(side + 1);
        }
    }

    /** Decides where the tunnel goes from here. False when there is no way on. */
    private boolean choose(Rock rock) {
        double wanted = step == 0 ? side * Math.PI / 2 : course.wanted();
        for (int bend = 0; bend <= BENDS; bend++) {
            double angle = wanted + (bend % 2 == 0 ? -1 : 1) * (bend + 1) / 2 * BEND;
            if (step == 0 && bend != 0 || !course.allows(angle)) {
                continue;
            }
            aheadAngle = angle;
            aheadX = middleX + Math.cos(angle);
            aheadZ = middleZ + Math.sin(angle);
            ahead = new Place((int) Math.round(aheadX), (int) Math.round(aheadZ));
            corner = null;
            if (ahead.x != last.x && ahead.z != last.z) {
                Place one = new Place(ahead.x, last.z);
                corner = canPass(one, rock) ? one : new Place(last.x, ahead.z);
            }
            // The player decides where to dig, by leaving room on that side of the station.
            if (canWalkOn(rock) && (step > 0 || isWalkable(ahead, rock))) {
                cells = step == 0 ? List.of() : oval();
                nextCell = 0;
                return true;
            }
        }
        ahead = null;
        return false;
    }

    /** All blocks of the oval around the middle, from the inside out, and then the wall. */
    private List<Cell> oval() {
        double radius = course.radius();
        double halfHeight = course.halfHeight();
        // A little below the middle of the oval, so that the floor is wide enough to walk on.
        double middleY = halfHeight - 0.4;
        int across = (int) Math.ceil(radius) + REACH;
        List<Cell> oval = new ArrayList<>();
        for (int cellX = ahead.x - across; cellX <= ahead.x + across; cellX++) {
            for (int cellZ = ahead.z - across; cellZ <= ahead.z + across; cellZ++) {
                double sideways = Math.hypot(cellX - aheadX, cellZ - aheadZ);
                for (int height = 0; height <= middleY + halfHeight + REACH; height++) {
                    double upwards = Math.abs(height - middleY);
                    double distance = Math.hypot(sideways / radius, upwards / halfHeight);
                    double rough = (Chance.at(cellX, y + height, cellZ) - 0.5) * ROUGHNESS;
                    if (distance + rough <= 1) {
                        oval.add(new Cell(cellX, y + height, cellZ, distance, false));
                    } else if (Math.hypot(sideways / (radius + REACH), upwards / (halfHeight + REACH)) <= 1) {
                        oval.add(new Cell(cellX, y + height, cellZ, distance, true));
                    }
                }
            }
        }
        oval.sort(Comparator.comparing(Cell::isWall).thenComparingDouble(Cell::distance));
        return oval;
    }

    private boolean canWalkOn(Rock rock) {
        return canPass(ahead, rock) && (corner == null || canPass(corner, rock));
    }

    private boolean isWalkable(Place place, Rock rock) {
        return rock.at(place.x, y, place.z) == Kind.OPEN && rock.at(place.x, y + 1, place.z) == Kind.OPEN
                && rock.hasFloor(place.x, y, place.z);
    }

    /** Whether the miner can walk here, or could. Both blocks at once, so that nobody digs halfway towards lava. */
    private boolean canPass(Place place, Rock rock) {
        return rock.at(place.x, y, place.z) != Kind.CLOSED && rock.hasFloor(place.x, y, place.z)
                && isOpenOrCanOpen(place.x, y, place.z, rock)
                && isOpenOrCanOpen(place.x, y + 1, place.z, rock);
    }

    private static boolean isOpenOrCanOpen(int x, int y, int z, Rock rock) {
        Kind kind = rock.at(x, y, z);
        return kind == Kind.OPEN || canDig(kind) && rock.isSafe(x, y, z);
    }

    private static boolean canDig(Kind kind) {
        return kind == Kind.ROCK || kind == Kind.ORE;
    }

    private Task taskHere(Rock rock, Stock stock) {
        Task way = corner == null ? null : clear(corner, rock);
        if (way == null) {
            way = clear(ahead, rock);
        }
        if (way != null) {
            return way;
        }
        for (; nextCell < cells.size(); nextCell++) {
            Cell cell = cells.get(nextCell);
            if (wantsToDig(cell, rock, stock)) {
                return new Task(Work.DIG, cell.x, cell.y, cell.z, ahead.x, ahead.z);
            }
        }
        if (step % BETWEEN_TORCHES == BETWEEN_TORCHES / 2 && rock.isDark(ahead.x, y, ahead.z)) {
            Place torch = besideTheWay(rock);
            return new Task(Work.LIGHT, torch.x, y, torch.z, ahead.x, ahead.z);
        }
        return null;
    }

    private Task clear(Place place, Rock rock) {
        for (int height = 1; height >= 0; height--) {
            if (canDig(rock.at(place.x, y + height, place.z))) {
                return new Task(Work.DIG, place.x, y + height, place.z, last.x, last.z);
            }
        }
        return null;
    }

    private Place besideTheWay(Rock rock) {
        int acrossX = (int) Math.round(-Math.sin(aheadAngle));
        int acrossZ = (int) Math.round(Math.cos(aheadAngle));
        for (int far = FARTHEST_TORCH / (Math.abs(acrossX) + Math.abs(acrossZ)); far > 0; far--) {
            Place place = new Place(ahead.x + acrossX * far, ahead.z + acrossZ * far);
            if (isWalkable(place, rock)) {
                return place;
            }
        }
        return ahead;
    }

    /** Rock goes to give the tunnel its shape. Ore goes only when the miner wants it, also from the wall. */
    private boolean wantsToDig(Cell cell, Rock rock, Stock stock) {
        Kind kind = rock.at(cell.x, cell.y, cell.z);
        boolean wants = kind == Kind.ORE ? stock.wants(rock.gives(cell.x, cell.y, cell.z), cell.x, cell.y, cell.z)
                : kind == Kind.ROCK && !cell.isWall;
        return wants && isReachable(cell, rock) && (cell.y > y || rock.hasFloor(cell.x, cell.y, cell.z))
                && rock.isSafe(cell.x, cell.y, cell.z);
    }

    /** Whether it is open on the side of the miner. Otherwise the miner would dig behind water or a wall. */
    private boolean isReachable(Cell cell, Rock rock) {
        int towardsX = Integer.signum(ahead.x - cell.x);
        int towardsY = Integer.signum(y + 1 - cell.y);
        int towardsZ = Integer.signum(ahead.z - cell.z);
        return towardsX != 0 && rock.at(cell.x + towardsX, cell.y, cell.z) == Kind.OPEN
                || towardsY != 0 && rock.at(cell.x, cell.y + towardsY, cell.z) == Kind.OPEN
                || towardsZ != 0 && rock.at(cell.x, cell.y, cell.z + towardsZ) == Kind.OPEN;
    }
}
