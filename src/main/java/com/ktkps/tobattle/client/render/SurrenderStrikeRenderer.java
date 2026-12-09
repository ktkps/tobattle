package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.network.SurrenderStrikeNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import java.util.*;

/** Short-lived client-only projectiles: no entity, physics, impact callback or damage path. */
public final class SurrenderStrikeRenderer {
    private record Flight(SurrenderStrikeNetwork.Visual visual,long born,ItemStack item){}
    private static final List<Flight> FLIGHTS=new ArrayList<>();
    public static void receive(SurrenderStrikeNetwork.Visual visual){if(FLIGHTS.size()>=32)FLIGHTS.removeFirst();FLIGHTS.add(new Flight(visual,System.nanoTime(),new ItemStack(switch(visual.kind()){case 2->Items.SNOWBALL;case 3->Items.FIRE_CHARGE;case 4->Items.ENDER_PEARL;case 5->Items.SPLASH_POTION;default->Items.ARROW;})));}
    public static void clear(){FLIGHTS.clear();}
    public static void render(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES||FLIGHTS.isEmpty())return;var mc=Minecraft.getInstance();if(mc.level==null){clear();return;}long now=System.nanoTime();FLIGHTS.removeIf(f->now-f.born>450_000_000L);if(FLIGHTS.isEmpty())return;
        var pose=event.getPoseStack();var camera=event.getCamera().getPosition();var buffers=mc.renderBuffers().bufferSource();
        for(var flight:FLIGHTS){float t=Math.clamp((now-flight.born)/450_000_000f,0,1);var point=flight.visual.from().lerp(flight.visual.to(),t);var delta=flight.visual.to().subtract(flight.visual.from());pose.pushPose();try{
            pose.translate(point.x-camera.x,point.y-camera.y,point.z-camera.z);pose.mulPose(com.mojang.math.Axis.YP.rotation((float)Math.atan2(delta.x,delta.z)));pose.scale(.5f,.5f,.5f);
            mc.getItemRenderer().renderStatic(flight.item,ItemDisplayContext.GROUND,LevelRenderer.getLightColor(mc.level,net.minecraft.core.BlockPos.containing(point)),net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
        }finally{pose.popPose();}}
        buffers.endBatch();
    }
    private SurrenderStrikeRenderer(){}
}
