package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Stepped print rim sharing the same silhouette as the physical card stock. */
final class CardRimRenderer {
    static final int PRINT_EDGE=0xFFD6DFDC;
    private CardRimRenderer(){}
    static void frame(GuiGraphics g,CardComposition.Layout layout){
        draw(g,0xFF080E15,0,1);
        draw(g,PRINT_EDGE,1,2);
        draw(g,layout==CardComposition.Layout.COLLECTIBLE?0xFF687571:0xFF38434B,3,1);
    }
    static void render(GuiGraphics g,int color){
        draw(g,color,1,2);
    }
    private static void draw(GuiGraphics g,int color,float inset,float thickness){
        if(color==0)return;
        try(var state=CardRenderPass.begin(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
            g.pose().translate(0,0,48);Matrix4f matrix=g.pose().last().pose();
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            var outer=CardStockGeometry.outline(144-inset*2,200-inset*2,8);
            var inner=CardStockGeometry.outline(144-(inset+thickness)*2,200-(inset+thickness)*2,8);
            for(int i=0;i<outer.size();i++){
                int next=(i+1)%outer.size();
                float[] a=point(outer.get(i),inset),b=point(outer.get(next),inset),
                        c=point(inner.get(i),inset+thickness),d=point(inner.get(next),inset+thickness);
                vertex(mesh,matrix,a,color);vertex(mesh,matrix,b,color);vertex(mesh,matrix,c,color);
                vertex(mesh,matrix,c,color);vertex(mesh,matrix,b,color);vertex(mesh,matrix,d,color);
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private static float[] point(CardStockGeometry.Point point,float inset){return new float[]{point.x()+inset,point.y()+inset};}
    private static void vertex(BufferBuilder mesh,Matrix4f pose,float[] point,int color){
        mesh.addVertex(pose,point[0],point[1],0).setColor(color);
    }
}
