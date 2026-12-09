package com.ktkps.tobattle.collection;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** One vanilla menu owns the cursor, player slots, deck slots and their synchronization. */
public final class DeckTransferMenu extends AbstractContainerMenu {
    public final int source,extent;
    private final Inventory inventory;
    private final ItemStack original;
    private final SimpleContainer contents;
    private boolean loading=true;
    private int used;
    public int visibleSlots(){observeExtent();return Math.min(extent,used+1);}
    private void observeExtent(){for(int i=0;i<extent;i++)if(!contents.getItem(i).isEmpty())used=Math.max(used,i+1);}
    public DeckTransferMenu(int id,Inventory inventory,int source,int extent,ItemStack original){
        super(null,id);this.inventory=inventory;this.source=source;this.extent=extent;this.original=original;
        contents=new SimpleContainer(extent){@Override public void setChanged(){super.setChanged();persist();}};
        if(original!=null){var stored=CardItems.slots(original);used=stored.size();for(int i=0;i<stored.size();i++)contents.setItem(i,stored.get(i));}
        for(int i=0;i<extent;i++)addSlot(deckSlot(i));
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)playerSlot(col+(row+1)*9,8+col*18,84+row*18);
        for(int col=0;col<9;col++)playerSlot(col,8+col*18,142);
        loading=false;
    }
    private Slot deckSlot(final int address){return new Slot(contents,address,0,0){
        @Override public boolean isActive(){return address<visibleSlots();}
        @Override public boolean mayPlace(ItemStack item){return CardItems.card(item)&&total()-getItem().getCount()<DeckRules.MAX_CARDS;}
        @Override public int getMaxStackSize(ItemStack item){return Math.min(item.getMaxStackSize(),Math.max(0,DeckRules.MAX_CARDS-total()+getItem().getCount()));}
    };}
    private void playerSlot(int index,int x,int y){final int inventoryAddress=index;addSlot(new Slot(inventory,index,x,y){@Override public boolean mayPickup(Player p){return inventoryAddress!=DeckTransferMenu.this.source;}@Override public boolean mayPlace(ItemStack s){return inventoryAddress!=DeckTransferMenu.this.source;}});}
    public int cardCount(){return total();}
    private int total(){int n=0;for(int i=0;i<contents.getContainerSize();i++)n+=contents.getItem(i).getCount();return n;}
    private void persist(){if(loading||original==null)return;observeExtent();var list=new ArrayList<ItemStack>();for(int i=0;i<used;i++)list.add(contents.getItem(i));CardItems.write(original,list);inventory.setChanged();}
    @Override public boolean stillValid(Player player){return original==null||inventory.getItem(source)==original&&player.isAlive();}
    @Override public ItemStack quickMoveStack(Player player,int index){
        var slot=slots.get(index);if(!slot.hasItem()||!slot.mayPickup(player))return ItemStack.EMPTY;
        var item=slot.getItem();var copy=item.copy();
        if(index<extent){if(!moveItemStackTo(item,extent,slots.size(),true))return ItemStack.EMPTY;}
        else{if(!CardItems.card(item)||!moveItemStackTo(item,0,extent,false))return ItemStack.EMPTY;}
        if(item.isEmpty())slot.set(ItemStack.EMPTY);else slot.setChanged();slot.onTake(player,item);return copy;
    }
    @Override public void removed(Player player){super.removed(player);persist();}
    public ItemStack deck(){return inventory.getItem(source);}
}
