package io.github.terrorthomaz.ecology.core.herd;

import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.Populations.RegionKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.random.RandomGenerator;

/** Birth, hunger that hurts, and recovery. Wild animals only, except that anyone can recover. */
final class LifeCycle {
    /** An animal at its limit loses one health point per this many ticks, so a sheep lasts a day. */
    static final int HURTS_EVERY = 3_000;
    private static final int RECOVERS_EVERY = 3_000;
    private static final float WELL_FED = 0.5F;
    /** Changes that happened while nobody was there are only made out of sight. */
    private static final double OUT_OF_SIGHT = 48;
    /** Looking for a fence is slow, so the result is kept longer for counting than for hurting. */
    private static final int OWNER_MEMORY = 6_000;
    private static final int FRESH = 600;

    private final Populations populations;
    private final boolean ownedNeverStarve;
    private final HerdPlanner planner;
    private final RandomGenerator random;
    private List<LifeEvent> events = new ArrayList<>();

    LifeCycle(Populations populations, boolean ownedNeverStarve, HerdPlanner planner, RandomGenerator random) {
        this.populations = populations;
        this.ownedNeverStarve = ownedNeverStarve;
        this.planner = planner;
        this.random = random;
    }

    void refresh(Collection<HerdAnimal> animals) {
        populations.refresh(animals);
    }

    /** The animal is gone for good. One that is only unloaded still counts. */
    void died(HerdAnimal animal) {
        populations.move(animal, null);
    }

    List<LifeEvent> takeEvents() {
        List<LifeEvent> taken = events;
        events = new ArrayList<>();
        return taken;
    }

    void live(HerdAnimal animal, long elapsed, long now) {
        boolean owned = isOwned(animal, now, OWNER_MEMORY);
        populations.move(animal, owned ? null : RegionKey.at(animal.x, animal.z));
        feelNeeds(animal, elapsed, now);
        if (owned) {
            return;
        }
        if (animal.playerDistance > OUT_OF_SIGHT) {
            int change = populations.settleOne(animal.species, animal.region, !animal.young);
            if (change != 0) {
                tell(change > 0 ? LifeEvent.Kind.ARRIVAL : LifeEvent.Kind.DEPARTURE, animal);
                return;
            }
        }
        breed(animal, now);
    }

    private boolean isOwned(HerdAnimal animal, long now, int memory) {
        // Nobody keeps wild wolves, so one that cannot get away is trapped, not fenced in.
        return animal.marked || !animal.species.isPredator() && planner.isEnclosed(animal, now, memory);
    }

    private void feelNeeds(HerdAnimal animal, long elapsed, long now) {
        Needs needs = animal.needs;
        if (needs.hunger() >= 1 || needs.thirst() >= 1) {
            animal.recovering = 0;
            animal.suffering += elapsed;
            if (animal.suffering >= HURTS_EVERY) {
                animal.suffering = 0;
                if (!ownedNeverStarve || !isOwned(animal, now, FRESH)) {
                    tell(needs.thirst() >= 1 ? LifeEvent.Kind.THIRST : LifeEvent.Kind.HUNGER, animal);
                }
            }
            return;
        }
        animal.suffering = 0;
        if (needs.hunger() < WELL_FED && needs.thirst() < WELL_FED) {
            animal.recovering += elapsed;
            if (animal.recovering >= RECOVERS_EVERY) {
                animal.recovering = 0;
                tell(LifeEvent.Kind.RECOVERY, animal);
            }
        }
    }

    private void breed(HerdAnimal animal, long now) {
        Species species = animal.species;
        double wait = Habits.of(species).daysBetweenYoung() * Populations.DAY;
        if (animal.noYoungUntil == 0) {
            // A new animal can be anywhere in its cycle, or all would have young at the same moment.
            animal.noYoungUntil = populations.time() + 1 + (long) random.nextDouble(wait);
        }
        boolean hasMate = animal.herd.size - animal.herd.young >= 2;
        if (animal.young || !hasMate || populations.time() < animal.noYoungUntil || animal.isAfraid(now)
                || animal.needs.hunger() > WELL_FED || animal.needs.thirst() > 0.7F) {
            return;
        }
        // A full region leaves less for each animal, so fewer young are born.
        if (random.nextDouble() < populations.room(species, animal.region)) {
            animal.noYoungUntil = populations.time() + (long) (wait * random.nextDouble(0.8, 1.2));
            tell(LifeEvent.Kind.BIRTH, animal);
        } else {
            animal.noYoungUntil = populations.time() + (long) (wait / 2);
        }
    }

    private void tell(LifeEvent.Kind kind, HerdAnimal animal) {
        events.add(new LifeEvent(kind, animal));
    }
}
