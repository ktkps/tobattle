package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.collection.CollectionItemClient;
import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** A bounded print cache on simple solid geometry. No client-side content resolution. */
public final class CollectionItemRenderer extends RenderType {
    private static final ResourceLocation BACK=ResourceLocation.fromNamespaceAndPath("tobattle","textures/gui/card/card_back.png");
    private static final ResourceLocation EDGE=ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private record Key(Battle.Face face,Battle.Stats stats,String name,int count){}
    private static final class Print {
        final ArtSurface surface=new ArtSurface(216,300,false);
        RenderType layer;
        CardFoilRenderer.Light light;
    }
    private static final LinkedHashMap<Key,Print> PRINTS=new LinkedHashMap<>(16,.75f,true);
    private static String language="";
    private static boolean capturing;
    private CollectionItemRenderer(){super("collection_item",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    public static void clear(){PRINTS.values().forEach(p->p.surface.clear());PRINTS.clear();language="";}
    private static CardFoilRenderer.Light light(PoseStack pose){
        var normal=new org.joml.Vector3f(0,0,1).mul(pose.last().normal());
        // Quantize reflection inputs so repeated inventory/world draws reuse their print.
        return new CardFoilRenderer.Light(Math.round(normal.x*8)/8f,Math.round(normal.y*8)/8f,Math.round((float)Math.atan2(normal.y,normal.x)*8)/8f);
    }
    private static RenderType printed(Key key,PoseStack pose,MultiBufferSource buffers){
        var mc=Minecraft.getInstance();String selected=mc.getLanguageManager().getSelected();
        if(!selected.equals(language)){flush(buffers);clear();language=selected;}
        Print print=PRINTS.get(key);
        boolean holo=key.face!=null&&com.ktkps.tobattle.core.CardFinish.fromId(key.face.art().finish()).holographic();
        var light=holo?light(pose):new CardFoilRenderer.Light(0,0,0);
        if(print==null){
            flush(buffers);
            if(PRINTS.size()>=48){var iterator=PRINTS.entrySet().iterator();var oldest=iterator.next().getValue();iterator.remove();oldest.surface.clear();}
            print=new Print();PRINTS.put(key,print);
        }
        if(print.light==null||!print.light.equals(light)){
            flush(buffers);
            var parent=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
            int texture;
            capturing=true;
            try{texture=print.surface.render(parent,144,200,g->{
                if(key.face==null)g.blit(BACK,0,0,0,0,144,200,144,200);
                else BattleCardRenderer.face(g,mc.font,key.face,key.stats,light);
                if(key.count>1){g.pose().pushPose();g.pose().translate(0,0,20);g.pose().scale(2,2,1);CollectionPileRenderer.frontRibbon(g,mc.font,key.name,key.count);g.pose().popPose();}
            });}finally{capturing=false;}
            print.light=light;
            if(print.layer==null)print.layer=layer(texture);
        }
        return print.layer;
    }
    private static void flush(MultiBufferSource buffers){if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();}
    private static RenderType layer(int texture){
        return create("tobattle_card_item_print",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,2048,false,true,
            CompositeState.builder().setShaderState(new ShaderStateShard(GameRenderer::getRendertypeEntityTranslucentShader))
            .setTextureState(new EmptyTextureStateShard(()->RenderSystem.setShaderTexture(0,texture),()->{}))
            .setTransparencyState(new TransparencyStateShard("premultiplied",()->{
                RenderSystem.enableBlend();RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            },()->{RenderSystem.disableBlend();RenderSystem.defaultBlendFunc();}))
            .setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).setCullState(CULL).createCompositeState(false));
    }
    public static void render(CardCollection.Pile pile,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        // A datapack artwork may itself reference a card item: never recursively capture it.
        if(capturing)return;
        var copy=pile==null||pile.cards().isEmpty()?null:pile.cards().getLast();
        var card=copy==null?new CollectionPileRenderer.Card(null,null):CollectionItemClient.print(copy);
        int count=pile==null?1:pile.cards().size();
        RenderType face=printed(new Key(card.face(),card.stats(),pile==null?"":pile.name(),count),pose,buffers);
        int layers=Math.min(10,Math.max(1,count));float depth=count<=1?.008f:Math.min(.14f,.025f+count*.002f);
        pose.pushPose();pose.translate(.5,.5,.5);
        try{
            var edge=buffers.getBuffer(RenderType.entitySolid(EDGE));
            sides(edge,pose,-.30f,-.42f,-depth/2,.30f,.42f,depth/2,light,overlay,0xFFD5D0C3);
            var back=buffers.getBuffer(RenderType.entityCutout(BACK));
            quad(back,pose,new float[][]{{.30f,-.42f,-depth/2},{-.30f,-.42f,-depth/2},{-.30f,.42f,-depth/2},{.30f,.42f,-depth/2}},0,0,-1,false,light,overlay,0xFFFFFFFF);
            for(int i=0;i<layers-1;i++){
                float z=-depth/2+depth*(i+1)/layers;
                // Visible layered rims stay on the side rather than multiplying face renders.
                var rim=buffers.getBuffer(RenderType.entitySolid(EDGE));
                sides(rim,pose,-.301f,-.421f,z-.0006f,.301f,.421f,z+.0006f,light,overlay,i%2==0?0xFFAAA69D:0xFFE9E4D8);
            }
            var front=buffers.getBuffer(face);
            quad(front,pose,new float[][]{{-.30f,-.42f,depth/2},{.30f,-.42f,depth/2},{.30f,.42f,depth/2},{-.30f,.42f,depth/2}},0,0,1,true,light,overlay,0xFFFFFFFF);
            if(count>1){
                var band=buffers.getBuffer(RenderType.entitySolid(EDGE));
                quad(band,pose,new float[][]{{.302f,-.302f,depth/2},{.302f,-.302f,-depth/2},{.302f,-.168f,-depth/2},{.302f,-.168f,depth/2}},1,0,0,false,light,overlay,0xFF171B25);
            }
        }finally{pose.popPose();}
    }
    private static void sides(VertexConsumer out,PoseStack pose,float x0,float y0,float z0,float x1,float y1,float z1,int light,int overlay,int color){
        quad(out,pose,new float[][]{{x1,y0,z1},{x1,y0,z0},{x1,y1,z0},{x1,y1,z1}},1,0,0,false,light,overlay,color);
        quad(out,pose,new float[][]{{x0,y0,z0},{x0,y0,z1},{x0,y1,z1},{x0,y1,z0}},-1,0,0,false,light,overlay,color);
        quad(out,pose,new float[][]{{x0,y1,z1},{x1,y1,z1},{x1,y1,z0},{x0,y1,z0}},0,1,0,false,light,overlay,color);
        quad(out,pose,new float[][]{{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}},0,-1,0,false,light,overlay,color);
    }
    private static void quad(VertexConsumer out,PoseStack pose,float[][] points,float nx,float ny,float nz,boolean captured,int light,int overlay,int color){
        float[][] uv=captured?new float[][]{{0,0},{1,0},{1,1},{0,1}}:new float[][]{{0,1},{1,1},{1,0},{0,0}};
        for(int i=0;i<4;i++)out.addVertex(pose.last().pose(),points[i][0],points[i][1],points[i][2]).setColor(color).setUv(uv[i][0],uv[i][1]).setOverlay(overlay).setLight(light).setNormal(pose.last(),nx,ny,nz);
    }
}
