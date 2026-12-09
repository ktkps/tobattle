package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.extensions.common.*;

public final class BoosterClient {
    public static void register(RegisterClientExtensionsEvent event){
        var mc=Minecraft.getInstance();
        var renderer=new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels()){
            @Override public void renderByItem(ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
                pose.pushPose();pose.translate(.5,.5,.5);
                try{
                    if(com.ktkps.tobattle.client.inspection.WorldInteraction.captureHand(context,pose,stack))return;
                    BoosterPixelRenderer.render(pose,buffers,false,context==ItemDisplayContext.GUI,()->BoosterModel.render(pose,buffers,light,overlay,0,0,BoosterItems.definition(stack)));
                }finally{pose.popPose();}
            }
        };
        event.registerItem(new IClientItemExtensions(){@Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}},BoosterItems.BOOSTER.get());
        com.ktkps.tobattle.network.BoosterOpeningNetwork.install(start->com.ktkps.tobattle.client.inspection.WorldInteraction.start(new BoosterInteraction(start.token(),start.definition(),start.hand())),reply->{if(com.ktkps.tobattle.client.inspection.WorldInteraction.active() instanceof BoosterInteraction active)active.result(reply);});
        com.ktkps.tobattle.network.BoosterNetwork.install(BoosterAppearance::receive);
    }
}
