package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;

/** Shared scene blur and its GPU lifetime for inspection and opening overlays. */
public final class BattleBackdropRenderer {
    private static PostChain blur;
    private static int targetWidth,targetHeight;
    private static boolean blurFailed;
    private BattleBackdropRenderer() {}
    public static void clear(){try{if(blur!=null)blur.close();}finally{blur=null;blurFailed=false;targetWidth=targetHeight=0;}}
    public static void render(GuiGraphics g,float partialTick,float strength){
        if(strength<=0)return;
        var mc=Minecraft.getInstance();var target=mc.getMainRenderTarget();
        try(var state=GuiRenderScope.state(g)){
            try{
                if(blur==null && !blurFailed){
                    blur=new PostChain(mc.getTextureManager(),mc.getResourceManager(),target,
                            ResourceLocation.withDefaultNamespace("shaders/post/blur.json"));
                    targetWidth=targetHeight=0;
                }
                if(blur!=null){
                    if(targetWidth!=target.width || targetHeight!=target.height){
                        targetWidth=target.width;targetHeight=target.height;blur.resize(targetWidth,targetHeight);
                    }
                    RenderSystem.disableDepthTest();RenderSystem.depthMask(true);
                    blur.setUniform("Radius",5*Math.clamp(strength,0,1));blur.process(partialTick);
                }
            }catch(IOException | RuntimeException failure){
                if(blur!=null)blur.close();blur=null;blurFailed=true;
                com.mojang.logging.LogUtils.getLogger().warn("Cannot render ToBattle inspection blur",failure);
            }finally{target.bindWrite(true);}
        }
    }
}
