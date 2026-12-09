package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.BoardGeometry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Physical storage: a card stack is a template plus vanilla count; a deck contains real item stacks. */
public final class CardItems {
    private CardItems(){}
    public static boolean card(ItemStack stack){return stack.is(CollectionItems.CARD.get())&&stack.get(CollectionItems.CONTENTS.get())!=null;}
    public static boolean deck(ItemStack stack){return stack.is(CollectionItems.DECK.get());}
    public static CardCollection.Copy face(ItemStack stack){
        var pile=stack.get(CollectionItems.CONTENTS.get());return pile==null||pile.cards().size()!=1?null:pile.cards().getFirst();
    }
    public static ItemStack card(CardCollection.Copy copy,DeckRules rules){
        // Inventory quantities are fungible. Copy identity is assigned when entering a table/battle,
        // never encoded per unit of a vanilla item stack, which would prevent vanilla merging.
        UUID id=UUID.nameUUIDFromBytes((copy.definition()+"/"+copy.finish()).getBytes(StandardCharsets.UTF_8));
        var template=new CardCollection.Copy(id,copy.definition(),copy.finish(),id.hashCode());
        var stack=new ItemStack(CollectionItems.CARD.get());
        stack.set(CollectionItems.CONTENTS.get(),new CardCollection.Pile(id,List.of(template),"",new BoardGeometry.Pose(0,0,0)));
        stack.set(DataComponents.MAX_STACK_SIZE,rules.stackLimit(copy.definition()));
        return stack;
    }
    public static String identity(ItemStack deck){return deck.getOrDefault(CollectionItems.DECK_ID.get(),"");}
    public static void identify(ItemStack deck){if(deck(deck)&&identity(deck).isEmpty())deck.set(CollectionItems.DECK_ID.get(),UUID.randomUUID().toString());}
    public static ItemStack emptyDeck(){
        var stack=new ItemStack(CollectionItems.DECK.get());identify(stack);stack.set(DataComponents.CONTAINER,ItemContainerContents.EMPTY);return stack;
    }
    public static ItemStack deck(CardCollection.Pile pile,DeckRules rules){
        if(pile.cards().size()>DeckRules.MAX_CARDS)throw new IllegalArgumentException("Deck exceeds physical capacity");
        var stack=emptyDeck();var slots=new ArrayList<ItemStack>();
        for(var copy:pile.cards()){
            var card=card(copy,rules);insert(slots,card,1);
        }
        write(stack,slots);
        if(!pile.name().isBlank())stack.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal(pile.name()));
        return stack;
    }
    public static final int MAX_SLOTS=256;
    public static List<ItemStack> slots(ItemStack deck){
        var slots=new ArrayList<>(deck.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).stream().toList());
        int extent=Math.clamp(deck.getOrDefault(CollectionItems.DECK_SLOTS.get(),slots.size()),slots.size(),MAX_SLOTS);
        while(slots.size()<extent)slots.add(ItemStack.EMPTY);
        return slots;
    }
    public static boolean compact(ItemStack deck){
        var slots=slots(deck);
        var occupied=slots.stream().filter(s->!s.isEmpty()).toList();
        if(occupied.size()==slots.size())return false;
        write(deck,occupied);
        return true;
    }
    public static void write(ItemStack deck,List<ItemStack> slots){
        if(slots.size()>MAX_SLOTS||slots.stream().anyMatch(s->!s.isEmpty()&&!card(s))||count(slots)>DeckRules.MAX_CARDS)throw new IllegalArgumentException("Invalid deck contents");
        deck.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(slots));
        deck.set(CollectionItems.DECK_SLOTS.get(),slots.size());
    }
    /** A deck with one occupied slot is exactly the contained vanilla card stack. */
    public static ItemStack unwrap(ItemStack item){
        if(!deck(item))return item;
        var occupied=slots(item).stream().filter(s->!s.isEmpty()).toList();
        return occupied.size()==1?occupied.getFirst().copy():item;
    }
    public static ItemStack takeLast(ItemStack deck){
        var items=slots(deck);
        for(int i=items.size()-1;i>=0;i--)if(!items.get(i).isEmpty()){var result=items.set(i,ItemStack.EMPTY);write(deck,items);return result;}
        return ItemStack.EMPTY;
    }
    public static ItemStack peekLast(ItemStack deck){return slots(deck).stream().filter(s->!s.isEmpty()).reduce((a,b)->b).orElse(ItemStack.EMPTY);}
    public static int count(List<ItemStack> slots){return slots.stream().mapToInt(ItemStack::getCount).sum();}
    /** Moves at most limit units; retains holes so a visible slot index stays stable. */
    public static int insert(List<ItemStack> slots,ItemStack source,int limit){
        int before=source.getCount(),remaining=Math.min(limit,Math.min(before,DeckRules.MAX_CARDS-count(slots)));
        for(var target:slots){
            if(remaining==0)break;
            if(!target.isEmpty()&&ItemStack.isSameItemSameComponents(target,source)){
                int move=Math.min(remaining,Math.max(0,target.getMaxStackSize()-target.getCount()));target.grow(move);source.shrink(move);remaining-=move;
            }
        }
        for(int i=0;remaining>0&&i<MAX_SLOTS;i++){
            if(i==slots.size())slots.add(ItemStack.EMPTY);
            if(!slots.get(i).isEmpty())continue;
            int move=Math.min(remaining,source.getMaxStackSize());slots.set(i,source.split(move));remaining-=move;
        }
        return before-source.getCount();
    }
    /** Presentation and battle assembly flatten only real contents, never a second collection. */
    public static CardCollection.Pile pile(ItemStack stack){
        if(card(stack))return stack.get(CollectionItems.CONTENTS.get());
        if(!deck(stack))return null;
        var cards=new ArrayList<CardCollection.Copy>();int slot=0;
        for(var item:slots(stack)){
            var copy=face(item);
            if(copy!=null)for(int i=0;i<item.getCount();i++)cards.add(new CardCollection.Copy(UUID.nameUUIDFromBytes((slot+":"+i+":"+copy.id()).getBytes(StandardCharsets.UTF_8)),copy.definition(),copy.finish(),copy.foilSeed()));
            slot++;
        }
        return cards.isEmpty()?null:new CardCollection.Pile(UUID.nameUUIDFromBytes("physical-deck".getBytes(StandardCharsets.UTF_8)),cards,stack.getHoverName().getString(),new BoardGeometry.Pose(0,0,0));
    }
    public static boolean canCombine(ItemStack target,ItemStack carried,net.minecraft.world.inventory.ClickAction action){
        return card(carried)&&(deck(target)||card(target)&&face(target)!=null&&face(carried)!=null&&
            (!ItemStack.isSameItemSameComponents(target,carried)||target.getCount()+(action==net.minecraft.world.inventory.ClickAction.SECONDARY?1:carried.getCount())>target.getMaxStackSize()));
    }
    public static boolean combine(ItemStack target,ItemStack carried,net.minecraft.world.inventory.Slot slot,net.minecraft.world.inventory.ClickAction action,net.minecraft.world.entity.player.Player player,net.minecraft.world.entity.SlotAccess access){
        if(!canCombine(target,carried,action)||!slot.mayPickup(player)||!slot.allowModification(player)
                ||!deck(target)&&!slot.mayPlace(emptyDeck()))return false;
        if(player instanceof net.minecraft.server.level.ServerPlayer server)com.ktkps.tobattle.server.InventoryDecks.combine(server,target,carried,slot,action,access);
        else applyCombine(target,carried,slot,action,access);
        return true;
    }
    /** Vanilla container prediction and authoritative execution share exactly the same item operation. */
    public static void applyCombine(ItemStack target,ItemStack carried,net.minecraft.world.inventory.Slot slot,net.minecraft.world.inventory.ClickAction action,net.minecraft.world.entity.SlotAccess access){
        int amount=action==net.minecraft.world.inventory.ClickAction.SECONDARY?1:carried.getCount();
        if(deck(target)){
            var contents=slots(target);insert(contents,carried,amount);write(target,contents);slot.setChanged();
        }else{
            var deck=emptyDeck();if(!slot.mayPlace(deck))return;
            var contents=new ArrayList<ItemStack>();var existing=target.copy();insert(contents,existing,existing.getCount());insert(contents,carried,amount);write(deck,contents);slot.set(deck);
        }
        access.set(carried.isEmpty()?ItemStack.EMPTY:carried);
    }
}
