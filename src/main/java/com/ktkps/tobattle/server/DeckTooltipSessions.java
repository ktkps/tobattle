package com.ktkps.tobattle.server;
import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CardInventoryNetwork.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
/** Binds ordered requests to one live source item and parent menu. Vanilla executes every transfer. */
public final class DeckTooltipSessions {
    private static final Map<ServerPlayer,Session> SESSIONS=new WeakHashMap<>();
    private static final class Session{
        final UUID token;final AbstractContainerMenu parent;ItemStack deck;final String identity;final int host;DeckTransferMenu transfer;int next=1;long touched;Object expectedContents;int expectedExtent;
        void remember(){expectedContents=deck.get(net.minecraft.core.component.DataComponents.CONTAINER);expectedExtent=deck.getOrDefault(CollectionItems.DECK_SLOTS.get(),0);}
        Session(ServerPlayer p,Input input){token=input.token();parent=p.containerMenu;host=input.host();deck=parent.getSlot(host).getItem();CardItems.identify(deck);identity=CardItems.identity(deck);transfer=new DeckTransferMenu(0,p.getInventory(),parent.getSlot(host).getSlotIndex(),CardItems.MAX_SLOTS,deck);touched=p.server.getTickCount();remember();}
        boolean valid(ServerPlayer p){return p.containerMenu==parent&&host<parent.slots.size()&&CardItems.deck(parent.getSlot(host).getItem())&&identity.equals(CardItems.identity(parent.getSlot(host).getItem()))&&parent.stillValid(p)&&p.isAlive()&&!BattleSessions.contains(p)&&p.server.getTickCount()-touched<18000;}
    }
    public static void submit(ServerPlayer player,Input input){PacketDistributor.sendToPlayer(player,execute(player,input));}
    public static Snapshot execute(ServerPlayer player,Input input){
        var result=executeAction(player,input);
        // Creative owns its cursor locally; never leave a second server cursor to be returned on close.
        if(result.accepted()&&player.isCreative())player.containerMenu.setCarried(ItemStack.EMPTY);
        return result;
    }
    private static Snapshot executeAction(ServerPlayer player,Input input){
        if(input.action()==0){
            var menu=player.containerMenu;
            if(input.sequence()!=0||menu.containerId!=input.menu()||input.host()<0||input.host()>=menu.slots.size()||!menu.stillValid(player)||!player.isAlive()||BattleSessions.contains(player)){return result(player,input,false,ItemStack.EMPTY);}
            var slot=menu.getSlot(input.host());
            if(slot.container!=player.getInventory()||!slot.mayPickup(player)||!slot.allowModification(player)||!CardItems.deck(slot.getItem())){return result(player,input,false,ItemStack.EMPTY);}
            var single=CardItems.unwrap(slot.getItem());
            if(single!=slot.getItem()){slot.set(single);if(player.isCreative())menu.setCarried(input.cursor().copy());menu.broadcastChanges();return result(player,input,true,single);}
            // Slot indices remain stable while a tooltip is open. Normalize stored holes only for a new session.
            if(CardItems.compact(single))slot.setChanged();
            var session=new Session(player,input);SESSIONS.put(player,session);if(player.isCreative())menu.setCarried(input.cursor().copy());menu.broadcastChanges();return result(player,input,true,session.deck);
        }
        var s=SESSIONS.get(player);
        if(s==null||!s.token.equals(input.token())){return result(player,input,false,ItemStack.EMPTY);}
        if(input.action()==2){SESSIONS.remove(player);return result(player,input,true,s.deck);}
        if(!s.valid(player)||input.menu()!=s.parent.containerId||input.host()!=s.host||input.sequence()!=s.next||(input.action()!=1&&input.action()!=3)||input.action()==1&&(input.slot()<0||input.slot()>=CardItems.MAX_SLOTS||input.button()<0||input.button()>1)){SESSIONS.remove(player);return result(player,input,false,ItemStack.EMPTY);}
        var current=s.parent.getSlot(s.host).getItem();
        boolean changed=current!=s.deck||!Objects.equals(s.expectedContents,current.get(net.minecraft.core.component.DataComponents.CONTAINER))||s.expectedExtent!=current.getOrDefault(CollectionItems.DECK_SLOTS.get(),0);
        if(changed){s.deck=current;s.transfer=new DeckTransferMenu(0,player.getInventory(),s.parent.getSlot(s.host).getSlotIndex(),CardItems.MAX_SLOTS,current);s.remember();}
        if(player.isCreative())s.parent.setCarried(input.cursor().copy());
        if(input.action()==3||input.slot()>=s.transfer.visibleSlots()||!ItemStack.matches(input.expected(),s.transfer.getSlot(input.slot()).getItem())){s.next++;s.touched=player.server.getTickCount();s.parent.broadcastChanges();return result(player,input,true,current);}
        s.next++;s.touched=player.server.getTickCount();
        s.transfer.setCarried(s.parent.getCarried());s.parent.setCarried(ItemStack.EMPTY);
        try{s.transfer.clicked(input.slot(),input.button(),input.shift()?ClickType.QUICK_MOVE:ClickType.PICKUP,player);}
        finally{s.parent.setCarried(s.transfer.getCarried());s.transfer.setCarried(ItemStack.EMPTY);s.parent.broadcastChanges();}
        var remaining=CardItems.unwrap(s.deck);
        if(remaining!=s.deck){s.parent.getSlot(s.host).set(remaining);SESSIONS.remove(player);s.parent.broadcastChanges();return result(player,input,true,remaining);}
        s.remember();return result(player,input,true,s.deck);
    }
    private static Snapshot result(ServerPlayer player,Input input,boolean accepted,ItemStack deck){return new Snapshot(input.token(),input.sequence(),accepted,deck.copy(),player.containerMenu.getCarried().copy());}
    public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e){if(e.getEntity() instanceof ServerPlayer p)SESSIONS.remove(p);}
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent e){SESSIONS.clear();}
}
