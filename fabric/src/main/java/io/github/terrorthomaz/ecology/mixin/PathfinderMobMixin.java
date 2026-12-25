package io.github.terrorthomaz.ecology.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.terrorthomaz.ecology.herd.TiedGoal;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft makes a leashed animal walk back to the other end all the time, so it could never graze around a post. */
@Mixin(PathfinderMob.class)
abstract class PathfinderMobMixin {
    @WrapWithCondition(method = "closeRangeLeashBehaviour", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/navigation/PathNavigation;moveTo(DDDD)Z"))
    private boolean ecology$staysOnlyWhenLed(PathNavigation navigation, double x, double y, double z, double speed) {
        return !TiedGoal.isFreeToGraze((PathfinderMob) (Object) this);
    }
}
