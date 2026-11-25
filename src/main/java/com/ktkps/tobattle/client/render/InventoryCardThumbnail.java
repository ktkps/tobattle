package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.collection.CollectionItemClient;
import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.*;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Inventory-only, front-facing icon. The public card art supplies its background and subject. */
public final class InventoryCardThumbnail extends RenderType {
    private record Key(Battle.Art art,CardDefinition.Type type,String appearance,boolean deck,boolean active){}
    private record Icon(ArtSurface surface,RenderType layer){}
    private static final Map<Key,Icon> CACHE=new LinkedHashMap<>(32,.75f,true);
    private static boolean capturing;
    private static RenderType backLayer;
    private InventoryCardThumbnail(){super("card_thumbnail",DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{});}
    public static void clear(){CACHE.values().forEach(icon->icon.surface.clear());CACHE.clear();backLayer=null;}
    public static void render(net.minecraft.world.item.ItemStack stack,PoseStack pose,MultiBufferSource buffers){
        var pile=com.ktkps.tobattle.collection.CardItems.pile(stack);
        if(capturing)return;
        var copy=pile==null||pile.cards().isEmpty()?null:pile.cards().getLast();
        var card=copy==null?new CollectionPileRenderer.Card(null,null):CollectionItemClient.print(copy);
        var art=card.face()==null?null:card.face().art();var type=CardComposition.type(card.stats());boolean deck=com.ktkps.tobattle.collection.CardItems.deck(stack);
        var key=new Key(art,type,art==null?"":BattleCardArt.appearance(art),deck,stack.getOrDefault(com.ktkps.tobattle.collection.CollectionItems.ACTIVE.get(),false));var icon=CACHE.get(key);
        if(icon==null){
            if(buffers instanceof MultiBufferSource.BufferSource source)source.endBatch();
            if(CACHE.size()>=64){var iterator=CACHE.values().iterator();var old=iterator.next();iterator.remove();old.surface.clear();}
            var mc=Minecraft.getInstance();var surface=new ArtSurface(96,128,false);capturing=true;
            try{
                int texture=surface.render(new GuiGraphics(mc,mc.renderBuffers().bufferSource()),48,64,g->paint(g,key));
                icon=new Icon(surface,layer(texture));CACHE.put(key,icon);
            }catch(RuntimeException error){surface.clear();throw error;}finally{capturing=false;}
        }
        if(deck){
            if(backLayer==null)backLayer=layer(Minecraft.getInstance().getTextureManager().getTexture(ResourceLocation.fromNamespaceAndPath("tobattle","textures/gui/card/card_back.png")).getId());
            draw(pose,buffers.getBuffer(backLayer),.82f,-6,-.14f,.48f,0xFFB6BEC8);
            draw(pose,buffers.getBuffer(backLayer),.82f,6,.14f,.49f,0xFFD0D6DF);
        }
        draw(pose,buffers.getBuffer(icon.layer),deck?.82f:1,0,0,.5f,-1);
    }
    private static void draw(PoseStack pose,VertexConsumer out,float scale,float offset,float angle,float depth,int color){
        var outline=CardStockGeometry.outline(48,64,4);
        for(int i=0;i<outline.size();i++){
            var a=outline.get(i);var b=outline.get((i+1)%outline.size());
            vertex(out,pose,24,32,scale,offset,angle,depth,color);
            vertex(out,pose,b.x(),b.y(),scale,offset,angle,depth,color);
            vertex(out,pose,a.x(),a.y(),scale,offset,angle,depth,color);
            vertex(out,pose,24,32,scale,offset,angle,depth,color);
        }
    }
    private static void vertex(VertexConsumer out,PoseStack pose,float x,float y,float scale,float offset,float angle,float depth,int color){
        float dx=(x-24)*scale,dy=(y-32)*scale;
        float px=24+offset+dx*(float)Math.cos(angle)-dy*(float)Math.sin(angle);
        float py=32+dx*(float)Math.sin(angle)+dy*(float)Math.cos(angle);
        out.addVertex(pose.last().pose(),.125f+px/64,1-py/64,depth).setUv(x/48,1-y/64).setColor(color);
    }
    private static RenderType layer(int texture){
        return create("tobattle_inventory_card",DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,256,false,false,
            CompositeState.builder().setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                .setTextureState(new EmptyTextureStateShard(()->RenderSystem.setShaderTexture(0,texture),()->{}))
                .setTransparencyState(new TransparencyStateShard("premultiplied",()->{RenderSystem.enableBlend();RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);},()->{RenderSystem.disableBlend();RenderSystem.defaultBlendFunc();}))
                .setCullState(NO_CULL).createCompositeState(false));
    }
    private static void paint(GuiGraphics g,Key key){
        var mc=Minecraft.getInstance();
        if(key.art==null){RoundedArtQuad.draw(g,mc.getTextureManager().getTexture(ResourceLocation.fromNamespaceAndPath("tobattle","textures/gui/card/card_back.png")).getId(),0,0,48,64,4,0,0,1,1);return;}
        var background=BattleCardArt.background(key.type,key.art.seed());
        RoundedArtQuad.draw(g,mc.getTextureManager().getTexture(background).getId(),0,0,48,64,4,0,0,1,1);
        int color=switch(CardComposition.rarity(key.art)){case RARE->0xFF67AFFF;case MYTHIC->0xFFC17AFF;case LEGENDARY->0xFFFFC45E;default->0xFFD6DFDC;};
        g.fill(4,1,44,3,color);g.fill(1,4,3,60,color);g.fill(45,4,47,60,color);g.fill(4,61,44,63,color);g.flush();
        int subject=BattleCardArt.subjectTexture(g,key.art,null,true,key.type);
        try(var state=GuiRenderScope.state(g)){
            RenderSystem.enableBlend();RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RoundedArtQuad.draw(g,subject,4,9,40,40,0,0,1,1,1-144f/200);
        }
        if(key.active){g.fill(36,52,46,62,0xFF183521);g.fill(38,54,44,60,0xFF75F599);}
        if(key.deck){g.fill(12,53,36,55,color);g.fill(15,57,33,59,0xFFE5DED0);}
        else{g.fill(22,54,26,58,color);}
    }
}
