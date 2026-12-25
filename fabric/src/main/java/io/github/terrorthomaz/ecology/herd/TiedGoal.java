package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.core.Species;
import io.github.terrorthomaz.ecology.core.herd.HerdAnimal;
import java.util.EnumSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.level.pathfinder.Path;

/** Lets an animal that is tied to a fence eat and drink what it can reach. It cannot follow its herd. */
public final class TiedGoal extends Goal {
    /** A little less than where a leash starts to pull. */
    private static final int LEASH = 5;
    private static final float WANTS_FOOD = 0.3F;
    private static final float WANTS_WATER = 0.4F;
    private static final int RETRY_TICKS = 100;

    private final PathfinderMob mob;
    private final HerdAnimal animal;
    private final Herds herds;
    private final LevelLand land;
    private final Goal eating;
    private int retryAt;
    /** The way to food or water, or null while it eats. */
    private Path path;

    TiedGoal(PathfinderMob mob, HerdAnimal animal, Herds herds, LevelLand land) {
        this.mob = mob;
        this.animal = animal;
        this.herds = herds;
        this.land = land;
        this.eating = HerdGoal.eating(mob, animal);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** Whether the ecology looks after this tied animal, instead of Minecraft keeping it at the post. */
    public static boolean isFreeToGraze(PathfinderMob mob) {
        return mob.getLeashHolder() instanceof LeashFenceKnotEntity && !mob.isVehicle()
                && Herds.isGrazer(mob) && EcologyMod.herds().find(mob) != null;
    }

    @Override
    public boolean canUse() {
        if (mob.tickCount < retryAt || !isFreeToGraze(mob)) {
            return false;
        }
        retryAt = mob.tickCount + RETRY_TICKS + mob.getRandom().nextInt(RETRY_TICKS);
        path = null;
        long started = System.nanoTime();
        try {
            if (animal.needs().thirst() > WANTS_WATER) {
                if (land.canDrink(animal)) {
                    animal.setNeeds(animal.needs().afterDrink());
                } else if (goTo(land::canDrinkAt)) {
                    return true;
                }
            }
            Species species = animal.species();
            return animal.needs().hunger() > WANTS_FOOD
                    && (land.isFood(species, mob.blockPosition()) || goTo(feet -> land.isFood(species, feet)));
        } finally {
            herds.charge(System.nanoTime() - started);
        }
    }

    /** Looks for a way to the closest good place that the leash allows. */
    private boolean goTo(Predicate<BlockPos> isGood) {
        BlockPos post = mob.getLeashHolder().blockPosition();
        BlockPos closest = null;
        for (BlockPos pos : BlockPos.betweenClosed(post.offset(-LEASH, -2, -LEASH), post.offset(LEASH, 2, LEASH))) {
            if (pos.distSqr(post) < LEASH * LEASH
                    && (closest == null || pos.distSqr(mob.blockPosition()) < closest.distSqr(mob.blockPosition()))
                    && land.isRoomToStand(pos) && isGood.test(pos)) {
                closest = pos.immutable();
            }
        }
        path = closest == null ? null : mob.getNavigation().createPath(closest, 0);
        if (path != null && !path.canReach()) {
            path = null;
        }
        return path != null;
    }

    @Override
    public void start() {
        if (path != null) {
            mob.getNavigation().moveTo(path, 1);
            // Eat or drink soon after it gets there.
            retryAt = mob.tickCount + RETRY_TICKS / 2;
        } else {
            eating.start();
        }
    }

    @Override
    public boolean canContinueToUse() {
        return path != null ? !mob.getNavigation().isDone() : eating.canContinueToUse();
    }

    @Override
    public void tick() {
        if (path == null) {
            eating.tick();
        }
    }

    @Override
    public void stop() {
        if (path != null) {
            mob.getNavigation().stop();
            return;
        }
        // Only a meal that was not interrupted counts.
        if (!eating.canContinueToUse()) {
            herds.finishedMeal(mob, animal);
            retryAt = mob.tickCount + RETRY_TICKS;
        }
        eating.stop();
    }
}
