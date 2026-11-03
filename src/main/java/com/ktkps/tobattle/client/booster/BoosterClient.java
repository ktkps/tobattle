package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterItems;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.extensions.common.*;

public final class BoosterClient {
    private BoosterClient(){}
    public static void register(RegisterClientExtensionsEvent event){
        var mc=Minecraft.getInstance();
        var renderer=new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels()){
            @Override public void renderByItem(ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
                pose.pushPose();pose.translate(.5,.5,.5);BoosterModel.render(pose,buffers,light,overlay,0,0,BoosterItems.definition(stack));pose.popPose();
            }
        };
        event.registerItem(new IClientItemExtensions(){@Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}},BoosterItems.BOOSTER.get());
        com.ktkps.tobattle.network.BoosterOpeningNetwork.install(start->mc.setScreen(new BoosterScreen(start.token(),start.definition())),reply->{if(mc.screen instanceof BoosterScreen screen)screen.result(reply);});
        com.ktkps.tobattle.network.BoosterNetwork.install(BoosterAppearance::receive);
    }
}
