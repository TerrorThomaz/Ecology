package io.github.terrorthomaz.ecology.mixin;

import io.github.terrorthomaz.ecology.villager.PaidChests;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft calls this only for a golem that a player has just built. The Fabric events cannot tell it from a saved one. */
@Mixin(CopperGolem.class)
abstract class CopperGolemMixin {
    @Inject(method = "spawn", at = @At("TAIL"))
    private void ecology$findsAWorkplace(CallbackInfo info) {
        PaidChests.whenBuilt((CopperGolem) (Object) this);
    }
}
