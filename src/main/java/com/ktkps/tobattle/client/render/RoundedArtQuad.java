package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Clips a texture itself to the rounded silhouette; no opaque corner paint or framebuffer stencil. */
final class RoundedArtQuad {
    private RoundedArtQuad() {}
    static void draw(GuiGraphics g, int texture, float x, float y, float w, float h, float radius,
                     float u0, float v0, float u1, float v1) {
        if(w<=0 || h<=0)return;
        try(var state=GuiRenderScope.state(g)){
        g.flush();
        state.enableCapturedBlend();
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture);
        float r = Math.clamp(radius, 0, Math.min(w, h) / 2);
        // Four arcs follow the rounded artwork contour beneath the card's overlay rim.
        float[] px = new float[36], py = new float[36];
        for (int corner = 0; corner < 4; corner++) {
            float cx = corner < 2 ? x + w - r : x + r;
            float cy = corner == 0 || corner == 3 ? y + r : y + h - r;
            for (int step = 0; step <= 8; step++) {
                double a = Math.toRadians(-90 + corner * 90 + step * 90f / 8);
                int i = corner * 9 + step;
                px[i] = cx + (float)Math.cos(a) * r; py[i] = cy + (float)Math.sin(a) * r;
            }
        }
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder mesh = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < px.length; i++) {
            int next = (i + 1) % px.length;
            vertex(mesh, pose, x + w / 2, y + h / 2, x, y, w, h, u0, v0, u1, v1);
            vertex(mesh, pose, px[next], py[next], x, y, w, h, u0, v0, u1, v1);
            vertex(mesh, pose, px[i], py[i], x, y, w, h, u0, v0, u1, v1);
        }
        BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private static void vertex(BufferBuilder mesh, Matrix4f pose, float px, float py, float x, float y, float w, float h,
                               float u0, float v0, float u1, float v1) {
        mesh.addVertex(pose, px, py, 0).setUv(u0 + (u1 - u0) * (px - x) / w, v0 + (v1 - v0) * (py - y) / h)
                .setColor(255, 255, 255, 255);
    }
}
