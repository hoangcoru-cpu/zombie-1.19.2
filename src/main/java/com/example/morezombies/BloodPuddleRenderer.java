package com.example.morezombies;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Matrix3f;
import com.mojang.math.Matrix4f;
import com.mojang.math.Vector3f;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public class BloodPuddleRenderer extends EntityRenderer<BloodPuddle> {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation("morezombies", "textures/entity/blood.png");

    public BloodPuddleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(BloodPuddle puddle, float yaw, float partial, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, 0.01, 0);
        pose.mulPose(Vector3f.YP.rotationDegrees((puddle.getId() % 4) * 90));
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float h = 0.8F;
        vertex(vc, m, n, -h, -h, 0, 0, light);
        vertex(vc, m, n, -h, h, 0, 1, light);
        vertex(vc, m, n, h, h, 1, 1, light);
        vertex(vc, m, n, h, -h, 1, 0, light);
        pose.popPose();
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f n,
                               float x, float z, float u, float v, int light) {
        vc.vertex(m, x, 0, z).color(255, 255, 255, 230).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(n, 0, 1, 0).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(BloodPuddle puddle) {
        return TEXTURE;
    }
}
