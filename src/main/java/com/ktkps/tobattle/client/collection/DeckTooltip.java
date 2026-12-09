package com.ktkps.tobattle.client.collection;
import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CardInventoryNetwork.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
/** A single pinned tooltip session on the original screen. Inventory ownership is never predicted here. */
public final class DeckTooltip {
    private static AbstractContainerScreen<?> owner;
    private static Slot source;
    private static AbstractContainerMenu parent;
    private static UUID token;
    private static int sequence,scroll,pressed=-1;
    private record SlotClick(int index, int button, boolean shift, ItemStack expected) {}
    private static SlotClick queuedClick;
    private static Screen pressedOwner;
    private static boolean pending,nested,pinned,dragging,refreshing;
    private static int dragX,dragY;
    private static ItemStack confirmed=ItemStack.EMPTY;
    private static DeckTooltipLayout layout;
    public static void listen(){
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e)->{if(owner!=null&&Minecraft.getInstance().screen!=owner)close();});
        com.ktkps.tobattle.network.CardInventoryNetwork.install(p->{if(p.token().equals(token)&&p.sequence()==sequence){if(!p.accepted()){close();return;}confirmed=p.deck();if(!refreshing){source.set(p.deck().copy());parent.setCarried(p.cursor().copy());}refreshing=false;pending=false;if(!CardItems.deck(confirmed)){close();return;}if(queuedClick!=null){var click=queuedClick;queuedClick=null;sendClick(click);}}});
        NeoForge.EVENT_BUS.addListener(DeckTooltip::update);NeoForge.EVENT_BUS.addListener(DeckTooltip::render);
        NeoForge.EVENT_BUS.addListener(DeckTooltip::click);NeoForge.EVENT_BUS.addListener(DeckTooltip::release);
        NeoForge.EVENT_BUS.addListener(DeckTooltip::drag);NeoForge.EVENT_BUS.addListener(DeckTooltip::wheel);NeoForge.EVENT_BUS.addListener(DeckTooltip::key);
    }
    public static boolean blocks(int x,int y){return !nested&&owner==Minecraft.getInstance().screen&&layout!=null&&layout.contains(x,y);}
    private static void send(int action,int index,int button,boolean shift){PacketDistributor.sendToServer(new Input(token,parent.containerId,source.index,sequence,action,index,button,shift,parent.getCarried().copy(),ItemStack.EMPTY));}
    private static void close(){if(token!=null&&Minecraft.getInstance().getConnection()!=null)send(2,-1,0,false);token=null;owner=null;source=null;parent=null;layout=null;confirmed=ItemStack.EMPTY;pending=false;queuedClick=null;scroll=0;pinned=false;dragging=false;refreshing=false;}
    private static void update(ScreenEvent.Render.Pre e){
        if(!(e.getScreen() instanceof AbstractContainerScreen<?> screen)){close();return;}
        if(owner!=null&&owner!=screen)close();var mc=Minecraft.getInstance();if(mc.player==null){close();return;}
        var menu=screen instanceof CreativeModeInventoryScreen?mc.player.inventoryMenu:mc.player.containerMenu;
        Slot candidate=null;int sx=0,sy=0;
        for(var visual:screen.getMenu().slots){
            int vx=screen.getGuiLeft()+visual.x,vy=screen.getGuiTop()+visual.y;
            if(source!=null&&visual.container==source.container&&visual.getSlotIndex()==source.getSlotIndex()){sx=vx;sy=vy;}
            if(visual.isActive()&&CardItems.deck(visual.getItem())&&e.getMouseX()>=vx-1&&e.getMouseX()<vx+17&&e.getMouseY()>=vy-1&&e.getMouseY()<vy+17){
                candidate=menu.slots.stream().filter(s->s.container==visual.container&&s.getSlotIndex()==visual.getSlotIndex()).findFirst().orElse(null);
            }
        }
        if(token!=null&&(menu!=parent||!CardItems.deck(source.getItem())||!pinned&&layout!=null&&!layout.connected(e.getMouseX(),e.getMouseY(),sx,sy)))close();
        if(token!=null&&!pending){
            if(!CardItems.identity(confirmed).equals(CardItems.identity(source.getItem())))close();
            else if(!java.util.Objects.equals(source.getItem().get(net.minecraft.core.component.DataComponents.CONTAINER),confirmed.get(net.minecraft.core.component.DataComponents.CONTAINER))||source.getItem().getOrDefault(CollectionItems.DECK_SLOTS.get(),0)!=confirmed.getOrDefault(CollectionItems.DECK_SLOTS.get(),0)||!source.getItem().getHoverName().equals(confirmed.getHoverName())){
                sequence++;pending=true;refreshing=true;send(3,-1,0,false);
            }
        }
        if(token==null){
            if(candidate==null||candidate.container!=mc.player.getInventory())return;
            owner=screen;parent=menu;source=candidate;token=UUID.randomUUID();sequence=0;pending=true;confirmed=source.getItem().copy();send(0,-1,0,false);
            for(var v:screen.getMenu().slots)if(v.container==source.container&&v.getSlotIndex()==source.getSlotIndex()){sx=screen.getGuiLeft()+v.x;sy=screen.getGuiTop()+v.y;break;}
        }
        var items=CardItems.slots(confirmed);String label=confirmed.getHoverName().getString()+" • "+CardItems.count(items);
        layout=DeckTooltipLayout.create(sx,sy,screen.width,screen.height,Math.min(CardItems.MAX_SLOTS,items.size()+1),mc.font.width(label)+16,scroll,layout);scroll=layout.scroll();
    }
    private static void render(ScreenEvent.Render.Post e){
        if(e.getScreen()!=owner||layout==null)return;var g=e.getGuiGraphics();var mc=Minecraft.getInstance();var items=CardItems.slots(confirmed);int selected=layout.slotAt(e.getMouseX(),e.getMouseY());
        g.pose().pushPose();g.pose().translate(0,0,500);
        try{
            net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil.renderTooltipBackground(g,layout.x()+3,layout.y()+3,layout.width()-6,layout.height()-6,0);
            String suffix=" • "+CardItems.count(items);
            var name=mc.font.substrByWidth(confirmed.getHoverName(),layout.width()-22-mc.font.width(suffix));
            g.drawString(mc.font,net.minecraft.locale.Language.getInstance().getVisualOrder(name),layout.x()+3,layout.y()+4,0xfff0e8f3,false);
            g.drawString(mc.font,suffix,layout.x()+3+mc.font.width(name),layout.y()+4,pending?0xff9d91a8:0xffc9bbd8,false);
            int pinX=layout.x()+layout.width()-13,pinY=layout.y()+5,pinColor=pinned?0xffefc679:0xffa79caf;
            if(layout.pinAt(e.getMouseX(),e.getMouseY()))g.fill(pinX-2,pinY-2,pinX+9,pinY+9,0x405d4b70);
            g.fill(pinX+1,pinY,pinX+6,pinY+2,pinColor);g.fill(pinX+2,pinY+2,pinX+5,pinY+4,pinColor);g.fill(pinX,pinY+4,pinX+7,pinY+5,pinColor);g.fill(pinX+3,pinY+5,pinX+4,pinY+8,pinColor);
            g.fill(layout.x()+3,layout.y()+14,layout.x()+layout.width()-3,layout.y()+15,0x405d4b70);
            for(int i=0;i<layout.rows()*layout.columns();i++){
                int index=layout.scroll()*layout.columns()+i;if(index>=layout.size())break;int x=layout.slotX(i),y=layout.slotY(i);
                g.blitSprite(ResourceLocation.withDefaultNamespace("container/bundle/slot"),x,y,18,20);
                if(index<items.size()&&!items.get(index).isEmpty()){g.renderItem(items.get(index),x+1,y+1);g.renderItemDecorations(mc.font,items.get(index),x+1,y+1);}
                if(index==selected)g.fill(x+1,y+1,x+17,y+17,0x60ffffff);
            }
            int totalRows=(layout.size()+layout.columns()-1)/layout.columns();
            if(totalRows>layout.rows()){int track=layout.height()-20,thumb=Math.max(3,track*layout.rows()/totalRows),offset=(track-thumb)*layout.scroll()/Math.max(1,totalRows-layout.rows());g.fill(layout.x()+layout.width()-2,layout.y()+17+offset,layout.x()+layout.width()-1,layout.y()+17+offset+thumb,0xffb29ccb);}
            if(selected>=0&&selected<items.size()&&!items.get(selected).isEmpty()&&parent.getCarried().isEmpty()){nested=true;try{g.renderTooltip(mc.font,items.get(selected),e.getMouseX(),e.getMouseY());}finally{nested=false;}}
            if(!parent.getCarried().isEmpty()&&layout.contains(e.getMouseX(),e.getMouseY())){g.pose().translate(0,0,200);g.renderItem(parent.getCarried(),e.getMouseX()-8,e.getMouseY()-8);g.renderItemDecorations(mc.font,parent.getCarried(),e.getMouseX()-8,e.getMouseY()-8);}
        }finally{g.pose().popPose();}
    }
    private static void click(ScreenEvent.MouseButtonPressed.Pre e){if(e.getScreen()!=owner||layout==null||!layout.contains(e.getMouseX(),e.getMouseY()))return;e.setCanceled(true);pressed=e.getButton();pressedOwner=e.getScreen();if(pressed==0&&layout.pinAt(e.getMouseX(),e.getMouseY())){pinned=!pinned;return;}
        if(pressed==0&&pinned&&layout.headerAt(e.getMouseX(),e.getMouseY())){dragging=true;dragX=(int)e.getMouseX();dragY=(int)e.getMouseY();return;}
        int index=layout.slotAt(e.getMouseX(),e.getMouseY());if(index<0||pressed>1)return;var items=CardItems.slots(confirmed);
        var click=new SlotClick(index,pressed,Screen.hasShiftDown(),index<items.size()?items.get(index).copy():ItemStack.EMPTY);
        if(pending){if(queuedClick==null)queuedClick=click;return;}
        sendClick(click);
    }
    private static void sendClick(SlotClick click){
        sequence++;
        pending=true;
        PacketDistributor.sendToServer(new Input(token,parent.containerId,source.index,sequence,1,
                click.index(),click.button(),click.shift(),parent.getCarried().copy(),click.expected()));
    }
    private static void release(ScreenEvent.MouseButtonReleased.Pre e){if(e.getScreen()==pressedOwner&&e.getButton()==pressed){e.setCanceled(true);pressed=-1;pressedOwner=null;dragging=false;}else if(e.getScreen()==owner&&layout!=null&&layout.contains(e.getMouseX(),e.getMouseY()))e.setCanceled(true);}
    private static void drag(ScreenEvent.MouseDragged.Pre e){if(e.getScreen()==owner&&dragging&&layout!=null){e.setCanceled(true);int x=(int)e.getMouseX(),y=(int)e.getMouseY();layout=layout.move(x-dragX,y-dragY,owner.width,owner.height);dragX=x;dragY=y;return;}if(e.getScreen()==pressedOwner&&pressed>=0||e.getScreen()==owner&&layout!=null&&layout.contains(e.getMouseX(),e.getMouseY()))e.setCanceled(true);}
    private static void wheel(ScreenEvent.MouseScrolled.Pre e){if(e.getScreen()==owner&&layout!=null&&layout.contains(e.getMouseX(),e.getMouseY())){e.setCanceled(true);scroll+=e.getScrollDeltaY()>0?-1:1;}}
    private static void key(ScreenEvent.KeyPressed.Pre e){if(e.getScreen()==owner&&layout!=null){var mc=Minecraft.getInstance();int x=(int)(mc.mouseHandler.xpos()*mc.getWindow().getGuiScaledWidth()/mc.getWindow().getScreenWidth()),y=(int)(mc.mouseHandler.ypos()*mc.getWindow().getGuiScaledHeight()/mc.getWindow().getScreenHeight());if(layout.contains(x,y)&&e.getKeyCode()!=256&&!mc.options.keyInventory.matches(e.getKeyCode(),e.getScanCode()))e.setCanceled(true);}}
}
