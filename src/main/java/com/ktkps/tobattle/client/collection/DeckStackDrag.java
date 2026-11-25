package com.ktkps.tobattle.client.collection;
import com.ktkps.tobattle.collection.CardItems;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.world.inventory.Slot;
import java.util.*;
/** Visits each empty slot once. Actual clicks use the screen's vanilla survival/creative route. */
public final class DeckStackDrag {
    private static AbstractContainerScreen<?> owner;private static final Set<Slot> visited=Collections.newSetFromMap(new IdentityHashMap<>());
    public static void listen(){NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e)->{if(owner!=null&&net.minecraft.client.Minecraft.getInstance().screen!=owner){owner=null;visited.clear();}});NeoForge.EVENT_BUS.addListener(DeckStackDrag::press);NeoForge.EVENT_BUS.addListener(DeckStackDrag::drag);NeoForge.EVENT_BUS.addListener(DeckStackDrag::release);}
    private static void press(ScreenEvent.MouseButtonPressed.Pre e){if(e.getButton()!=1||!(e.getScreen() instanceof AbstractContainerScreen<?> screen)||!CardItems.deck(screen.getMenu().getCarried())||DeckTooltip.blocks((int)e.getMouseX(),(int)e.getMouseY()))return;
        boolean empty=false;for(var slot:screen.getMenu().slots){int x=screen.getGuiLeft()+slot.x,y=screen.getGuiTop()+slot.y;if(slot.isActive()&&slot.getItem().isEmpty()&&e.getMouseX()>=x&&e.getMouseX()<x+16&&e.getMouseY()>=y&&e.getMouseY()<y+16){empty=true;break;}}
        if(!empty)return;owner=screen;visited.clear();e.setCanceled(true);visit(e.getMouseX(),e.getMouseY());}
    private static void drag(ScreenEvent.MouseDragged.Pre e){if(e.getScreen()==owner&&e.getMouseButton()==1){e.setCanceled(true);visit(e.getMouseX(),e.getMouseY());}}
    private static void release(ScreenEvent.MouseButtonReleased.Pre e){if(e.getScreen()==owner&&e.getButton()==1){e.setCanceled(true);owner=null;visited.clear();}}
    private static void visit(double x,double y){
        if(!CardItems.deck(owner.getMenu().getCarried())||DeckTooltip.blocks((int)x,(int)y))return;
        for(var slot:owner.getMenu().slots){int sx=owner.getGuiLeft()+slot.x,sy=owner.getGuiTop()+slot.y;
            if(slot.isActive()&&x>=sx&&x<sx+16&&y>=sy&&y<sy+16&&slot.getItem().isEmpty()&&visited.add(slot)){
                owner.mouseClicked(x,y,1);owner.mouseReleased(x,y,1);return;
            }
        }
    }
}
