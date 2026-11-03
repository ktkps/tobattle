package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.client.render.GuiRenderScope;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** One compact coherent GPU field per visible aura; no per-cell geometry or simulation state. */
public final class BoosterAura {
    private static ShaderInstance shader;
    private BoosterAura(){}
    public static void register(RegisterShadersEvent event){
        shader=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),ResourceLocation.fromNamespaceAndPath("tobattle","booster_aura"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);
        }catch(java.io.IOException error){com.mojang.logging.LogUtils.getLogger().error("Cannot load booster aura shader",error);}
    }
    public static void render(GuiGraphics g,float x,float y,float width,float angle,int color,float time,int rarity,int seed){
        if(shader==null)return;
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(x,y,100);g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
            float scale=width/96;g.pose().scale(scale,scale,1);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            var program=shader;RenderSystem.setShader(()->program);
            program.safeGetUniform("AuraTime").set(time);
            program.safeGetUniform("AuraSeed").set((seed&0xFFFF)/65535f*97f);
            program.safeGetUniform("AuraPower").set((float)rarity);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var matrix=g.pose().last().pose();
            mesh.addVertex(matrix,-96,-130,0).setUv(0,0).setColor(color);
            mesh.addVertex(matrix,-96,130,0).setUv(0,1).setColor(color);
            mesh.addVertex(matrix,96,130,0).setUv(1,1).setColor(color);
            mesh.addVertex(matrix,96,-130,0).setUv(1,0).setColor(color);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
}
