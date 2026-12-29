package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.herd.Grid.Cell;
import io.github.terrorthomaz.ecology.core.herd.Herd.Activity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.SplittableRandom;

/** All herds in one dimension. {@link HerdScheduler} decides when its animals get a turn. */
public final class HerdWorld {
    /** Positions are read again this often. */
    public static final int REFRESH_TICKS = 10;
    private static final int REGROUP_TICKS = 100;
    /** Animals up to this many cells apart still belong together, so stragglers are called back. */
    private static final int LINK = 2;
    /** Animals in different areas take turns, so one crowded area cannot use everyone's time. */
    private static final int AREA = 128;

    record AreaKey(int x, int z) {
    }

    private final Land land;
    private final boolean needsEnabled;
    private final SplittableRandom random;
    private final HerdPlanner planner;
    /** Null when populations are switched off. */
    private final LifeCycle life;
    private final KnownWaters waters;
    private final Set<HerdAnimal> animals = new LinkedHashSet<>();
    private final Map<AreaKey, PriorityQueue<HerdAnimal>> areas = new LinkedHashMap<>();
    private final Grid grid = new Grid();
    private List<Herd> herds = List.of();
    private int nextHerdId;
    private long regroupAt;

    /** Herds without births and deaths. */
    public HerdWorld(Land land, boolean needsEnabled, long seed) {
        this(land, needsEnabled, seed, null, new KnownWaters(List.of()));
    }

    /** @param populations the counts to keep up to date, or null to leave out births and deaths */
    public HerdWorld(Land land, boolean needsEnabled, long seed, Populations populations,
                     KnownWaters waters) {
        this.land = land;
        this.needsEnabled = needsEnabled;
        this.random = new SplittableRandom(seed);
        this.planner = new HerdPlanner(land, populations, waters, random);
        this.waters = waters;
        this.life = populations == null ? null : new LifeCycle(populations, planner, random);
    }

    public void add(HerdAnimal animal, long now) {
        animals.add(animal);
        animal.decidedAt = now;
        // Spread the first decisions out, since animals usually arrive in groups.
        animal.dueAt = now + REFRESH_TICKS + random.nextInt(40);
        enqueue(animal);
        regroupAt = Math.min(regroupAt, now + REFRESH_TICKS);
    }

    public void remove(HerdAnimal animal) {
        animal.removed = true;
        animals.remove(animal);
    }

    /** Removes an animal that does not come back, unlike one that is only unloaded. */
    public void died(HerdAnimal animal) {
        remove(animal);
        if (life != null) {
            life.died(animal);
        }
    }

    /** Reports that an animal drowned, so that herds learn to stay away from there. */
    public void drowned(HerdAnimal animal) {
        Spot place = new Spot(animal.x, animal.y, animal.z);
        waters.drowned(place);
        for (Herd herd : herds) {
            if (herd.knownWater != null && herd.knownWater.distanceTo(place.x(), place.z()) < 24) {
                herd.knownWater = null;
            }
        }
    }

    /** The births, deaths and pains since the last call. */
    public List<LifeEvent> takeLifeEvents() {
        return life == null ? List.of() : life.takeEvents();
    }

    public Collection<HerdAnimal> animals() {
        return Collections.unmodifiableSet(animals);
    }

    public List<Herd> herds() {
        return Collections.unmodifiableList(herds);
    }

    /** Call after the adapter has reported new positions. */
    public void refresh(long now) {
        grid.rebuild(animals);
        if (now >= regroupAt) {
            regroup();
            regroupAt = now + REGROUP_TICKS;
        }
        measureHerds();
        noticeHunters(now);
        passOnAlarms(now);
        if (life != null) {
            life.refresh(animals);
        }
    }

    /** Reports that something hurt or startled an animal. The attacker is null when the ecology does not know it. */
    public void frighten(HerdAnimal animal, double x, double z, HerdAnimal attacker, long now) {
        if (!animal.species.isPredator()) {
            alarm(animal, x, z, attacker, 1, now);
        } else if (attacker != null && animal.herd != null) {
            animal.herd.wounds++;
        }
    }

    /** Reports that a predator killed something, which feeds the members of its pack that are there. */
    public void killed(HerdAnimal hunter, float meat) {
        Herd pack = hunter.herd;
        if (pack == null || !hunter.species.isPredator()) {
            return;
        }
        List<HerdAnimal> eaters = animals.stream()
                .filter(animal -> animal.herd == pack && Math.hypot(animal.x - hunter.x, animal.z - hunter.z) < 32).toList();
        eaters.forEach(animal -> animal.needs = animal.needs.afterMeat(meat / eaters.size()));
        // Measured again right away, or the pack would still feel hungry and go after the next one.
        pack.hunger = (float) animals.stream().filter(animal -> animal.herd == pack)
                .mapToDouble(animal -> animal.needs.hunger()).average().orElse(0);
    }

