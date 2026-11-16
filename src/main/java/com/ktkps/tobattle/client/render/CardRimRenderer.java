package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** A thin rounded rim over the baked face, without tinting artwork or text. */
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
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
            g.pose().translate(0,0,48);Matrix4f matrix=g.pose().last().pose();
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            for(int i=0;i<36;i++){
                int next=(i+1)%36;
                float[] a=point(i,inset,8-inset),b=point(next,inset,8-inset),
                        c=point(i,inset+thickness,8-inset-thickness),d=point(next,inset+thickness,8-inset-thickness);
                vertex(mesh,matrix,a,color);vertex(mesh,matrix,b,color);vertex(mesh,matrix,c,color);
                vertex(mesh,matrix,c,color);vertex(mesh,matrix,b,color);vertex(mesh,matrix,d,color);
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private static float[] point(int index,float inset,float radius){
        int corner=index/9,step=index%9;
        float cx=corner<2?144-inset-radius:inset+radius,cy=corner==0 || corner==3?inset+radius:200-inset-radius;
        double angle=Math.toRadians(-90+corner*90+step*90f/8);
        return new float[]{cx+(float)Math.cos(angle)*radius,cy+(float)Math.sin(angle)*radius};
    }
    private static void vertex(BufferBuilder mesh,Matrix4f pose,float[] point,int color){
        mesh.addVertex(pose,point[0],point[1],0).setColor(color);
    }
}
