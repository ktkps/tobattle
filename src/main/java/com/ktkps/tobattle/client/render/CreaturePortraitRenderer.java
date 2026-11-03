package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;

/** A model owns its depth buffer; callers receive a flat, premultiplied transparent quad. */
public final class CreaturePortraitRenderer {
    private static final ArtSurface SURFACE=new ArtSurface(576,800);
    private CreaturePortraitRenderer(){}
    public static void clear(){SURFACE.clear();}
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius){
        render(output,entity,x,y,w,h,radius,.5f);
    }
    /** centerY is a presentation anchor; card art leaves room below the subject for its text. */
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius,float centerY){
        render(output,entity,x,y,w,h,radius,centerY,Float.NaN);
    }
    /** Animation is scoped to the portrait render; world entities are never ticked here. */
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius,float centerY,float liveSeconds){
        render(output,entity,x,y,w,h,radius,centerY,liveSeconds,false);
    }
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius,float centerY,float liveSeconds,boolean upperBody){
        if(entity==null || w<=0 || h<=0)return;
        var mc=Minecraft.getInstance();var dispatcher=mc.getEntityRenderDispatcher();
        float body=entity.yBodyRot,oldBody=entity.yBodyRotO,head=entity.yHeadRot,oldHead=entity.yHeadRotO;
        float oldYaw=entity.yRotO,oldPitch=entity.xRotO,yaw=entity.getYRot(),pitch=entity.getXRot();
        int oldTicks=entity.tickCount;
        boolean living=Float.isFinite(liveSeconds);
        float[] color=RenderSystem.getShaderColor().clone();
        try(var state=GuiRenderScope.state(output)){
            int texture;
            try{
                texture=SURFACE.render(output,w,h,art -> {
                    float angle=225,tilt=-15;
                    entity.yBodyRot=entity.yBodyRotO=entity.yHeadRot=entity.yHeadRotO=angle;
                    entity.yRotO=angle;entity.xRotO=0;entity.setYRot(angle);entity.setXRot(0);
                    float partial=1;
                    if(living){
                        float ticks=liveSeconds*20;
                        entity.tickCount=(int)Math.floor(ticks);partial=ticks-entity.tickCount;
                        float look=(float)(Math.sin(liveSeconds*.43)*10+Math.sin(liveSeconds*.17)*4);
                        float nod=(float)Math.sin(liveSeconds*.31)*4;
                        entity.yHeadRot=entity.yHeadRotO=angle+look;
                        entity.xRotO=nod;entity.setXRot(nod);
                    }
                    float bw=Math.max(.2f,entity.getBbWidth()),bh=Math.max(.2f,entity.getBbHeight()),bd=bw*1.8f;
                    double a=Math.toRadians(angle),t=Math.toRadians(tilt);
                    float spanX=(float)(Math.abs(Math.cos(a))*bw+Math.abs(Math.sin(a))*bd);
                    float spanZ=(float)(Math.abs(Math.sin(a))*bw+Math.abs(Math.cos(a))*bd);
                    float spanY=(float)(Math.cos(t)*bh+Math.abs(Math.sin(t))*spanZ);
                    float verticalRoom=Math.min(centerY,1-centerY)*2;
                    float scale=Math.min(w*.88f/spanX,h*verticalRoom*.94f/spanY);
                    if(upperBody)scale*=1.35f;
                    float breath=living?1+(float)Math.sin(liveSeconds*1.7)*.008f:1;
                    art.pose().translate(w*.5f,h*centerY,0);art.pose().scale(scale,-scale*breath,-scale);
                    art.pose().mulPose(new org.joml.Quaternionf().rotateX((float)t));art.pose().translate(0,-bh*(upperBody?.68f:.5f),0);
                    Lighting.setupForEntityInInventory();var renderer=dispatcher.getRenderer(entity);
                    float framePartial=partial;
                    RenderSystem.runAsFancy(() -> renderer.render(entity,angle,framePartial,art.pose(),art.bufferSource(),15728880));
                });
            }finally{
                entity.yBodyRot=body;entity.yBodyRotO=oldBody;entity.yHeadRot=head;entity.yHeadRotO=oldHead;
                entity.yRotO=oldYaw;entity.xRotO=oldPitch;entity.setYRot(yaw);entity.setXRot(pitch);
                entity.tickCount=oldTicks;
                Lighting.setupForFlatItems();
            }
            RenderSystem.enableBlend();RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(color[0]*color[3],color[1]*color[3],color[2]*color[3],color[3]);
            try(var pose=GuiRenderScope.pose(output)){
                output.pose().translate(0,0,1);RoundedArtQuad.draw(output,texture,x,y,w,h,radius,0,1,1,0);
            }
        }
    }
}
