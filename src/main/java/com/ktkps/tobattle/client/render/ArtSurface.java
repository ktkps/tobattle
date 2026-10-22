package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import java.util.function.Consumer;

/** A reusable transparent surface with its own depth. Nested surfaces restore their caller's target and matrices. */
final class ArtSurface {
    private final int width,height;
    private TextureTarget target;
    ArtSurface(int width,int height){this.width=width;this.height=height;}
    void clear(){if(target!=null){target.destroyBuffers();target=null;}}
    int render(GuiGraphics parent,int logicalWidth,int logicalHeight,Consumer<GuiGraphics> paint){
        var mc=Minecraft.getInstance();parent.flush();
        int framebuffer=GlStateManager.getBoundFramebuffer();int[] viewport=new int[4];GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());var sorting=RenderSystem.getVertexSorting();
        var modelView=RenderSystem.getModelViewStack();
        try(var state=GuiRenderScope.state(parent)){
            modelView.pushMatrix();
            try{
                RenderSystem.disableScissor();RenderSystem.depthMask(true);
                if(target==null)target=new TextureTarget(width,height,true,Minecraft.ON_OSX);
                target.setClearColor(0,0,0,0);target.clear(Minecraft.ON_OSX);target.bindWrite(true);
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,logicalWidth,logicalHeight,0,-1024,1024),VertexSorting.ORTHOGRAPHIC_Z);
                modelView.identity();RenderSystem.applyModelViewMatrix();RenderSystem.enableDepthTest();RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShaderColor(1,1,1,1);
                var local=new GuiGraphics(mc,mc.renderBuffers().bufferSource());paint.accept(local);
                local.bufferSource().endBatch();
            }finally{
                try{mc.renderBuffers().bufferSource().endBatch();}
                finally{
                    modelView.popMatrix();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(projection,sorting);
                    GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,framebuffer);
                    RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
                }
            }
        }
        return target.getColorTextureId();
    }
}