    public void killed(HerdAnimal hunter, HerdAnimal prey) {
        killed(hunter, Hunting.meat(prey.species));
    }

    private void alarm(HerdAnimal animal, double x, double z, HerdAnimal attacker, float strength, long now) {
        boolean calm = !animal.isAfraid(now);
        animal.threat = attacker;
        animal.threatX = x;
        animal.threatZ = z;
        animal.afraidUntil = now + Fear.LASTS;
        if (calm) {
            animal.alarm = strength;
            // Danger does not wait for the animal's turn.
            if (animal.queue != null && animal.queue.remove(animal)) {
                animal.dueAt = now;
                enqueue(animal);
            }
        }
    }

    private void noticeHunters(long now) {
        for (HerdAnimal hunter : animals) {
            if (hunter.prey() == null) {
                continue;
            }
            grid.forEachPreyNear(hunter, Fear.NOTICE, animal -> alarm(animal, hunter.x, hunter.z, hunter, 1, now));
        }
    }

    /** The alarm runs through a herd from neighbour to neighbour, a little weaker each time. */
    private void passOnAlarms(long now) {
        List<HerdAnimal> loud = new ArrayList<>();
        for (HerdAnimal animal : animals) {
            if (animal.alarm > 0) {
                loud.add(animal);
            }
        }
        for (HerdAnimal animal : loud) {
            float left = animal.alarm * Fear.FADES;
            animal.alarm = 0;
            if (left < Fear.FAINT) {
                continue;
            }
            for (HerdAnimal neighbour : grid.neighbours(animal)) {
                if (!neighbour.isAfraid(now)) {
                    alarm(neighbour, animal.threatX, animal.threatZ, animal.threat, left, now);
                }
            }
        }
    }

    /** The way from the water to land that is worth going to, or null. */
    public List<Spot> wayOut(double x, double z, long now) {
        return planner.wayOut(x, z, now);
    }

    /** Whether this is more than a ledge or a small rock in the water. */
    public boolean isRoomy(double x, double z) {
        return planner.isRoomy(x, z);
    }

    Collection<PriorityQueue<HerdAnimal>> areas() {
        return areas.values();
    }

    /** Drops areas that every animal has left. */
    void forgetEmptyAreas() {
        areas.values().removeIf(PriorityQueue::isEmpty);
    }

    private void enqueue(HerdAnimal animal) {
        AreaKey key = new AreaKey(Math.floorDiv((int) Math.floor(animal.x), AREA),
                Math.floorDiv((int) Math.floor(animal.z), AREA));
        animal.queue = areas.computeIfAbsent(key, area -> new PriorityQueue<>(Comparator.comparingLong(a -> a.dueAt)));
        animal.queue.add(animal);
    }

    /** Gives one animal its turn. */
    void decide(HerdAnimal animal, long now) {
        Herd herd = animal.herd;
        boolean undecided = false;
        if (herd != null) {
            planner.startTurn();
            if (needsEnabled) {
                animal.needs = animal.needs.after(now - animal.decidedAt, herd.activity == Activity.REST,
                        Habits.of(animal.species).hungryAfter());
            }
            if (now >= herd.planAgainAt) {
                planner.plan(herd, herds, animals, now);
            }
            planner.planOwnTrip(animal, now);
            undecided = !herd.choices.isEmpty() || !animal.choices.isEmpty();
            boolean wantsDrink = herd.activity == Activity.DRINK || animal.isDrinking();
            if (wantsDrink && land.canDrink(animal)) {
                drink(animal, herd, now);
            }
            // Until the plan is finished it goes on with what it was doing, unless there is danger.
            if (animal.isAfraid(now)) {
                animal.give(Fear.react(animal, herd, grid.neighbours(animal), random));
            } else if (!undecided) {
                Order order = Steering.choose(animal, herd, grid.neighbours(animal), land, random);
                // Without needs nothing makes a sheep stop eating, so it eats only now and then.
                if (order == Order.EAT && !needsEnabled && random.nextInt(30) != 0) {
                    order = Order.STAY;
                }
                animal.give(order);
            }
            if (life != null && needsEnabled) {
                life.live(animal, now - animal.decidedAt, now);
            }
        }
        animal.decidedAt = now;
        animal.dueAt = now + (undecided ? 1 : animal.isAfraid(now) ? 10 + random.nextInt(10) : ticksUntilNextTurn(animal));
        enqueue(animal);
    }

