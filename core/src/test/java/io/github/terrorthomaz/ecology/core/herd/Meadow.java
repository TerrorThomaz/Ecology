package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/** A flat test world without Minecraft: endless grass, one round lake, and a day and night. */
class Meadow implements Land {
    static final int DAY = 24_000;
    /** Roughly how far a walking sheep gets in one tick. */
    private static final double STEP = 0.1;

    final Spot lake;
    final double lakeRadius = 6;
    final HerdWorld world;
    final HerdScheduler scheduler = new HerdScheduler(Long.MAX_VALUE / 2, () -> 0);
    final List<HerdAnimal> sheep = new ArrayList<>();
    /** Half the side of a fenced field around 0, 0. */
    double fence = Double.POSITIVE_INFINITY;
    /** Whether herds see the fence when they look for a way, or only bump into it. */
    boolean fenceIsVisible = true;
    long now = 1;
    int drinks;

    Meadow(Spot lake) {
        this(lake, new KnownWaters(List.of()));
    }

    Meadow(Spot lake, KnownWaters waters) {
        this.lake = lake;
        this.world = new HerdWorld(this, true, 1, null, waters);
    }

    HerdAnimal addSheep(double x, double z) {
        return add(Species.SHEEP, x, z);
    }

    HerdAnimal add(Species species, double x, double z) {
        HerdAnimal animal = new HerdAnimal(sheep.size(), species, Needs.START, x, 64, z);
        sheep.add(animal);
        world.add(animal, now);
        return animal;
    }

    void run(int ticks) {
        int[] started = new int[sheep.size()];
        double[][] at = new double[sheep.size()][];
        for (int i = 0; i < at.length; i++) {
            at[i] = new double[] {sheep.get(i).x, sheep.get(i).z};
            started[i] = -1;
        }
        for (int t = 0; t < ticks; t++, now++) {
            for (int i = 0; i < at.length; i++) {
                HerdAnimal animal = sheep.get(i);
                Order order = animal.order();
                if (order.kind() == Order.Kind.WALK) {
                    double dx = order.x() - at[i][0];
                    double dz = order.z() - at[i][1];
                    double left = Math.hypot(dx, dz);
                    double nx = at[i][0] + dx * Math.min(1, STEP * order.speed() / Math.max(left, 1.0E-6));
                    double nz = at[i][1] + dz * Math.min(1, STEP * order.speed() / Math.max(left, 1.0E-6));
                    boolean inLake = lake != null && lake.distanceTo(nx, nz) < lakeRadius;
                    if (!inLake && Math.abs(nx) < fence && Math.abs(nz) < fence) {
                        at[i][0] = nx;
                        at[i][1] = nz;
                    }
                } else if (order.kind() == Order.Kind.EAT && started[i] != animal.orderNumber()) {
                    started[i] = animal.orderNumber();
                    animal.finishedMeal();
                }
            }
            if (now % HerdWorld.REFRESH_TICKS == 0) {
                for (int i = 0; i < at.length; i++) {
                    sheep.get(i).moveTo(at[i][0], 64, at[i][1], 0);
                }
                world.refresh(now);
            }
            scheduler.tick(List.of(world), now, 0);
        }
    }

    @Override
    public boolean isNight() {
        return now % DAY > 13_000;
    }

    @Override
    public Optional<Spot> findWater(double x, double y, double z, List<Spot> avoid, RandomGenerator random) {
        return Optional.ofNullable(lake).filter(spot -> spot.distanceTo(x, z) < 64
                && avoid.stream().noneMatch(place -> place.distanceTo(spot.x(), spot.z()) < 24));
    }

    @Override
    public Optional<Spot> findPasture(Species species, double x, double z, RandomGenerator random) {
        double angle = random.nextDouble(2 * Math.PI);
        // Stay around the lake, as a real herd does because of water.
        return Optional.of(new Spot(x * 0.7 + 18 * Math.cos(angle), z * 0.7 + 18 * Math.sin(angle)));
    }

    @Override
    public double pasture(Species species, double x, double z, RandomGenerator random) {
        return 1;
    }

    @Override
    public boolean canDrink(HerdAnimal animal) {
        boolean drinks = lake != null && lake.distanceTo(animal.x, animal.z) < lakeRadius + 2.5;
        if (drinks && animal.needs.thirst() > 0.1F) {
            this.drinks++;
        }
        return drinks;
    }

    @Override
    public boolean canEat(HerdAnimal animal) {
        return true;
    }

    @Override
    public double height(int x, int z) {
        return !fenceIsVisible || Math.abs(x) < fence && Math.abs(z) < fence ? isWater(x, z) ? 63.5 : 64 : Double.NaN;
    }

    @Override
    public boolean isWater(int x, int z) {
        return lake != null && lake.distanceTo(x + 0.5, z + 0.5) < lakeRadius;
    }
}
