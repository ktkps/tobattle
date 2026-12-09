package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.RandomSource;
import java.util.*;

/** Opaque vanilla-style stars behind the workspace; entrance and camera remain independent. */
public final class WorkspaceBackdrop {
    public record Star(float x,float y,float z,float size,float angle){}
    public record Quad(float[] xy,int color){}
    private static final List<Star> STARS=stars();
    private final long started;
    private com.mojang.blaze3d.pipeline.TextureTarget contentTarget;
    public WorkspaceBackdrop(){this(System.nanoTime());}
    public WorkspaceBackdrop(long started){this.started=started;}
    private float age(long now){return Math.max(0,(now-started)/1e9f);}
    private static float smooth(float t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    public boolean entering(long now){return age(now)<.48f;}
    public float contentOpacity(long now){return smooth((age(now)-.06f)/.36f);}
    public org.joml.Matrix4f contentTransform(int width,int height,long now){
        float remaining=1-smooth(age(now)/.48f),scale=1-.035f*remaining;
        return new org.joml.Matrix4f().translate(width*.5f,height*.5f+8*remaining,0).scale(scale,scale,1).translate(-width*.5f,-height*.5f,0);
    }
    private static List<Star> stars(){
        // Vanilla sky distribution: 1500 candidates, legacy random seed 10842,
        // reject the outer cube and its centre, normalize to a radius-100 sky dome.
        var random=RandomSource.create(10842L);var result=new ArrayList<Star>();
        for(int i=0;i<1500;i++){
            float x=random.nextFloat()*2-1,y=random.nextFloat()*2-1,z=random.nextFloat()*2-1;
            float size=.15f+random.nextFloat()*.1f,d=x*x+y*y+z*z;
            if(d>=1||d<=.01f)continue;
            float scale=100/(float)Math.sqrt(d);
            result.add(new Star(x*scale,y*scale,z*scale,size,(float)(random.nextDouble()*Math.PI*2)));
        }
        return List.copyOf(result);
    }
    /** Actual projected sky quads, shared by the live renderer and visual acceptance. */
    public List<Quad> geometry(int width,int height,long now){
        float elapsed=Math.max(0,(now-started)/1e9f);
        float pitch=(float)Math.toRadians(78),yaw=elapsed*.006f;
        float cp=(float)Math.cos(pitch),sp=(float)Math.sin(pitch),cy=(float)Math.cos(yaw),sy=(float)Math.sin(yaw);
        float focal=height*.5f/(float)Math.tan(Math.toRadians(35));
        int alpha=205;var out=new ArrayList<Quad>();
        for(var star:STARS){
            // Tangent square at the star's position, as in the vanilla sky mesh.
            float nx=star.x/100,ny=star.y/100,nz=star.z/100;
            float length=(float)Math.hypot(nx,nz);if(length<.0001f)continue;
            float ux=-nz/length,uz=nx/length,vx=ny*uz,vy=nz*ux-nx*uz,vz=-ny*ux;
            float c=(float)Math.cos(star.angle),s=(float)Math.sin(star.angle);float[] xy=new float[8];boolean visible=true;
            for(int corner=0;corner<4;corner++){
                float a=(corner==0||corner==3?-1:1)*star.size,b=(corner<2?-1:1)*star.size;
                float u=a*c-b*s,v=a*s+b*c;
                float x=star.x+u*ux+v*vx,y=star.y+v*vy,z=star.z+u*uz+v*vz;
                float rx=x*cy-z*sy,rz=x*sy+z*cy,ry=y*cp-rz*sp,depth=y*sp+rz*cp;
                if(depth<=1){visible=false;break;}
                xy[corner*2]=width*.5f+rx/depth*focal;xy[corner*2+1]=height*.5f-ry/depth*focal;
            }
            if(visible){float x=(xy[0]+xy[4])*.5f,y=(xy[1]+xy[5])*.5f;
                if(x>=-4&&x<=width+4&&y>=-4&&y<=height+4)out.add(new Quad(xy,(alpha<<24)|0xFFFFFF));}
        }
        return out;
    }
    public void render(GuiGraphics g,int width,int height,long now){
        int alpha=255;
        g.fillGradient(0,0,width,height,(alpha<<24)|0x080C17,(alpha<<24)|0x020308);
        var quads=geometry(width,height,now);if(quads.isEmpty())return;
        try(var scope=GuiRenderScope.state(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for(var quad:quads)for(int i=0;i<4;i++)mesh.addVertex(g.pose().last().pose(),quad.xy[i*2],quad.xy[i*2+1],0).setColor(quad.color);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    public void close(){
        if(contentTarget==null)return;
        var target=contentTarget;contentTarget=null;
        int draw=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
        int texture=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        int color=target.getColorTextureId(),depth=target.getDepthTextureId(),framebuffer=target.frameBufferId;
        try{target.destroyBuffers();}finally{
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,draw==framebuffer?0:draw);
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,read==framebuffer?0:read);
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(texture==color||texture==depth?0:texture);
        }
    }
    public Content content(GuiGraphics g,int width,int height,long now){return new Content(g,width,height,now);}
    /** Capture once per entrance frame so every material and label shares the same fade. */
    public final class Content implements AutoCloseable {
        private final GuiGraphics g;
        private final int width,height,draw,read;
        private final int[] viewport=new int[4];
        private final float alpha;
        private final GuiRenderScope state;
        private final GuiRenderScope.Pose pose;
        private final boolean capture;
        private Content(GuiGraphics g,int width,int height,long now){
            this.g=g;this.width=width;this.height=height;alpha=contentOpacity(now);capture=alpha<1;
            if(!capture){
                WorkspaceBackdrop.this.close();state=null;draw=read=0;
                pose=GuiRenderScope.pose(g);g.pose().last().pose().mul(contentTransform(width,height,now));return;
            }
            state=GuiRenderScope.state(g);
            draw=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            read=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
            org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT,viewport);
            if(capture){
                var main=Minecraft.getInstance().getMainRenderTarget();
                if(contentTarget!=null&&(contentTarget.width!=main.width||contentTarget.height!=main.height))WorkspaceBackdrop.this.close();
                if(contentTarget==null)contentTarget=new com.mojang.blaze3d.pipeline.TextureTarget(main.width,main.height,true,Minecraft.ON_OSX);
                RenderSystem.depthMask(true);contentTarget.setClearColor(0,0,0,0);contentTarget.clear(Minecraft.ON_OSX);contentTarget.bindWrite(true);
            }
            pose=GuiRenderScope.pose(g);g.pose().last().pose().mul(contentTransform(width,height,now));
        }
        private void restoreTarget(){
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,draw);
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,read);
            RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        }
        @Override public void close(){
            if(!capture){pose.close();return;}
            try{
                try{g.flush();}finally{pose.close();restoreTarget();}
                if(capture){
                    RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
                    // Captured RGB is premultiplied by coverage; fade RGB and alpha together.
                    RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                    RenderSystem.setShaderColor(alpha,alpha,alpha,alpha);RenderSystem.setShader(GameRenderer::getPositionTexShader);RenderSystem.setShaderTexture(0,contentTarget.getColorTextureId());
                    var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);var matrix=g.pose().last().pose();
                    mesh.addVertex(matrix,0,0,0).setUv(0,1);mesh.addVertex(matrix,0,height,0).setUv(0,0);
                    mesh.addVertex(matrix,width,height,0).setUv(1,0);mesh.addVertex(matrix,width,0,0).setUv(1,1);
                    BufferUploader.drawWithShader(mesh.buildOrThrow());
                }
            }finally{state.close();}
        }
    }
}
