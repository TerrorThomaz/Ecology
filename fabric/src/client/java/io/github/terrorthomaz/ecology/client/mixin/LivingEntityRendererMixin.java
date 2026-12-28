package io.github.terrorthomaz.ecology.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.CowRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft shows a dead animal for one second only: red, half in the ground and beside the spot where players can
 * click it. A corpse that stays has to look better than that, and there is no event for it.
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    private static final float FALLEN = 20;
    /** Half the width of a cow's body, which is what it lies on. */
    private static final float HALF_BODY = 0.375F;

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void ecology$corpseIsNotRed(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo info) {
        if (state instanceof CowRenderState && state.deathTime > FALLEN) {
            state.hasRedOverlay = false;
        }
    }

    @Inject(method = "setupRotations", at = @At("TAIL"))
    private void ecology$corpseLiesOnTheGround(LivingEntityRenderState state, PoseStack pose, float bodyRot, float scale,
            CallbackInfo info) {
        if (state instanceof CowRenderState && state.deathTime > 0) {
            // The body has been turned on its side, so its own x now points up and its own y sideways.
            float fallen = Math.min(state.deathTime / FALLEN, 1);
            pose.translate(HALF_BODY * fallen, -state.boundingBoxHeight / 2 / scale * fallen, 0);
        }
    }
}
