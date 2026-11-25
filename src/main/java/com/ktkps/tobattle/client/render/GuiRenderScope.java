package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;

/** Explicit GUI state boundary. Pose and clipping scopes also unwind when drawing throws. */
public final class GuiRenderScope implements AutoCloseable {
    public record ClipBounds(float left,float top,float right,float bottom){}
    private static ClipBounds clipBounds;
    static ClipBounds clipBounds(){return clipBounds;}
    static Unclipped unclipped(){return new Unclipped();}
    static final class Unclipped implements AutoCloseable {
        private final ClipBounds previous=clipBounds;
        Unclipped(){clipBounds=null;}
        public void close(){clipBounds=previous;}
    }
    private final Runnable flush;
    private final CardRenderPass.Suspension pass;
    private final boolean blend,depth,cull,depthMask,scissored;
    private final int sourceRgb,destinationRgb,sourceAlpha,destinationAlpha,depthFunction,activeTexture;
    private final int[] scissor=new int[4],textures=new int[3],boundTextures=new int[3];
    private final float[] color;
    private final ShaderInstance shader;
    private final org.joml.Matrix4f textureMatrix;
    private final org.joml.Vector3f light0,light1;
    GuiRenderScope(Runnable flush) {
        this.flush=flush;pass=CardRenderPass.suspend();
        CardRenderMetrics.scope();
        blend=GL11.glIsEnabled(GL11.GL_BLEND);depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST);cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        depthMask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);scissored=GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        sourceRgb=GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);destinationRgb=GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        sourceAlpha=GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);destinationAlpha=GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        depthFunction=GL11.glGetInteger(GL11.GL_DEPTH_FUNC);activeTexture=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX,scissor);color=RenderSystem.getShaderColor().clone();shader=RenderSystem.getShader();
        textureMatrix=new org.joml.Matrix4f(RenderSystem.getTextureMatrix());
        light0=RenderSystem.shaderLightDirections[0]==null?null:new org.joml.Vector3f(RenderSystem.shaderLightDirections[0]);
        light1=RenderSystem.shaderLightDirections[1]==null?null:new org.joml.Vector3f(RenderSystem.shaderLightDirections[1]);
        for(int i=0;i<textures.length;i++){
            textures[i]=RenderSystem.getShaderTexture(i);RenderSystem.activeTexture(GL13.GL_TEXTURE0+i);
            boundTextures[i]=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        RenderSystem.activeTexture(activeTexture);flush.run();
    }
    public static GuiRenderScope state(GuiGraphics graphics){return new GuiRenderScope(graphics::flush);}
    public static Pose pose(GuiGraphics graphics){return new Pose(graphics);}
    public static Clip clipLocal(GuiGraphics graphics,int x,int y,int width,int height){return new Clip(graphics,x,y,width,height);}
    /** GUI batch flushes can clear blending; direct meshes still need the caller's alpha convention. */
    public void enableCapturedBlend(){
        RenderSystem.enableBlend();GlStateManager._blendFuncSeparate(sourceRgb,destinationRgb,sourceAlpha,destinationAlpha);
    }
    @Override public void close(){
        try{flush.run();}
        finally{
            try{
            if(blend)RenderSystem.enableBlend();else RenderSystem.disableBlend();
            GlStateManager._blendFuncSeparate(sourceRgb,destinationRgb,sourceAlpha,destinationAlpha);
            if(depth)RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(cull)RenderSystem.enableCull();else RenderSystem.disableCull();
            RenderSystem.depthMask(depthMask);RenderSystem.depthFunc(depthFunction);
            if(scissored)RenderSystem.enableScissor(scissor[0],scissor[1],scissor[2],scissor[3]);else RenderSystem.disableScissor();
            RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);RenderSystem.setShader(()->shader);
            RenderSystem.setTextureMatrix(textureMatrix);
            RenderSystem.setShaderLights(light0,light1);
            for(int i=0;i<textures.length;i++){
                RenderSystem.setShaderTexture(i,textures[i]);RenderSystem.activeTexture(GL13.GL_TEXTURE0+i);GlStateManager._bindTexture(boundTextures[i]);
            }
            RenderSystem.activeTexture(activeTexture);
            }finally{pass.close();}
        }
    }
    public static final class Pose implements AutoCloseable {
        private final GuiGraphics graphics;
        private Pose(GuiGraphics graphics){this.graphics=graphics;graphics.pose().pushPose();}
        // GUI vertices already contain their pose. Popping it does not require submitting the batch.
        @Override public void close(){graphics.pose().popPose();}
    }
    /** Local units -> GUI coordinates here; Minecraft 1.21.1 then applies only the window GUI scale. */
    public static final class Clip implements AutoCloseable {
        private final GuiGraphics graphics;
        private final ClipBounds previous=clipBounds;
        private Clip(GuiGraphics graphics,int x,int y,int width,int height){
            this.graphics=graphics;graphics.flush();
            var matrix=graphics.pose().last().pose();
            float left=Float.POSITIVE_INFINITY,top=Float.POSITIVE_INFINITY,right=Float.NEGATIVE_INFINITY,bottom=Float.NEGATIVE_INFINITY;
            for(int corner=0;corner<4;corner++){
                var point=new org.joml.Vector3f(x+(corner%2)*Math.max(0,width),y+(corner/2)*Math.max(0,height),0).mulPosition(matrix);
                left=Math.min(left,point.x);right=Math.max(right,point.x);top=Math.min(top,point.y);bottom=Math.max(bottom,point.y);
            }
            clipBounds=previous==null?new ClipBounds(left,top,right,bottom):new ClipBounds(Math.max(left,previous.left()),Math.max(top,previous.top()),Math.min(right,previous.right()),Math.min(bottom,previous.bottom()));
            graphics.enableScissor((int)Math.floor(left),(int)Math.floor(top),(int)Math.ceil(right),(int)Math.ceil(bottom));
        }
        @Override public void close(){try{graphics.flush();}finally{try{graphics.disableScissor();}finally{clipBounds=previous;}}}
    }
}
