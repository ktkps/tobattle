package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardFinish;
import com.ktkps.tobattle.core.CardDefinition;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;

/** Rough collector coating with spectral reflection over the shared animated print. */
public final class CardFoilRenderer {
    public record Light(float x, float y, float angle) {}
    private static ShaderInstance shader;

    private CardFoilRenderer() {}
    public static void register(RegisterShadersEvent event) {
        shader = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath("tobattle", "card_foil"), DefaultVertexFormat.POSITION_TEX_COLOR),
                    loaded -> shader = loaded);
        } catch (IOException failure) {
            // Shader ownership and disposal belong to GameRenderer. A failed coating never breaks card content.
            com.mojang.logging.LogUtils.getLogger().error("Cannot load ToBattle holographic coating", failure);
        }
    }

    public static void clear() { CardFoilArt.clear(); }

    /** Capture the card's displayed pose before entering a surface. Neither cursor nor time drives the material. */
    public static Light light(GuiGraphics graphics) {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        return light(graphics.pose().last().pose(),window.getGuiScaledWidth(),window.getGuiScaledHeight());
    }

    /** Pure pose mapping also used by the GPU check; no input or animation clock is sampled. */
    public static Light light(Matrix4f matrix,int width,int height){
        var center = new Vector3f(72, 100, 0).mulPosition(matrix);
        var horizontal=new Vector3f(matrix.m00(),matrix.m01(),matrix.m02());
        var vertical=new Vector3f(matrix.m10(),matrix.m11(),matrix.m12());
        var normal=horizontal.cross(vertical).normalize();
        return new Light(Math.clamp(center.x / width * 2 - 1 + normal.x*2.6f, -2, 2),
                Math.clamp(center.y / height * 2 - 1 + normal.y*2.6f, -2, 2), (float)Math.atan2(matrix.m01(), matrix.m00()));
    }

    public static Light light(GuiGraphics graphics,float x,float y,float width,float height) {
        try(var pose=GuiRenderScope.pose(graphics)) {
            graphics.pose().translate(x,y,0);graphics.pose().scale(width/144,height/200,1);
            return light(graphics);
        }
    }

    public static boolean applies(Battle.Art art){return art!=null && CardFinish.fromId(art.finish()).holographic() && shader!=null;}

    public static void render(GuiGraphics graphics, Battle.Art art, Light light, CardDefinition.Type type,int subject,
                              float x,float y,float width,float height,float radius,float cropBottom,long seed,float burn,float opacity,float brightness) {
        if(!applies(art))return;
        try(var state=CardRenderPass.begin(graphics);var pose=GuiRenderScope.pose(graphics)) {
            graphics.pose().translate(x,y,0);graphics.pose().scale(width/144,height/(200*cropBottom),1);
            var program=shader;
            int artwork=CardFoilArt.texture(graphics,art,type);
            CardRenderMetrics.direct();
            {
                RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
                // The finished print has premultiplied alpha at its rounded edge.
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(() -> program);
                program.setSampler("SubjectSampler",subject);
                program.setSampler("BackgroundSampler",artwork);
                var stage=CardArtStage.collectible(type);
                double time=CardArtAnimation.seconds();
                var flow=CardArtAnimation.flow(art,time);
                var motion=CardArtAnimation.item(art,type,time);
                boolean square=cropBottom<.99f;
                var pivot=stage.pivot(type,square);
                float motionScale=square?.6f:1;
                program.safeGetUniform("LivingArt").set(1f);
                program.safeGetUniform("ArtMotion").set(flow.first(),flow.second());
                program.safeGetUniform("SubjectMotion").set(motion.x()*motionScale,motion.y()*motionScale,motion.roll()*motionScale);
                program.safeGetUniform("SubjectAnchor").set(pivot.x,pivot.y);
                program.safeGetUniform("SilverFoil").set(0f);
                program.safeGetUniform("OverlayOnly").set(0f);
                program.safeGetUniform("OverlayBounds").set(144f,200*cropBottom,radius*144/width);
                program.safeGetUniform("Burn").set(burn,(float)((seed%997)*.317));
                program.safeGetUniform("Opacity").set(opacity);program.safeGetUniform("Brightness").set(brightness);
                int colorSeed=Integer.rotateLeft(art.foilSeed()*0x9E3779B9,13);
                program.safeGetUniform("FoilColorSeed").set((colorSeed & 0xFFFFFF)/16777216f);
                program.safeGetUniform("FoilLight").set(light.x(),light.y(),light.angle());
                var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
                var matrix=graphics.pose().last().pose();
                vertex(mesh,matrix,0,0,0,0);vertex(mesh,matrix,0,200*cropBottom,0,cropBottom);
                vertex(mesh,matrix,144,200*cropBottom,1,cropBottom);vertex(mesh,matrix,144,0,1,0);
                BufferUploader.drawWithShader(mesh.buildOrThrow());
            }
        }
    }

    /** Collector coating covers the finished print, including lettering and resource widgets. */
    public static void overlay(GuiGraphics graphics,Battle.Art art,Light light,long seed,float burn,float opacity,float brightness){
        overlay(graphics,art,light,seed,burn,opacity,brightness,1,8);
    }
    /** History thumbnails use the same coating, clipped to their square artwork crop. */
    public static void thumbnailOverlay(GuiGraphics graphics,Battle.Art art,Light light,float x,float y,float size,float radius){
        try(var pose=GuiRenderScope.pose(graphics)){
            graphics.pose().translate(x,y,0);graphics.pose().scale(size/144,size/144,1);
            overlay(graphics,art,light,0,0,1,1,144f/200,radius*144/size);
        }
    }
    private static void overlay(GuiGraphics graphics,Battle.Art art,Light light,long seed,float burn,float opacity,float brightness,float crop,float radius){
        if(!applies(art)||burn>=1||opacity<=0)return;
        try(var state=CardRenderPass.begin(graphics);var pose=GuiRenderScope.pose(graphics)){
            graphics.pose().translate(0,0,8);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);var program=shader;RenderSystem.setShader(()->program);
            program.safeGetUniform("OverlayOnly").set(1f);
            program.safeGetUniform("OverlayBounds").set(144f,200*crop,radius);
            float colorSeed=(Integer.rotateLeft(art.foilSeed()*0x9E3779B9,13)&0xFFFFFF)/16777216f;
            program.safeGetUniform("FoilColorSeed").set(colorSeed);
            program.safeGetUniform("FoilLight").set(light.x(),light.y(),light.angle());
            program.safeGetUniform("Burn").set(burn,(float)((seed%997)*.317));
            program.safeGetUniform("Opacity").set(opacity);program.safeGetUniform("Brightness").set(brightness);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var matrix=graphics.pose().last().pose();
            vertex(mesh,matrix,0,0,0,0);vertex(mesh,matrix,0,200*crop,0,crop);
            vertex(mesh,matrix,144,200*crop,1,crop);vertex(mesh,matrix,144,0,1,0);
            BufferUploader.drawWithShader(mesh.buildOrThrow());

        }
    }

    private static void vertex(BufferBuilder mesh,Matrix4f matrix,float x,float y,float u,float v) {
        mesh.addVertex(matrix,x,y,0).setUv(u,v).setColor(255,255,255,255);
    }
}
