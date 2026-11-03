package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Time-driven original art; owns only its shader, seeded profiles and a presentation clock. */
public final class LiveCardArtRenderer {
    private static final long EPOCH=Util.getMillis();
    private static final Map<Long,CardBgGenerator.Profile> PROFILES=new LinkedHashMap<>();
    private static ShaderInstance shader;
    private LiveCardArtRenderer(){}

    public static boolean enabled(){return CardArtPreview.selected()==CardArtPreview.LIVING;}
    public static void setEnabled(boolean enabled){
        if(enabled){
            if(shader==null)throw new IllegalStateException("Шейдер живого арта недоступен. Проверьте журнал загрузки ресурсов.");
            CardArtPreview.select(CardArtPreview.LIVING);
        }else if(enabled())CardArtPreview.select(CardArtPreview.SAVED);
    }
    public static boolean applies(Battle.Art art){return enabled() && art!=null && shader!=null;}
    public static double seconds(){return (Util.getMillis()-EPOCH)/1000.0;}
    public static void clear(){PROFILES.clear();}
    public static void register(RegisterShadersEvent event){
        shader=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),ResourceLocation.fromNamespaceAndPath("tobattle","card_live"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);
        }catch(IOException failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load living card artwork",failure);}
    }
    public static void background(GuiGraphics graphics,Battle.Art art,float x,float y,float width,float height,float radius,float crop){
        if(!applies(art) || width<=0 || height<=0)return;
        var shape=PROFILES.get(art.seed());
        if(shape==null){
            if(PROFILES.size()>=256)PROFILES.remove(PROFILES.keySet().iterator().next());
            shape=CardBgGenerator.profile(Long.toString(art.seed()));PROFILES.put(art.seed(),shape);
        }
        try(var state=GuiRenderScope.state(graphics)){
            graphics.flush();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            state.enableCapturedBlend();
            var program=shader;RenderSystem.setShader(()->program);
            program.safeGetUniform("ArtTime").set((float)(seconds()%120.0));
            program.safeGetUniform("Shape").set(shape.cx(),shape.cy(),shape.angle(),shape.phase());
            program.safeGetUniform("PatternA").set((float)shape.rays(),shape.diamonds(),shape.dots(),shape.glowRadius());
            program.safeGetUniform("PatternB").set(shape.wavesF(),shape.wavesG(),shape.rings(),shape.stripes());
            program.safeGetUniform("Family").set(shape.family());
            program.safeGetUniform("Viewport").set(width,height,radius,crop);
            var palette=CardBgGenerator.PALETTES[shape.palette()];
            for(int i=0;i<3;i++)program.safeGetUniform(i==0?"Dark":i==1?"Mid":"Light")
                    .set(((palette[i]>>16)&255)/255f,((palette[i]>>8)&255)/255f,(palette[i]&255)/255f);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            var matrix=graphics.pose().last().pose();
            mesh.addVertex(matrix,x,y,0).setUv(0,0).setColor(255,255,255,255);
            mesh.addVertex(matrix,x,y+height,0).setUv(0,1).setColor(255,255,255,255);
            mesh.addVertex(matrix,x+width,y+height,0).setUv(1,1).setColor(255,255,255,255);
            mesh.addVertex(matrix,x+width,y,0).setUv(1,0).setColor(255,255,255,255);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
}
