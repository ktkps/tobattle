package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CardInventoryNetwork;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

/** Server boundary for physical card transactions and hotbar deck selection. */
public final class InventoryDecks {
    private InventoryDecks(){}
    public static List<Integer> eligibleSlots(net.minecraft.world.entity.player.Inventory inventory,DeckRules rules){
        var result=new ArrayList<Integer>();
        for(int i=0;i<9;i++){
            var stack=inventory.getItem(i);if(!CardItems.deck(stack))continue;
            var pile=CardItems.pile(stack);
            if(pile!=null&&rules.validate(pile.cards().stream().map(CardCollection.Copy::definition).toList()).valid())result.add(i);
        }
        return List.copyOf(result);
    }
    public static int chooseSlot(net.minecraft.world.entity.player.Inventory inventory,DeckRules rules,net.minecraft.util.RandomSource random){var slots=eligibleSlots(inventory,rules);return slots.isEmpty()?-1:slots.get(random.nextInt(slots.size()));}
    public static CardCollection.Pile active(ServerPlayer player,DeckRules rules){int slot=chooseSlot(player.getInventory(),rules,player.getRandom());return slot<0?null:CardItems.pile(player.getInventory().getItem(slot));}
    public static void combine(ServerPlayer player,ItemStack target,ItemStack carried,Slot slot,ClickAction action,SlotAccess access){
        if(BattleSessions.contains(player)||!CardItems.canCombine(target,carried,action))return;
        CardItems.applyCombine(target,carried,slot,action,access);
    }
    public static void tick(ServerTickEvent.Post event){
        var rules=ServerContent.current(event.getServer()).collection().rules();
        for(var player:event.getServer().getPlayerList().getPlayers())refresh(player,rules);
    }
    public static void refresh(ServerPlayer player,DeckRules rules){
        // One-time migration queue only: no new gameplay writes to the retired collection.
        var legacy=player.getData(CollectionPersistence.PLAYER);
        if(!legacy.piles().isEmpty()&&!BattleSessions.contains(player)){
            var remaining=new ArrayList<>(legacy.piles());
            while(!remaining.isEmpty()){
                var pile=remaining.getFirst();int taken=Math.min(pile.cards().size(),DeckRules.MAX_CARDS);
                var part=new CardCollection.Pile(pile.id(),pile.cards().subList(0,taken),pile.name(),pile.pose());
                var item=CollectionItems.stack(part,rules);
                int issued=item.getCount();boolean card=CardItems.card(item);
                if(!player.getInventory().add(item)){
                    taken=card?issued-item.getCount():0;
                    if(taken==0)break;
                }
                remaining.removeFirst();
                if(taken<pile.cards().size())remaining.addFirst(new CardCollection.Pile(pile.id(),pile.cards().subList(taken,pile.cards().size()),pile.name(),pile.pose()));
                player.setData(CollectionPersistence.PLAYER,new CardCollection.Snapshot(legacy.revision()+1,List.copyOf(remaining),null));
            }
        }
        var items=Collections.newSetFromMap(new IdentityHashMap<ItemStack,Boolean>());
        items.addAll(player.getInventory().items);items.addAll(player.getInventory().offhand);
        player.containerMenu.slots.forEach(slot->items.add(slot.getItem()));items.add(player.containerMenu.getCarried());
        for(var item:items){
            var old=item.get(CollectionItems.CONTENTS.get());
            if(CardItems.deck(item)&&old!=null){
                int take=Math.min(old.cards().size(),DeckRules.MAX_CARDS);
                var part=new CardCollection.Pile(old.id(),old.cards().subList(0,take),old.name(),old.pose());
                var converted=CardItems.deck(part,rules);item.remove(CollectionItems.CONTENTS.get());item.set(DataComponents.CONTAINER,converted.get(DataComponents.CONTAINER));item.set(CollectionItems.DECK_SLOTS.get(),converted.get(CollectionItems.DECK_SLOTS.get()));
                if(!item.has(DataComponents.CUSTOM_NAME)&&!old.name().isBlank())item.set(DataComponents.CUSTOM_NAME,converted.get(DataComponents.CUSTOM_NAME));
                if(take<old.cards().size()){
                    var pending=player.getData(CollectionPersistence.PLAYER);var queued=new ArrayList<>(pending.piles());
                    queued.add(new CardCollection.Pile(UUID.randomUUID(),old.cards().subList(take,old.cards().size()),old.name(),old.pose()));
                    player.setData(CollectionPersistence.PLAYER,new CardCollection.Snapshot(pending.revision()+1,queued,null));
                }
            }else if(CardItems.card(item)){
                var copy=CardItems.face(item);if(copy==null)continue;
                var canonical=CardItems.card(copy,rules);
                item.set(CollectionItems.CONTENTS.get(),canonical.get(CollectionItems.CONTENTS.get()));
                item.set(DataComponents.MAX_STACK_SIZE,canonical.getMaxStackSize());
            }
        }
        for(int i=0;i<player.getInventory().getContainerSize();i++){
            var item=player.getInventory().getItem(i);var unwrapped=CardItems.unwrap(item);
            if(item!=unwrapped)player.getInventory().setItem(i,unwrapped);
        }
        for(var slot:player.containerMenu.slots){var item=slot.getItem();var unwrapped=CardItems.unwrap(item);if(item!=unwrapped)slot.set(unwrapped);}
        var carried=player.containerMenu.getCarried();var unwrappedCursor=CardItems.unwrap(carried);if(carried!=unwrappedCursor)player.containerMenu.setCarried(unwrappedCursor);
        var eligible=eligibleSlots(player.getInventory(),rules);
        for(var item:items){
            if(!CardItems.deck(item))continue;
            boolean selected=eligible.stream().anyMatch(slot->item==player.getInventory().getItem(slot));if(item.getOrDefault(CollectionItems.ACTIVE.get(),false)!=selected)item.set(CollectionItems.ACTIVE.get(),selected);
            var pile=CardItems.pile(item);var result=rules.validate(pile==null?List.of():pile.cards().stream().map(CardCollection.Copy::definition).toList());
            String status=result.violations().stream().map(v->v.problem().name()).distinct().collect(java.util.stream.Collectors.joining(","));
            if(!Objects.equals(item.get(CollectionItems.STATUS.get()),status))item.set(CollectionItems.STATUS.get(),status);
        }
    }
}
