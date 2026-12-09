package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterCarriers;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** Uses only visible entity tracking and the existing wrapper mesh; creates no item entities or caches. */
public final class BoosterCarrierRenderer {
    public static void render(RenderLivingEvent.Post<?,?> event){
        var entity=event.getEntity();if(!entity.hasData(BoosterCarriers.BOOSTER))return;String id=entity.getData(BoosterCarriers.BOOSTER);if(id.isEmpty()||!entity.isAlive()||entity.isInvisible())return;
        var pose=event.getPoseStack();pose.pushPose();try{float time=entity.tickCount+event.getPartialTick();pose.translate(0,entity.getBbHeight()+.48+Math.sin(time*.055)*.06,0);pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(time*2));pose.scale(.55f,.55f,.55f);
            BoosterModel.render(pose,event.getMultiBufferSource(),event.getPackedLight(),net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,0,0,id);
        }finally{pose.popPose();}
    }
    private BoosterCarrierRenderer(){}
}
