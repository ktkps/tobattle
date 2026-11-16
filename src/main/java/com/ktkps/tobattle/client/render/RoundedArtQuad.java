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
        var points=CardStockGeometry.outline(w,h,r);
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder mesh = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < points.size(); i++) {
            var a=points.get(i);var b=points.get((i+1)%points.size());
            vertex(mesh,pose,x+w/2,y+h/2,x,y,w,h,u0,v0,u1,v1);
            vertex(mesh,pose,x+b.x(),y+b.y(),x,y,w,h,u0,v0,u1,v1);
            vertex(mesh,pose,x+a.x(),y+a.y(),x,y,w,h,u0,v0,u1,v1);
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
