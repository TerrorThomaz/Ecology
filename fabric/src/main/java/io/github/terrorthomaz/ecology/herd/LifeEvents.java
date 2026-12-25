package io.github.terrorthomaz.ecology.herd;

import io.github.terrorthomaz.ecology.core.herd.LifeEvent;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;

/** Lets births, hunger and recovery happen to the real animals. */
final class LifeEvents {
    private LifeEvents() {
    }

    static void carryOut(ServerLevel level, List<LifeEvent> events) {
        for (LifeEvent event : events) {
            Entity entity = level.getEntity(event.animal().id());
            if (!(entity instanceof AgeableMob mob) || !mob.isAlive()) {
                continue;
            }
            switch (event.kind()) {
                case BIRTH -> addYoung(level, mob, true);
                case ARRIVAL -> addYoung(level, mob, false);
                case DEPARTURE -> mob.discard();
                case HUNGER -> mob.hurtServer(level, level.damageSources().starve(), 1);
                case THIRST -> mob.hurtServer(level, level.damageSources().dryOut(), 1);
                case RECOVERY -> mob.heal(1);
            }
        }
    }

    private static void addYoung(ServerLevel level, AgeableMob parent, boolean baby) {
        AgeableMob young = parent.getBreedOffspring(level, parent);
        if (young != null) {
            young.setBaby(baby);
            young.snapTo(parent.getX(), parent.getY(), parent.getZ(), parent.getYRot(), 0);
            level.addFreshEntityWithPassengers(young);
        }
    }
}
