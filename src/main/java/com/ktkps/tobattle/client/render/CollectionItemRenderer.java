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
    private static final ResourceLocation EDGE=ResourceLocation.fromNamespaceAndPath("tobattle","textures/gui/card/card_stock.png");
    private record Key(Battle.Face face,Battle.Stats stats,String name,int count,int captureHeight){}
    private static final class Print {
        final ArtSurface surface;
        Print(int height){surface=new ArtSurface(height*144/200,height,false);}
        RenderType layer;
        CardFoilRenderer.Light light;
        long frame=Long.MIN_VALUE;
    }
    private static final LinkedHashMap<Key,Print> PRINTS=new LinkedHashMap<>(16,.75f,true);
    private static String language="";
    private static boolean capturing;
    private CollectionItemRenderer(){super("collection_item",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    public static void clear(){PRINTS.values().forEach(p->p.surface.clear());PRINTS.clear();language="";InventoryCardThumbnail.clear();}
    private static CardFoilRenderer.Light light(PoseStack pose){
        var normal=new org.joml.Vector3f(0,0,1).mul(pose.last().normal());
        // Quantize reflection inputs so repeated inventory/world draws reuse their print.
        return new CardFoilRenderer.Light(Math.round(normal.x*2.6f*32)/32f,Math.round(normal.y*2.6f*32)/32f,Math.round((float)Math.atan2(normal.y,normal.x)*8)/8f);
    }
    private static RenderType printed(Key key,PoseStack pose,MultiBufferSource buffers){
        var mc=Minecraft.getInstance();String selected=mc.getLanguageManager().getSelected();
        if(!selected.equals(language)){flush(buffers);clear();language=selected;}
        Print print=PRINTS.get(key);
        boolean holo=key.face!=null&&com.ktkps.tobattle.core.CardFinish.fromId(key.face.art().finish()).holographic();
        var light=holo?light(pose):new CardFoilRenderer.Light(0,0,0);
        if(print==null){
            flush(buffers);
            if(key.captureHeight>300&&PRINTS.keySet().stream().filter(k->k.captureHeight>300).count()>=2){
                var iterator=PRINTS.entrySet().iterator();while(iterator.hasNext()){var old=iterator.next();if(old.getKey().captureHeight>300){iterator.remove();old.getValue().surface.clear();break;}}
            }
            if(PRINTS.size()>=48){var iterator=PRINTS.entrySet().iterator();var oldest=iterator.next().getValue();iterator.remove();oldest.surface.clear();}
            print=new Print(key.captureHeight);PRINTS.put(key,print);
        }
        long frame=holo?CardArtAnimation.frame(key.face.art(),CardArtAnimation.WORLD_FPS).stamp():0;
        if(print.light==null||!print.light.equals(light)||print.frame!=frame){
            flush(buffers);
            var parent=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
            int texture;
            capturing=true;
            try{texture=print.surface.render(parent,144,200,g->{
                if(key.face==null)g.blit(BACK,0,0,0,0,144,200,144,200);
                else BattleCardRenderer.face(g,mc.font,key.face,key.stats,light);
                if(key.count>1){g.pose().pushPose();g.pose().translate(0,0,20);g.pose().scale(2,2,1);CollectionPileRenderer.frontRibbon(g,mc.font,key.name,key.count);g.pose().popPose();}
            });}finally{capturing=false;}
            print.surface.filterForMinification();
            print.light=light;print.frame=frame;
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
    public static void render(CardCollection.Pile pile,boolean deck,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        // A datapack artwork may itself reference a card item: never recursively capture it.
        if(capturing)return;
        var copy=pile==null||pile.cards().isEmpty()?null:pile.cards().getLast();
        var card=copy==null?new CollectionPileRenderer.Card(null,null):CollectionItemClient.print(copy);
        int count=deck?Math.max(2,pile==null?0:pile.cards().size()):1;
        renderCard(card.face(),card.stats(),pile==null?"":pile.name(),count,pose,buffers,light,overlay);
    }
    /** Receipt faces use the same physical stock and print path as actual card items. */
    public static void renderCard(Battle.Face face,Battle.Stats stats,String name,int count,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        renderCard(face,stats,name,count,pose,buffers,light,overlay,300);
    }
    public static void renderCard(Battle.Face face,Battle.Stats stats,String name,int count,PoseStack pose,MultiBufferSource buffers,int light,int overlay,int captureHeight){
        if(capturing)return;
        RenderType printedFace=printed(new Key(face,stats,name,count,captureHeight),pose,buffers);
        geometry(printedFace,count,pose,buffers,light,overlay);
    }
    private static void geometry(RenderType printedFace,int count,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        int layers=Math.min(10,Math.max(1,count));float depth=count<=1?CardStockGeometry.THICKNESS*.60f/144:Math.min(.14f,.025f+count*.002f);
        pose.pushPose();pose.translate(.5,.5,.5);
        try{
            var edge=buffers.getBuffer(RenderType.entitySolid(EDGE));
            sides(edge,pose,-depth/2,depth/2,light,overlay,0xFFD5D0C3);
            var back=buffers.getBuffer(RenderType.entityCutout(BACK));
            sheet(back,pose,-depth/2,false,light,overlay);
            for(int i=0;i<layers-1;i++){
                float z=-depth/2+depth*(i+1)/layers;
                var rim=buffers.getBuffer(RenderType.entitySolid(EDGE));
                sides(rim,pose,z-.0004f,z+.0004f,light,overlay,i%2==0?0xFFAAA69D:0xFFE9E4D8);
            }
            sheet(buffers.getBuffer(printedFace),pose,depth/2,true,light,overlay);
            if(count>1){
                var band=buffers.getBuffer(RenderType.entitySolid(EDGE));
                quad(band,pose,new float[][]{{.302f,-.302f,depth/2},{.302f,-.302f,-depth/2},{.302f,-.168f,-depth/2},{.302f,-.168f,depth/2}},1,0,0,light,overlay,0xFF171B25);
            }
        }finally{pose.popPose();}
    }
    private static float px(CardStockGeometry.Point p){return (p.x()-72)*.60f/144;}
    private static float py(CardStockGeometry.Point p){return (100-p.y())*.60f/144;}
    private static void sides(VertexConsumer out,PoseStack pose,float z0,float z1,int light,int overlay,int color){
        var points=CardStockGeometry.OUTLINE;
        for(int i=0;i<points.size();i++){
            var a=points.get(i);var b=points.get((i+1)%points.size());
            float x0=px(a),y0=py(a),x1=px(b),y1=py(b);
            float dx=x1-x0,dy=y1-y0,length=(float)Math.hypot(dx,dy);
            if(length<.00001f)continue;
            quad(out,pose,new float[][]{{x0,y0,z1},{x1,y1,z1},{x1,y1,z0},{x0,y0,z0}},-dy/length,dx/length,0,light,overlay,color);
        }
    }
    private static void sheet(VertexConsumer out,PoseStack pose,float z,boolean front,int light,int overlay){
        var points=CardStockGeometry.OUTLINE;
        for(int i=0;i<points.size();i++){
            var a=points.get(i);var b=points.get((i+1)%points.size());
            if(front){faceVertex(out,pose,72,100,z,true,light,overlay);faceVertex(out,pose,b.x(),b.y(),z,true,light,overlay);faceVertex(out,pose,a.x(),a.y(),z,true,light,overlay);faceVertex(out,pose,72,100,z,true,light,overlay);}
            else{faceVertex(out,pose,72,100,z,false,light,overlay);faceVertex(out,pose,a.x(),a.y(),z,false,light,overlay);faceVertex(out,pose,b.x(),b.y(),z,false,light,overlay);faceVertex(out,pose,72,100,z,false,light,overlay);}
        }
    }
    private static void faceVertex(VertexConsumer out,PoseStack pose,float x,float y,float z,boolean front,int light,int overlay){
        out.addVertex(pose.last().pose(),(x-72)*.60f/144,(100-y)*.60f/144,z).setColor(0xFFFFFFFF)
                .setUv(front?x/144:1-x/144,front?1-y/200:y/200).setOverlay(overlay).setLight(light).setNormal(pose.last(),0,0,front?1:-1);
    }
    private static void quad(VertexConsumer out,PoseStack pose,float[][] points,float nx,float ny,float nz,int light,int overlay,int color){
        float[][] uv={{0,1},{1,1},{1,0},{0,0}};
        for(int i=0;i<4;i++)out.addVertex(pose.last().pose(),points[i][0],points[i][1],points[i][2]).setColor(color).setUv(uv[i][0],uv[i][1]).setOverlay(overlay).setLight(light).setNormal(pose.last(),nx,ny,nz);
    }
}
