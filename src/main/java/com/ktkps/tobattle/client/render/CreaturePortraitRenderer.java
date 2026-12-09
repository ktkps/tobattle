package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;

/** A model owns its depth buffer; callers receive a flat, premultiplied transparent quad. */
public final class CreaturePortraitRenderer {
    private static final ArtSurface SURFACE=new ArtSurface(576,800);
    private CreaturePortraitRenderer(){}
    public static void clear(){SURFACE.clear();}

    private static boolean humanoid(EntityRenderer<?> renderer) {
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living)) return false;
        var model = living.getModel();
        return model instanceof HumanoidModel || model instanceof VillagerModel
                || model instanceof IllagerModel || model instanceof IronGolemModel;
    }
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius){
        render(output,entity,x,y,w,h,radius,.5f,225,CardArtStage.INVENTORY_PORTRAIT,null);
    }
    /** All temporary pose fields are restored even if the native entity renderer throws. */
    public static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius,float centerY,
                              float facing,CardArtStage.Portrait stage,CardArtAnimation.Pose motion){
        render(output,entity,x,y,w,h,radius,centerY,facing,stage,motion,null);
    }

    static void render(GuiGraphics output,LivingEntity entity,int x,int y,int w,int h,float radius,float centerY,
                       float facing,CardArtStage.Portrait stage,CardArtAnimation.Pose motion,CardArtStage.CreatureFraming framing){
        if(entity==null || w<=0 || h<=0)return;
        CardRenderMetrics.model();
        var mc=Minecraft.getInstance();var dispatcher=mc.getEntityRenderDispatcher();
        var renderer=dispatcher.getRenderer(entity);
        boolean creatureFraming=framing!=null && !humanoid(renderer);
        float body=entity.yBodyRot,oldBody=entity.yBodyRotO,head=entity.yHeadRot,oldHead=entity.yHeadRotO;
        float oldYaw=entity.yRotO,oldPitch=entity.xRotO,yaw=entity.getYRot(),pitch=entity.getXRot();
        int oldTicks=entity.tickCount;
        boolean living=motion!=null;
        float[] color=RenderSystem.getShaderColor().clone();
        try(var state=GuiRenderScope.state(output)){
            int texture;
            try{
                texture=SURFACE.render(output,w,h,art -> {
                    float angle=facing+stage.yawOffset()+(living?motion.turn():0),tilt=stage.tilt();
                    float roll=stage.roll()+(living?motion.lean():0);
                    float breath=living?motion.breath():1;
                    entity.yBodyRot=entity.yBodyRotO=angle;
                    entity.yHeadRot=entity.yHeadRotO=angle+stage.headYaw();
                    entity.yRotO=angle;entity.xRotO=stage.headPitch();entity.setYRot(angle);entity.setXRot(stage.headPitch());
                    float partial=1;
                    if(living){
                        entity.tickCount=motion.ticks();partial=motion.partial();
                        entity.yHeadRot=entity.yHeadRotO=angle+stage.headYaw()+motion.look();
                        entity.xRotO=stage.headPitch()+motion.nod();entity.setXRot(entity.xRotO);
                    }
                    float bh=Math.max(.2f,entity.getBbHeight());
                    var frame=creatureFraming
                            ? CardArtStage.creatureFrame(stage,w,framing,entity.getBbWidth(),bh,entity.getEyeHeight(),angle,roll,breath)
                            : CardArtStage.frame(stage,w,h,centerY,entity.getBbWidth(),bh,angle,roll,breath);
                    float scale=frame.scale();
                    double t=Math.toRadians(tilt);
                    float half=frame.spanX()*scale/2;
                    float centerX=Math.clamp(frame.x()+(living?motion.shift():0),half+1,w-half-1);
                    art.pose().translate(centerX,frame.y(),0);art.pose().scale(scale,-scale*breath,-scale);
                    art.pose().mulPose(new org.joml.Quaternionf().rotateZ((float)Math.toRadians(roll)).rotateX((float)t));art.pose().translate(0,-bh*.5f,0);
                    Lighting.setupForEntityInInventory();
                    if(stage.lights()!=null)RenderSystem.setShaderLights(stage.lights().key(),stage.lights().fill());
                    float framePartial=partial;
                    RenderSystem.runAsFancy(() -> renderer.render(entity,angle,framePartial,art.pose(),art.bufferSource(),15728880));
                });
            }finally{
                entity.yBodyRot=body;entity.yBodyRotO=oldBody;entity.yHeadRot=head;entity.yHeadRotO=oldHead;
                entity.yRotO=oldYaw;entity.xRotO=oldPitch;entity.setYRot(yaw);entity.setXRot(pitch);
                entity.tickCount=oldTicks;
            }
            RenderSystem.enableBlend();RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(color[0]*color[3],color[1]*color[3],color[2]*color[3],color[3]);
            try(var pose=GuiRenderScope.pose(output)){
                output.pose().translate(0,0,1);RoundedArtQuad.draw(output,texture,x,y,w,h,radius,0,1,1,0);
            }
        }
    }
}
