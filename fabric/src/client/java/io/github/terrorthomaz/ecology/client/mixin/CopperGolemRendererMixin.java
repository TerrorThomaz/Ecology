package io.github.terrorthomaz.ecology.client.mixin;

import io.github.terrorthomaz.ecology.client.HatLayer;
import net.minecraft.client.renderer.entity.CopperGolemRenderer;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft draws from a copy of what it needs to know about a golem, and there is no event to add the hat to that. */
@Mixin(CopperGolemRenderer.class)
abstract class CopperGolemRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/golem/CopperGolem;"
            + "Lnet/minecraft/client/renderer/entity/state/CopperGolemRenderState;F)V", at = @At("TAIL"))
    private void ecology$seesTheHat(CopperGolem golem, CopperGolemRenderState state, float partialTicks, CallbackInfo info) {
        HatLayer.remember(golem, state);
    }
}