    private void drink(HerdAnimal animal, Herd herd, long now) {
        if (animal.needs.thirst() > 0.1F && !animal.swimming) {
            waters.remember(new Spot(animal.x, animal.y, animal.z));
        }
        if (animal.ownTrip != null) {
            // Whoever comes back from the water has shown the way.
            if (herd.knownWater == null && !animal.swimming) {
                herd.knownWater = new Spot(animal.x, animal.y, animal.z);
            }
        } else if (animal.needs.thirst() > 0.1F) {
            // The first one there has found a place at the shore that can be reached, and the herd follows.
            // Not to a pool far below, such as in a cave, and not to an animal that swims.
            if (!herd.shoreFound && !animal.swimming && Math.abs(animal.y - herd.y) < 6) {
                herd.destination = new Spot(animal.x, animal.y, animal.z);
                herd.knownWater = herd.destination;
                herd.tripWater = herd.destination;
                herd.shoreFound = true;
            }
            if (animal.needs.thirst() > 0.3F) {
                herd.drankAt = now;
            }
        }
        animal.needs = animal.needs.afterDrink();
    }

    private int ticksUntilNextTurn(HerdAnimal animal) {
        int ticks = 50 + random.nextInt(animal.order() == Order.STAY ? 50 : 20);
        if (animal.playerDistance > 64) {
            return ticks * 4;
        }
        return animal.playerDistance > 32 ? ticks * 2 : ticks;
    }

    /**
     * Animals in nearby cells form one herd. Comparing cells instead of animals keeps this
     * cheap in a crowd. A herd that splits stays with its largest part.
     */
    private void regroup() {
        List<List<HerdAnimal>> groups = new ArrayList<>();
        Set<Cell> seen = new HashSet<>();
        for (Cell start : grid.cells().keySet()) {
            if (!seen.add(start)) {
                continue;
            }
            List<HerdAnimal> group = new ArrayList<>();
            Deque<Cell> open = new ArrayDeque<>(List.of(start));
            while (!open.isEmpty()) {
                Cell cell = open.pop();
                group.addAll(grid.cells().get(cell));
                for (int dx = -LINK; dx <= LINK; dx++) {
                    for (int dz = -LINK; dz <= LINK; dz++) {
                        Cell next = new Cell(cell.species(), cell.x() + dx, cell.z() + dz);
                        if (grid.cells().containsKey(next) && seen.add(next)) {
                            open.push(next);
                        }
                    }
                }
            }
            groups.add(group);
        }
        groups.sort(Comparator.comparingInt((List<HerdAnimal> group) -> group.size()).reversed());

        Set<Herd> taken = new LinkedHashSet<>();
        for (List<HerdAnimal> group : groups) {
            Map<Herd, Integer> votes = new HashMap<>();
            for (HerdAnimal animal : group) {
                if (animal.herd != null && !taken.contains(animal.herd)) {
                    votes.merge(animal.herd, 1, Integer::sum);
                }
            }
            Herd herd = votes.entrySet().stream()
                    .max(Comparator.<Map.Entry<Herd, Integer>>comparingInt(Map.Entry::getValue)
                            .thenComparing(vote -> -vote.getKey().id))
                    .map(Map.Entry::getKey)
                    .orElseGet(() -> new Herd(nextHerdId++, group.getFirst().species));
            taken.add(herd);
            group.forEach(animal -> animal.herd = herd);
        }
        herds = List.copyOf(taken);
    }

    private void measureHerds() {
        for (Herd herd : herds) {
            herd.size = 0;
            herd.leaders.clear();
            herd.young = 0;
            herd.youngX = herd.youngZ = 0;
            herd.huntable = false;
            herd.x = herd.y = herd.z = 0;
            herd.hunger = herd.thirst = herd.tiredness = 0;
        }
        for (HerdAnimal animal : animals) {
            Herd herd = animal.herd;
            if (herd == null) {
                continue;
            }
            herd.size++;
            if (animal.ownTrip != null) {
                herd.leaders.add(animal);
            }
            herd.huntable |= animal.mayBeHunted;
            if (animal.young) {
                herd.young++;
                herd.youngX += animal.x;
                herd.youngZ += animal.z;
            }
            herd.x += animal.x;
            herd.y += animal.y;
            herd.z += animal.z;
            herd.hunger += animal.needs.hunger();
            herd.thirst += animal.needs.thirst();
            herd.tiredness += animal.needs.tiredness();
        }
        for (Herd herd : herds) {
            if (herd.size > 0) {
                herd.x /= herd.size;
                herd.y /= herd.size;
                herd.z /= herd.size;
                herd.hunger /= herd.size;
                herd.thirst /= herd.size;
                herd.tiredness /= herd.size;
            }
            if (herd.young > 0) {
                herd.youngX /= herd.young;
                herd.youngZ /= herd.young;
            }
        }
    }
}
