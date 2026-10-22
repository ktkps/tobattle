package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** A model owns its depth buffer; the card receives only a flat transparent art quad. */
public final class CreaturePortraitRenderer {
    private static TextureTarget target;
    private CreaturePortraitRenderer() {}
    public static void clear() { if (target != null) { target.destroyBuffers(); target = null; } }

    public static void render(GuiGraphics output, LivingEntity entity, int x, int y, int w, int h, float radius) {
        if (entity == null || w <= 0 || h <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        output.flush();
        int framebuffer = GlStateManager.getBoundFramebuffer();
        int[] viewport = new int[4], scissor = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
        boolean scissored = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        float[] color = RenderSystem.getShaderColor().clone();
        Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewStack();
        float body = entity.yBodyRot, oldBody = entity.yBodyRotO, head = entity.yHeadRot, oldHead = entity.yHeadRotO;
        float oldYaw = entity.yRotO, oldPitch = entity.xRotO;
        float yaw = entity.getYRot(), pitch = entity.getXRot();
        var dispatcher = mc.getEntityRenderDispatcher();

        modelView.pushMatrix();
        try {
            RenderSystem.disableScissor();
            if (target == null) target = new TextureTarget(528, 360, true, Minecraft.ON_OSX);
            RenderSystem.depthMask(true);
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h, 0, -1024, 1024), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.identity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            float angle = 225;
            float tilt = -15;
            entity.yBodyRot = entity.yBodyRotO = entity.yHeadRot = entity.yHeadRotO = angle;
            entity.yRotO = angle; entity.xRotO = 0;
            entity.setYRot(angle); entity.setXRot(0);
            float bw = Math.max(0.2f, entity.getBbWidth());
            float bh = Math.max(0.2f, entity.getBbHeight());
            float bd = bw * 1.8f;
            double a = Math.toRadians(angle), t = Math.toRadians(tilt);
            float spanX = (float)(Math.abs(Math.cos(a)) * bw + Math.abs(Math.sin(a)) * bd);
            float spanZ = (float)(Math.abs(Math.sin(a)) * bw + Math.abs(Math.cos(a)) * bd);
            float spanY = (float)(Math.cos(t) * bh + Math.abs(Math.sin(t)) * spanZ);
            float scale = Math.min(w * 0.78f / spanX, h * 0.78f / spanY);
            GuiGraphics art = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            art.pose().translate(w * 0.5f, h * 0.5f, 0);
            art.pose().scale(scale, -scale, -scale);
            art.pose().mulPose(new org.joml.Quaternionf().rotateX((float)t));
            art.pose().translate(0, -bh / 2, 0);
            Lighting.setupForEntityInInventory();
            dispatcher.setRenderShadow(false);
            RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0, 0, 0, angle, 1, art.pose(), art.bufferSource(), 15728880));
            // GuiGraphics.flush disables depth while drawing, unsuitable for a 3D portrait.
            art.bufferSource().endBatch();
        } finally {
            mc.renderBuffers().bufferSource().endBatch();
            entity.yBodyRot = body; entity.yBodyRotO = oldBody; entity.yHeadRot = head; entity.yHeadRotO = oldHead;
            entity.yRotO = oldYaw; entity.xRotO = oldPitch;
            entity.setYRot(yaw); entity.setXRot(pitch);
            dispatcher.setRenderShadow(true);
            modelView.popMatrix(); RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (scissored) RenderSystem.enableScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            else RenderSystem.disableScissor();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(depthMask);
            Lighting.setupForFlatItems();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        }
        RenderSystem.enableBlend();
        // The offscreen target contains premultiplied RGB after entity blending.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShaderColor(color[0] * color[3], color[1] * color[3], color[2] * color[3], color[3]);
        output.pose().pushPose(); output.pose().translate(0, 0, 1);
        try {
            RoundedArtQuad.draw(output, target.getColorTextureId(), x, y, w, h, radius, 0, 1, 1, 0);
        } finally {
            output.pose().popPose();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        }
    }
}
