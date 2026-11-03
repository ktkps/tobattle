package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CardDisplayNetwork;
import com.ktkps.tobattle.client.render.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.client.extensions.common.*;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import java.util.*;

/** Item presentation uses public server faces and immutable item contents, never battle rules. */
public final class CollectionItemClient {
    private static Map<String,CardDisplayNetwork.Entry> catalog=Map.of();
    private CollectionItemClient(){}
    public static void register(RegisterClientExtensionsEvent event){
        var mc=Minecraft.getInstance();
        var renderer=new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels()){
            @Override public void renderByItem(ItemStack stack,ItemDisplayContext context,com.mojang.blaze3d.vertex.PoseStack pose,MultiBufferSource buffers,int light,int overlay){
                var pile=stack.get(CollectionItems.CONTENTS.get());
                CollectionItemRenderer.render(pile,pose,buffers,light,overlay);
            }
        };
        event.registerItem(new IClientItemExtensions(){@Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}},CollectionItems.CARD.get(),CollectionItems.DECK.get());
        CardDisplayNetwork.install(value->{catalog=value;CollectionItemRenderer.clear();});
    }
    public static void clear(){catalog=Map.of();CardDisplayNetwork.clearClient();CollectionItemRenderer.clear();}
    public static CollectionPileRenderer.Card print(CardCollection.Copy copy){
        var entry=catalog.get(copy.definition());
        return entry==null?new CollectionPileRenderer.Card(null,null):new CollectionPileRenderer.Card(entry.display().face().withFinish(copy.finish(),copy.foilSeed()),entry.display().stats());
    }
    public static void tooltip(RenderTooltipEvent.Pre event){
        var stack=event.getItemStack();
        if(!stack.is(CollectionItems.CARD.get())&&!stack.is(CollectionItems.DECK.get()))return;
        var pile=stack.get(CollectionItems.CONTENTS.get());
        if(pile==null||pile.cards().isEmpty())return;
        event.setCanceled(true);
        var g=event.getGraphics();
        boolean deck=pile.cards().size()>1;
        float cardWidth=Math.min(180,Math.min((event.getScreenHeight()-24)/1.6f,(event.getScreenWidth()-24)/1.18f));
        float boxWidth=cardWidth*(deck?1.17f:1),boxHeight=cardWidth*(deck?1.60f:200f/144);
        float left=event.getX()+14;
        if(left+boxWidth>event.getScreenWidth()-6)left=event.getX()-boxWidth-14;
        left=Math.max(6,Math.min(left,event.getScreenWidth()-boxWidth-6));
        float top=Math.max(6,Math.min(event.getY()-24,event.getScreenHeight()-boxHeight-6));
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,500);
            if(deck)CollectionPileRenderer.render(g,event.getFont(),pile.cards().stream().map(CollectionItemClient::print).toList(),pile.name(),false,left+cardWidth/2,top+cardWidth*100/144,0,cardWidth/72,0,false);
            else{
                var card=print(pile.cards().getFirst());
                BattleCardRenderer.print(g,event.getFont(),card.face(),card.stats(),left+cardWidth/2,top+cardWidth*100/144,cardWidth,cardWidth*200/144,0,0,card.face()!=null,true);
            }
        }
    }
}
