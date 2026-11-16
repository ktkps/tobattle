package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.LinkedHashMap;

/** GPU-baked animated print. Collector foil is a separate destination coating. */
public final class CardFoilArt {
    private static final int WIDTH=288, HEIGHT=400, LIMIT=64;
    private static ShaderInstance shader;
    private record Key(CardDefinition.Type type,int palette,int variation) {}
    private static final LinkedHashMap<Key,ArtSurface> CACHE=new LinkedHashMap<>(64,.75f,true);
    private CardFoilArt() {}
    public static void register(RegisterShadersEvent event){
        shader=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("tobattle","card_art"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);}
        catch(IOException failure){throw new IllegalStateException("Cannot load collectible artwork generator",failure);}
    }
    static int texture(GuiGraphics graphics,Battle.Art art,CardDefinition.Type type) {
        var key=new Key(type,(int)Math.floorMod(art.seed(),CardBgGenerator.PALETTES.length),Math.floorMod(art.foilSeed(),8));
        var cached=CACHE.get(key);if(cached!=null)return cached.texture();
        if(CACHE.size()>=LIMIT){var it=CACHE.entrySet().iterator();it.next().getValue().clear();it.remove();}
        var surface=new ArtSurface(WIDTH,HEIGHT,false);
        try(var state=GuiRenderScope.state(graphics)){
            bake(graphics,surface,key);
            CACHE.put(key,surface);return surface.texture();
        }catch(RuntimeException failure){surface.clear();throw failure;}
    }
    private static void bake(GuiGraphics graphics,ArtSurface surface,Key key){
        surface.render(graphics,144,200,local->{
            var program=shader;
            if(program==null)throw new IllegalStateException("Collectible artwork shader is not registered");
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(()->program);
            var scene=CardArtStage.collectible(key.type()).scene();var colors=CardBgGenerator.PALETTES[key.palette()];
            program.safeGetUniform("SceneFocus").set(scene.focusX(),scene.focusY());
            program.safeGetUniform("SceneRadius").set(scene.radiusX(),scene.radiusY());
            program.safeGetUniform("SceneFlow").set(scene.angle(),scene.bend(),scene.twist(),scene.groundY());
            program.safeGetUniform("Variation").set((float)key.variation());
            palette(program,"PaletteDark",colors[0]);palette(program,"PaletteMid",colors[1]);palette(program,"PaletteLight",colors[2]);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var matrix=local.pose().last().pose();
            mesh.addVertex(matrix,0,0,0).setUv(0,0).setColor(-1);mesh.addVertex(matrix,0,200,0).setUv(0,1).setColor(-1);
            mesh.addVertex(matrix,144,200,0).setUv(1,1).setColor(-1);mesh.addVertex(matrix,144,0,0).setUv(1,0).setColor(-1);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        });
        surface.filterLinear();
    }
    private static void palette(ShaderInstance program,String name,int color){
        program.safeGetUniform(name).set((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f);
    }

    static void clear(){CACHE.values().forEach(ArtSurface::clear);CACHE.clear();}
}
