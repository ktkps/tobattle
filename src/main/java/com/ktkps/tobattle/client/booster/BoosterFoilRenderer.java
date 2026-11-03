package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** 3D vertex adapter for the same fragment material used by holographic cards. */
public final class BoosterFoilRenderer extends RenderType {
    private static ShaderInstance shader;
    private static final Map<BoosterAppearance.Print,RenderType> LAYERS=new HashMap<>();
    private BoosterFoilRenderer(){super("booster_foil",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    public static void release(BoosterAppearance.Print print){LAYERS.remove(print);}
    public static void clearLayers(){LAYERS.clear();}
    public static void register(RegisterShadersEvent event){
        shader=null;LAYERS.clear();
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),ResourceLocation.fromNamespaceAndPath("tobattle","booster_foil"),DefaultVertexFormat.NEW_ENTITY),loaded->shader=loaded);
        }catch(IOException failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load booster foil material",failure);}
    }
    public static RenderType layer(BoosterAppearance.Print texture){
        if(shader==null)return RenderType.entityCutoutNoCull(texture.color());
        return LAYERS.computeIfAbsent(texture,key->create("tobattle_booster_foil",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,4096,false,false,
                CompositeState.builder().setShaderState(new ShaderStateShard(()->{
                    var program=shader;int source=Minecraft.getInstance().getTextureManager().getTexture(key.color()).getId();
                    program.setSampler("SubjectSampler",source);program.setSampler("PrintSampler",source);
                    program.setSampler("FoilMaskSampler",Minecraft.getInstance().getTextureManager().getTexture(key.mask()).getId());
                    program.safeGetUniform("PrintEnabled").set(0f);
                    program.safeGetUniform("SilverFoil").set(1f);
                    program.safeGetUniform("FoilPattern").set(5);
                    program.safeGetUniform("FoilSeed").set(.43f);program.safeGetUniform("FoilColorSeed").set(.24f);
                    program.safeGetUniform("FoilLight").set(0f,0f,0f);
                    return program;
                })).setTextureState(new TextureStateShard(key.color(),false,false)).setCullState(NO_CULL).setLightmapState(NO_LIGHTMAP).setOverlayState(NO_OVERLAY).createCompositeState(false)));
    }
}
