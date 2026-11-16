package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;

/** Equal-size nameplate crystals and occasional facet glints; presentation facts only, no font or face-cache dependency. */
public final class CardRarityEmblem {
    static final float GLINT_DURATION=.28f, NO_GLINT=3;
    private static ShaderInstance shader;
    private CardRarityEmblem(){}

    public static void register(RegisterShadersEvent event){
        shader=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("tobattle","card_rarity"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);}
        catch(IOException failure){throw new IllegalStateException("Cannot load card rarity print",failure);}
    }
    static void render(GuiGraphics g,CardComposition.Rarity rarity,CardFoilRenderer.Light light,boolean collector,long seed,double seconds,float burn,float opacity,float brightness){
        if(burn>=1||opacity<=0)return;
        try(var state=GuiRenderScope.state(g)){
            var program=shader;if(program==null)throw new IllegalStateException("Card rarity shader is not registered");
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(()->program);
            program.safeGetUniform("FoilLight").set(light.x(),light.y(),light.angle());
            program.safeGetUniform("CollectorFinish").set(collector?1f:0f);
            boolean legendary=rarity==CardComposition.Rarity.LEGENDARY;
            program.safeGetUniform("Flow").set(flowPhase(seconds),copyPhase(seed));
            program.safeGetUniform("Tier").set((float)rarity.ordinal());
            program.safeGetUniform("Glint").set(legendary?glintPosition(seed,seconds):NO_GLINT);
            program.safeGetUniform("Burn").set(burn,(float)((seed%997)*.317));
            program.safeGetUniform("Opacity").set(opacity);program.safeGetUniform("Brightness").set(brightness);
            // One small crystal quad inside the shared nameplate pendant, at destination resolution; no texture capture.
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var matrix=g.pose().last().pose();
            mesh.addVertex(matrix,67,141,8).setUv(67/144f,141/200f).setColor(-1);
            mesh.addVertex(matrix,67,147,8).setUv(67/144f,147/200f).setColor(-1);
            mesh.addVertex(matrix,77,147,8).setUv(77/144f,147/200f).setColor(-1);
            mesh.addVertex(matrix,77,141,8).setUv(77/144f,141/200f).setColor(-1);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    static float flowPhase(double seconds){return (float)((Math.max(0,seconds)*.65)%(Math.PI*2));}
    static float copyPhase(long seed){return (float)(unit(mix(seed))*Math.PI*2);}
    /** A brief facet reflection separated by quiet intervals; uses the shared presentation clock. */
    static float glintPosition(long seed,double seconds){
        long key=mix(seed+0x9E3779B97F4A7C15L);
        double period=7+unit(key)*5,time=Math.max(0,seconds)+unit(mix(key))*period;
        long cycle=(long)Math.floor(time/period);
        double onset=.5;
        double age=time-cycle*period-onset;
        return age<0||age>GLINT_DURATION?NO_GLINT:(float)(-1.75+3.5*age/GLINT_DURATION);
    }
    private static double unit(long value){return (value>>>11)*0x1.0p-53;}
    private static long mix(long value){
        value=(value^(value>>>30))*0xBF58476D1CE4E5B9L;
        value=(value^(value>>>27))*0x94D049BB133111EBL;
        return value^(value>>>31);
    }
}
