package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import java.util.function.Consumer;

/** Reusable transparent surface with optional depth. Nested surfaces restore the caller's target and matrices. */
final class ArtSurface {
    private final int width,height;
    private final boolean depth;
    private TextureTarget target;
    ArtSurface(int width,int height){this(width,height,true);}
    ArtSurface(int width,int height,boolean depth){this.width=width;this.height=height;this.depth=depth;}
    /** Eviction may happen inside another surface; Minecraft's destroyBuffers unbinds its caller too. */
    void clear(){
        if(target==null)return;
        var disposed=target;target=null;
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int active=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int framebuffer=disposed.frameBufferId,color=disposed.getColorTextureId(),depthTexture=disposed.getDepthTextureId();
        try{disposed.destroyBuffers();}
        finally{
            // A binding to the deleted resource itself cannot be restored.
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read==framebuffer?0:read);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw==framebuffer?0:draw);
            RenderSystem.activeTexture(active);
            GlStateManager._bindTexture(texture==color || texture==depthTexture?0:texture);
        }
    }
    int texture(){if(target==null)throw new IllegalStateException("Artwork has not been captured");return target.getColorTextureId();}
    /** Smooth sampling for the cached colour artwork. */
    void filterLinear(){
        if(target==null)return;
        int texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try{target.setFilterMode(GL11.GL_LINEAR);}finally{GlStateManager._bindTexture(texture);}
    }
    /** Physical card items are sampled in perspective after capture; keep their print stable at a distance. */
    void filterForMinification(){
        if(target==null)return;
        int texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try{GlStateManager._bindTexture(target.getColorTextureId());
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
        }finally{GlStateManager._bindTexture(texture);}
    }
    int render(GuiGraphics parent,int logicalWidth,int logicalHeight,Consumer<GuiGraphics> paint){
        long started=System.nanoTime(),nestedStart=CardRenderMetrics.captureCpu();
        var mc=Minecraft.getInstance();parent.flush();
        int drawFramebuffer=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),readFramebuffer=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);int[] viewport=new int[4];GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());var sorting=RenderSystem.getVertexSorting();
        var modelView=RenderSystem.getModelViewStack();
        try(var resolution=CardCaptureResolution.target(width/(float)logicalWidth);var state=GuiRenderScope.state(parent);var clip=GuiRenderScope.unclipped()){
            modelView.pushMatrix();
            try{
                RenderSystem.disableScissor();RenderSystem.depthMask(true);
                if(target==null)target=new TextureTarget(width,height,depth,Minecraft.ON_OSX);
                target.setClearColor(0,0,0,0);target.clear(Minecraft.ON_OSX);target.bindWrite(true);
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,logicalWidth,logicalHeight,0,-1024,1024),VertexSorting.ORTHOGRAPHIC_Z);
                modelView.identity();RenderSystem.applyModelViewMatrix();
                if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShaderColor(1,1,1,1);
                var local=new GuiGraphics(mc,mc.renderBuffers().bufferSource());paint.accept(local);
                local.bufferSource().endBatch();
            }finally{
                try{mc.renderBuffers().bufferSource().endBatch();}
                finally{
                    modelView.popMatrix();RenderSystem.applyModelViewMatrix();RenderSystem.setProjectionMatrix(projection,sorting);
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,readFramebuffer);
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,drawFramebuffer);
                    RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
                }
            }
        }
        CardRenderMetrics.capture(width,height,System.nanoTime()-started,nestedStart);
        return target.getColorTextureId();
    }
}
