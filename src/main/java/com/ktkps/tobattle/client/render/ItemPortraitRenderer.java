package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Inventory geometry and custom item renderers share one isolated depth surface. */
final class ItemPortraitRenderer {
    private static final ArtSurface[] SURFACES={new ArtSurface(144,200),new ArtSurface(288,400),new ArtSurface(432,600)};
    private ItemPortraitRenderer(){}
    static void clear(){for(var surface:SURFACES)surface.clear();}
    static void render(GuiGraphics output,ItemStack stack,int x,int y,int w,int h,float size,float centerX,float centerY,float rotation,float yaw,CardArtStage.Lights lights,float radius){
        if(stack.isEmpty() || w<=0 || h<=0)return;
        long started=System.nanoTime();
        CardRenderMetrics.model();
        var mc=Minecraft.getInstance();
        float[] color=RenderSystem.getShaderColor().clone();
        try(var state=GuiRenderScope.state(output)){
            int texture=SURFACES[CardCaptureResolution.scale(output)-1].render(output,w,h,local->{
                var model=mc.getItemRenderer().getModel(stack,mc.level,null,0);
                if(model.usesBlockLight())Lighting.setupFor3DItems();else Lighting.setupForFlatItems();
                if(model.usesBlockLight() && lights!=null)RenderSystem.setShaderLights(lights.key(),lights.fill());
                local.pose().translate(w*centerX,h*centerY,0);
                local.pose().mulPose(Axis.ZP.rotationDegrees(rotation));
                if(model.isGui3d())local.pose().mulPose(Axis.YP.rotationDegrees(yaw));
                local.pose().scale(size,-size,size);
                mc.getItemRenderer().render(stack,ItemDisplayContext.GUI,false,local.pose(),local.bufferSource(),
                        15728880,OverlayTexture.NO_OVERLAY,model);
                local.flush();
            });
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(color[0]*color[3],color[1]*color[3],color[2]*color[3],color[3]);
            try(var pose=GuiRenderScope.pose(output)){
                output.pose().translate(0,0,1);
                RoundedArtQuad.draw(output,texture,x,y,w,h,radius,0,1,1,0);
            }
        }finally{CardRenderMetrics.itemModel(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),System.nanoTime()-started);}
    }
}
