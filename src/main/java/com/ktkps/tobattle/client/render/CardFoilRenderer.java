package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardFinish;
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

/** One silver print material for background, subject and inscriptions, with directed diffraction masks. */
public final class CardFoilRenderer {
    public record Light(float x, float y, float angle) {}
    private static final ArtSurface SURFACE = new ArtSurface(432, 600, false);
    private static ShaderInstance shader;

    private CardFoilRenderer() {}
    /** A local material comparison only; saved finishes and card identities stay authoritative. */
    public static boolean prismaticPreview(){return CardArtPreview.selected()==CardArtPreview.PRISMATIC;}
    public static void setPrismaticPreview(boolean enabled){
        if(enabled)CardArtPreview.select(CardArtPreview.PRISMATIC);
        else if(prismaticPreview())CardArtPreview.select(CardArtPreview.SAVED);
    }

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

    public static void clear() { SURFACE.clear(); }

    /** Capture the card's displayed pose before entering a surface. Neither cursor nor time drives the material. */
    public static Light light(GuiGraphics graphics) {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        return light(graphics.pose().last().pose(),window.getGuiScaledWidth(),window.getGuiScaledHeight());
    }

    /** Pure pose mapping also used by the GPU check; no input or animation clock is sampled. */
    public static Light light(Matrix4f matrix,int width,int height){
        var center = new Vector3f(72, 100, 0).mulPosition(matrix);
        return new Light(Math.clamp(center.x / width * 2 - 1, -2, 2),
                Math.clamp(center.y / height * 2 - 1, -2, 2), (float)Math.atan2(matrix.m01(), matrix.m00()));
    }

    public static Light light(GuiGraphics graphics,float x,float y,float width,float height) {
        try(var pose=GuiRenderScope.pose(graphics)) {
            graphics.pose().translate(x,y,0);graphics.pose().scale(width/144,height/200,1);
            return light(graphics);
        }
    }

    public static boolean applies(Battle.Art art){return art!=null && CardArtPreview.selected()!=CardArtPreview.LIVING && (prismaticPreview() || CardFinish.fromId(art.finish()).holographic()) && shader!=null;}

    public static void render(GuiGraphics graphics, Battle.Art art, Light light, int subject,int inscriptions,
                              float x,float y,float width,float height,float radius,float cropBottom) {
        if(!applies(art))return;
        int pattern=prismaticPreview()?4:switch(CardFinish.fromId(art.finish())){
            case HOLO_DIAMONDS -> 0;
            case HOLO_FAN -> 1;
            case HOLO_WAVES -> 2;
            case HOLO_RINGS -> 3;
            case HOLO_CRYSTALS -> 4;
            case HOLO_SATIN -> 5;
            case HOLO_MOIRE -> 6;
            case HOLO_FLOW -> 7;
            case STANDARD -> throw new IllegalArgumentException("Standard cards have no foil material");
        };
        try(var state=GuiRenderScope.state(graphics)) {
            var program=shader;
            int texture=SURFACE.render(graphics,144,200,local -> {
                RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
                // The finished print has premultiplied alpha at its rounded edge.
                RenderSystem.disableBlend();
                RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(() -> program);
                program.setSampler("SubjectSampler",subject);
                program.setSampler("PrintSampler",inscriptions<0?subject:inscriptions);
                program.safeGetUniform("PrintEnabled").set(inscriptions<0?0f:1f);
                program.safeGetUniform("PrismaticPreview").set(prismaticPreview()?1f:0f);
                program.safeGetUniform("FoilPattern").set(pattern);
                program.safeGetUniform("FoilSeed").set((art.seed() & 0xFFFFFFL)/16777216f);
                int colorSeed=Integer.rotateLeft(art.foilSeed()*0x9E3779B9,13);
                program.safeGetUniform("FoilColorSeed").set((colorSeed & 0xFFFFFF)/16777216f);
                program.safeGetUniform("FoilLight").set(light.x(),light.y(),light.angle());
                var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
                var matrix=local.pose().last().pose();
                vertex(mesh,matrix,0,0,0,0);vertex(mesh,matrix,0,200,0,1);
                vertex(mesh,matrix,144,200,1,1);vertex(mesh,matrix,144,0,1,0);
                BufferUploader.drawWithShader(mesh.buildOrThrow());
            });
            // Only this final vanilla textured quad reaches the caller's GUI/framebuffer.
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);
            RoundedArtQuad.draw(graphics,texture,x,y,width,height,radius,0,1,1,1-cropBottom);
        }
    }

    private static void vertex(BufferBuilder mesh,Matrix4f matrix,float x,float y,float u,float v) {
        mesh.addVertex(matrix,x,y,0).setUv(u,v).setColor(255,255,255,255);
    }
}
