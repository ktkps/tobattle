package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.client.render.GuiRenderScope;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Isolated low-resolution model pass. Reprojection writes captured depth into the original scene. */
public final class BoosterPixelRenderer {
    private static ShaderInstance shader;
    private static TextureTarget target,sharpTarget;
    private static boolean coarse;
    public static boolean coarse(){return coarse;}
    public static boolean capturing(){return capturing;}
    private static boolean capturing;
    private BoosterPixelRenderer(){}
    public static void register(RegisterShadersEvent event){
        clear();shader=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),ResourceLocation.fromNamespaceAndPath("tobattle","booster_pixel"),DefaultVertexFormat.POSITION_TEX),loaded->shader=loaded);}
        catch(java.io.IOException error){throw new IllegalStateException("Cannot load booster pixel compositor",error);}
    }
    public static void clear(){
        if(sharpTarget!=null){var saved=target;target=sharpTarget;sharpTarget=null;clear();target=saved;}
        if(target==null)return;var old=target;target=null;
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int framebuffer=old.frameBufferId,texture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D),color=old.getColorTextureId(),depth=old.getDepthTextureId();
        try{old.destroyBuffers();}finally{
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw==framebuffer?0:draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read==framebuffer?0:read);
            GlStateManager._bindTexture(texture==color||texture==depth?0:texture);
        }
    }
    public static void render(PoseStack pose,MultiBufferSource buffers,boolean opening,boolean inventory,Runnable paint){
        // Nested item artwork is already inside the owner's capture; never reuse its render target.
        if(capturing){paint.run();return;}
        if(shader==null)throw new IllegalStateException("Booster pixel shader is not registered");
        var mc=Minecraft.getInstance();var graphics=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
        if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();
        int[] viewport=new int[4];GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        
        var projection=new Matrix4f(RenderSystem.getProjectionMatrix());var sorting=RenderSystem.getVertexSorting();
        var clip=new Matrix4f(projection).mul(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        float step=BoosterPixelGrid.step(clip,viewport[2],viewport[3]);
        var grid=BoosterPixelGrid.bounds(clip,viewport[2],viewport[3],step,opening);if(grid.width()==0||grid.height()==0)return;
        var visible=grid.visible(viewport[2],viewport[3]);if(visible.width()==0||visible.height()==0)return;
        int limit=Math.min(4096,RenderSystem.maxSupportedTextureSize());
        int columns=Math.clamp(grid.columns(),1,Math.min(limit,viewport[2])),rows=Math.clamp(grid.rows(),1,Math.min(limit,viewport[3]));
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        boolean scissor=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);int[] box=new int[4];GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX,box);
        try(var state=GuiRenderScope.state(graphics)){
            int w=Math.min(limit,((columns+63)/64)*64),h=Math.min(limit,((rows+63)/64)*64);
            if(target!=null&&(target.width<w||target.height<h)){w=Math.max(w,target.width);h=Math.max(h,target.height);clear();}
            if(target==null){target=new TextureTarget(w,h,true,Minecraft.ON_OSX);target.setFilterMode(GL11.GL_NEAREST);}
            int sharpW=Math.clamp((int)Math.ceil(visible.width()),1,limit),sharpH=Math.clamp((int)Math.ceil(visible.height()),1,limit);
            if(sharpTarget==null||sharpTarget.width<sharpW||sharpTarget.height<sharpH){
                if(sharpTarget!=null)sharpTarget.destroyBuffers();
                sharpTarget=new TextureTarget(sharpW,sharpH,true,Minecraft.ON_OSX);sharpTarget.setFilterMode(GL11.GL_NEAREST);
            }
            try{
                coarse=true;
                RenderSystem.disableScissor();RenderSystem.depthMask(true);target.setClearColor(0,0,0,0);target.clear(Minecraft.ON_OSX);target.bindWrite(false);
                RenderSystem.viewport(0,0,columns,rows);RenderSystem.setProjectionMatrix(grid.projection(projection,viewport[2],viewport[3]),sorting);
                capturing=true;paint.run();
                if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();
                coarse=false;sharpTarget.setClearColor(0,0,0,0);sharpTarget.clear(Minecraft.ON_OSX);sharpTarget.bindWrite(false);
                RenderSystem.viewport(0,0,sharpW,sharpH);RenderSystem.setProjectionMatrix(visible.projection(projection,viewport[2],viewport[3]),sorting);paint.run();
                if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();
            }finally{
                try{if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();}finally{
                    capturing=false;coarse=false;RenderSystem.setProjectionMatrix(projection,sorting);
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
                    RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
                    if(scissor)RenderSystem.enableScissor(box[0],box[1],box[2],box[3]);else RenderSystem.disableScissor();
                }
            }
            RenderSystem.enableDepthTest();RenderSystem.depthFunc(GL11.GL_LEQUAL);RenderSystem.depthMask(true);RenderSystem.disableCull();RenderSystem.disableBlend();RenderSystem.setShaderColor(1,1,1,1);
            var program=shader;RenderSystem.setShader(()->program);RenderSystem.setShaderTexture(0,target.getColorTextureId());RenderSystem.setShaderTexture(1,target.getDepthTextureId());
            program.safeGetUniform("PrintGrid").set(grid.width()/step*3f,grid.height()/step*3f);
            program.setSampler("SharpSampler",sharpTarget.getColorTextureId());program.safeGetUniform("SharpUvScale").set(grid.width()/visible.width()*sharpW/sharpTarget.width,grid.height()/visible.height()*sharpH/sharpTarget.height);
            program.safeGetUniform("SharpUvOffset").set((grid.x()-visible.x())/visible.width()*sharpW/sharpTarget.width,(grid.y()-visible.y())/visible.height()*sharpH/sharpTarget.height);
            program.setSampler("DepthSampler",target.getDepthTextureId());program.safeGetUniform("UvScale").set(columns/(float)target.width,rows/(float)target.height);
            float left=grid.x()*2f/viewport[2]-1,right=(grid.x()+grid.width())*2f/viewport[2]-1,bottom=grid.y()*2f/viewport[3]-1,top=(grid.y()+grid.height())*2f/viewport[3]-1;
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            mesh.addVertex(left,bottom,0).setUv(0,0);mesh.addVertex(right,bottom,0).setUv(1,0);mesh.addVertex(right,top,0).setUv(1,1);mesh.addVertex(left,top,0).setUv(0,1);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
}
