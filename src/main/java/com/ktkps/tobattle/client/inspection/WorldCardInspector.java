package com.ktkps.tobattle.client.inspection;

import com.ktkps.tobattle.client.booster.BoosterWorldView;
import com.ktkps.tobattle.client.render.*;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.*;
import java.util.UUID;

/** One physical gesture, stock renderer and hit test for cards inspected in the world or a screen. */
public final class WorldCardInspector {
    private final UUID copy;
    private final Battle.Face face;
    private final Battle.Stats stats;
    private final InspectionRotation motion=new InspectionRotation();
    private final long started;
    private long frame,closingAt;
    private Matrix4f clip,inverse;
    private boolean dragging,front=true;
    public WorldCardInspector(UUID copy,Battle.Face face,Battle.Stats stats,long now){this.copy=copy;this.face=face;this.stats=stats;started=frame=now;}
    public UUID copy(){return copy;}
    public void freeze(){motion.freeze();dragging=false;}
    public void close(long now){if(closingAt==0){closingAt=now;motion.freeze();dragging=false;}}
    public boolean finished(long now){return closingAt!=0&&now-closingAt>=220_000_000L;}
    public void update(long now){
        float dt=java.lang.Math.min(.05f,(now-frame)/1e9f);frame=now;motion.update(dt);
    }
    public boolean contains(double x,double y){
        var window=Minecraft.getInstance().getWindow();
        return contains(window.getGuiScaledWidth(),window.getGuiScaledHeight(),x,y);
    }
    public boolean contains(int width,int height,double x,double y){
        return clip!=null&&hit(clip,inverse,width,height,x,y);
    }
    public static boolean hit(Matrix4f clip,Matrix4f inverse,int w,int h,double x,double y){
        var p=local(inverse,w,h,x,y);if(p.x>=0&&p.x<=144&&p.y>=0&&p.y<=200)return true;
        float left=Float.POSITIVE_INFINITY,right=Float.NEGATIVE_INFINITY,top=left,bottom=right;
        for(int i=0;i<8;i++){
            var corner=new Vector3f((i&1)==0?-.30f:.30f,(i&2)==0?-.60f*100/144:.60f*100/144,(i&4)==0?-.002f:.002f);clip.transformProject(corner);
            float sx=(corner.x+1)*w*.5f,sy=(1-corner.y)*h*.5f;
            left=java.lang.Math.min(left,sx);right=java.lang.Math.max(right,sx);top=java.lang.Math.min(top,sy);bottom=java.lang.Math.max(bottom,sy);
        }
        return (right-left<12||bottom-top<12)&&x>=left-6&&x<=right+6&&y>=top-6&&y<=bottom+6;
    }
    public void grab(long now){if(closingAt==0){motion.grab(now);dragging=true;}}
    public void drag(double dx,double dy,int height,long now){if(dragging)motion.drag(dx,dy,height*.60f,now);}
    public void release(long now){motion.release(now);dragging=false;}
    public static Vector2f local(Matrix4f inverse,int w,int h,double x,double y){
        var a=new Vector3f((float)(x/w*2-1),(float)(1-y/h*2),-1);var b=new Vector3f(a.x,a.y,1);inverse.transformProject(a);inverse.transformProject(b);
        float dz=b.z-a.z;if(java.lang.Math.abs(dz)<.00001f)return new Vector2f(-10000,-10000);
        float t=-a.z/dz;return new Vector2f(((a.x+(b.x-a.x)*t)/.60f+.5f)*144,(.5f-(a.y+(b.y-a.y)*t)/(.60f*200/144))*200);
    }
    private static float ease(float t){t=java.lang.Math.clamp(t,0,1);return 1-(1-t)*(1-t)*(1-t);}
    public static int captureHeight(int screenPixelHeight){return java.lang.Math.clamp((int)java.lang.Math.ceil(screenPixelHeight*.75/200)*200,600,2400);}
    private static float displayWidth(int width,int height){return java.lang.Math.min(width*.55f,height*.60f*144/200);}
    public static Matrix4f guiModel(int width,int height,Quaternionf rotation){
        return new Matrix4f().translation(width*.5f,height*.5f,1950)
                .scale(displayWidth(width,height)/.60f).scale(1,-1,1).rotate(rotation);
    }
    public void renderGui(GuiGraphics g,int width,int height,double x,double y,float partial,long now){
        update(now);
        BattleBackdropRenderer.render(g,partial,1);
        var model=guiModel(width,height,motion.rotation());
        var projection=new Matrix4f().setOrtho(0,width,height,0,-4096,4096);
        project(projection,model);
        try(var state=GuiRenderScope.state(g)){
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,1);
            g.fill(0,0,width,height,0x90080C12);
            g.flush();

            // Workspace windows have their own depths. The modal is a separate, final pass.
            RenderSystem.depthMask(true);
            RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT,Minecraft.ON_OSX);
            RenderSystem.enableDepthTest();
            Lighting.setupForFlatItems();
            var pose=new PoseStack();
            pose.mulPose(new Matrix4f(g.pose().last().pose()).mul(model));
            paint(pose,g.bufferSource(),LightTexture.FULL_BRIGHT);
        }
        hud(g,width,height,x,y);
    }
    /** Reserve a foreground volume for every rotation, while preserving apparent size at ordinary FOV. */
    public static Matrix4f target(BoosterWorldView root,Quaternionf rotation,float backgroundFront){
        float width=displayWidth(root.width(),root.height());
        float scale=width*root.unit()/.60f*(.40f/.90f);
        float radius=(float)java.lang.Math.sqrt(.30f*.30f+(.60f*100/144)*(.60f*100/144)+.002f*.002f);
        float clearance=java.lang.Math.max(.005f,java.lang.Math.min(.25f,.50f-backgroundFront-.04f));
        scale=java.lang.Math.min(scale,clearance/radius);
        return new Matrix4f(root.pose()).translate(0,0,.50f).scale(scale).rotate(rotation);
    }
    public void render(net.neoforged.neoforge.client.event.RenderLevelStageEvent event,BoosterWorldView root,Matrix4f source,long now,float backgroundFront){
        var mc=Minecraft.getInstance();var model=target(root,motion.rotation(),backgroundFront);
        model=closingAt==0?BoosterWorldView.blend(source,model,ease((now-started)/220_000_000f)):BoosterWorldView.blend(model,source,ease((now-closingAt)/220_000_000f));
        project(event.getProjectionMatrix(),model);
        var position=model.transformPosition(new Vector3f()).rotate(event.getCamera().rotation());var camera=event.getCamera().getPosition();
        int light=LevelRenderer.getLightColor(mc.level,net.minecraft.core.BlockPos.containing(position.x+camera.x,position.y+camera.y,position.z+camera.z));
        var pose=new PoseStack();pose.mulPose(model);pose.last().normal().set(BoosterWorldView.worldNormal(event.getCamera().rotation(),pose.last().normal()));
        paint(pose,mc.renderBuffers().bufferSource(),light);
    }
    private void project(Matrix4f projection,Matrix4f model){
        clip=new Matrix4f(projection).mul(model);
        inverse=new Matrix4f(clip).invert();
        front=new Vector3f(0,0,1).mulDirection(model).z>0;
    }
    private void paint(PoseStack pose,MultiBufferSource.BufferSource buffers,int light){
        pose.translate(-.5,-.5,-.5);
        CollectionItemRenderer.renderCard(face,stats,"",1,pose,buffers,light,OverlayTexture.NO_OVERLAY,
                captureHeight(Minecraft.getInstance().getWindow().getHeight()));
        buffers.endBatch();
    }
    public void hud(GuiGraphics g,int x,int y){
        var window=Minecraft.getInstance().getWindow();
        hud(g,window.getGuiScaledWidth(),window.getGuiScaledHeight(),x,y);
    }
    private void hud(GuiGraphics g,int width,int height,double x,double y){
        if(inverse==null||!front||dragging||closingAt!=0)return;
        var pointer=local(inverse,width,height,x,y);
        CardInspectionRenderer.hover(g,Minecraft.getInstance().font,face,stats,pointer.x,pointer.y,x,y,width,height);
    }
}
