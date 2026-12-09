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
                if(context==ItemDisplayContext.GUI){InventoryCardThumbnail.render(stack,pose,buffers);return;}
                pose.pushPose();pose.translate(.5,.5,.5);
                boolean hidden;try{hidden=com.ktkps.tobattle.client.inspection.WorldInteraction.captureHand(context,pose,stack);}finally{pose.popPose();}
                if(hidden)return;
                var pile=CardItems.pile(stack);
                CollectionItemRenderer.render(pile,CardItems.deck(stack),pose,buffers,light,overlay);
            }
        };
        event.registerItem(new IClientItemExtensions(){@Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){return renderer;}},CollectionItems.CARD.get(),CollectionItems.DECK.get());
        CollectionItems.installInspector(hand->{
            if(mc.player==null)return;var pile=com.ktkps.tobattle.collection.CardItems.pile(mc.player.getItemInHand(hand));if(pile==null)return;
            var held=mc.player.getItemInHand(hand);
            if(CardItems.deck(held)){
                var cards=new java.util.ArrayList<com.ktkps.tobattle.booster.BoosterOpening.Card>();
                for(var copy:pile.cards()){var display=print(copy);if(display.face()==null||display.stats()==null)return;cards.add(new com.ktkps.tobattle.booster.BoosterOpening.Card(copy,display.face(),display.stats()));}
                var receipt=new com.ktkps.tobattle.booster.BoosterOpening.Receipt(java.util.UUID.randomUUID(),"tobattle:deck_inspection",true,Map.of("en_us",held.getHoverName().getString()),cards,List.of(pile));
                com.ktkps.tobattle.client.inspection.WorldInteraction.start(com.ktkps.tobattle.client.booster.BoosterInteraction.inspectDeck(receipt,hand,CardItems.identity(held)));return;
            }
            if(pile.cards().size()!=1)return;
            var copy=pile.cards().getFirst();var display=print(copy);if(display.face()==null)return;
            com.ktkps.tobattle.client.inspection.WorldInteraction.start(new com.ktkps.tobattle.client.inspection.HeldCardInspection(hand,copy.id(),display.face(),display.stats()));
        });
        CardDisplayNetwork.install(value->{catalog=value;CollectionItemRenderer.clear();});
    }
    public static void clear(){catalog=Map.of();CardDisplayNetwork.clearClient();CollectionItemRenderer.clear();}
    public static CollectionPileRenderer.Card print(CardCollection.Copy copy){
        var entry=catalog.get(copy.definition());
        return entry==null?new CollectionPileRenderer.Card(null,null):new CollectionPileRenderer.Card(entry.display().face().withFinish(copy.finish(),copy.foilSeed()),entry.display().stats());
    }
    public static void tooltip(RenderTooltipEvent.Pre event){
        var stack=event.getItemStack();
        if(DeckTooltip.blocks(event.getX(),event.getY())){event.setCanceled(true);return;}
        if(CardItems.deck(stack)&&Minecraft.getInstance().screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>){event.setCanceled(true);return;}
        if(!stack.is(CollectionItems.CARD.get())&&!stack.is(CollectionItems.DECK.get()))return;
        var pile=CardItems.pile(stack);
        if(pile==null||pile.cards().isEmpty())return;
        event.setCanceled(true);
        var g=event.getGraphics();
        float cardWidth=Math.min(180,Math.min((event.getScreenHeight()-24)/1.6f,(event.getScreenWidth()-24)/1.18f));
        float boxWidth=cardWidth,boxHeight=cardWidth*200f/144;
        float left=event.getX()+14;
        if(left+boxWidth>event.getScreenWidth()-6)left=event.getX()-boxWidth-14;
        left=Math.max(6,Math.min(left,event.getScreenWidth()-boxWidth-6));
        float top=Math.max(6,Math.min(event.getY()-24,event.getScreenHeight()-boxHeight-6));
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,500);
            var card=print(pile.cards().getFirst());
            BattleCardRenderer.print(g,event.getFont(),card.face(),card.stats(),left+cardWidth/2,top+cardWidth*100/144,cardWidth,cardWidth*200/144,0,0,card.face()!=null,true);
        }
    }
}
