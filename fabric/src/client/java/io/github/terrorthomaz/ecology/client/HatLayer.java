package io.github.terrorthomaz.ecology.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.terrorthomaz.ecology.EcologyMod;
import io.github.terrorthomaz.ecology.villager.Helper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.animal.golem.CopperGolemModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.CopperGolemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Draws the hat of its villager on a golem that helps one, from the same picture. */
public final class HatLayer extends RenderLayer<CopperGolemRenderState, CopperGolemModel> {
    private static final ModelLayerLocation HAT = new ModelLayerLocation(
            Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID, "golem_hat"), "main");
    private static final RenderStateDataKey<Identifier> PICTURE = RenderStateDataKey.create(() -> "ecology hat");
    private static final int WHITE = -1;

    private static final class HatModel extends EntityModel<CopperGolemRenderState> {
        HatModel(ModelPart root) {
            super(root);
        }
    }

    private final HatModel hat;

    private HatLayer(RenderLayerParent<CopperGolemRenderState, CopperGolemModel> renderer, ModelPart hat) {
        super(renderer);
        this.hat = new HatModel(hat);
    }

    static void register() {
        ModelLayerRegistry.registerModelLayer(HAT, HatLayer::shape);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof CopperGolemRenderer golems) {
                layers.register(new HatLayer(golems, context.bakeLayer(HAT)));
            }
        });
    }

    /** Called for every golem that is drawn. Ordinary ones have no hat. */
    public static void remember(CopperGolem golem, CopperGolemRenderState state) {
        Helper helper = Helper.of(golem);
        state.setData(PICTURE, helper == null ? null : Identifier.fromNamespaceAndPath(EcologyMod.MOD_ID,
                "textures/entity/villager/profession/" + helper.job() + ".png"));
    }

    /** The hat and brim as villagers have them, so that the pictures fit. */
    private static LayerDefinition shape() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0)
                .addBox(-4, -10, -4, 8, 10, 8, new CubeDeformation(0.51F)), PartPose.ZERO)
                .addOrReplaceChild("brim", CubeListBuilder.create().texOffs(30, 47)
                        .addBox(-8, -8, -6, 16, 16, 1), PartPose.rotation((float) (-Math.PI / 2), 0, 0));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, CopperGolemRenderState state, float yRot, float xRot) {
        Identifier picture = state.getData(PICTURE);
        if (picture == null) {
            return;
        }
        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        getParentModel().translateToHead(pose);
        // A golem's head is longer from front to back than a villager's.
        pose.scale(1, 1, 1.2F);
        coloredCutoutModelCopyLayerRender(hat, picture, pose, collector, light, state, WHITE, 1);
        pose.popPose();
    }
}
