package com.ktkps.tobattle.client.collection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;
import static com.ktkps.tobattle.client.collection.WorkspaceWindow.*;

/** One menu tree owns layout, enabled states and the pointer corridor to its submenu. */
final class WorkspaceMenu {
    record Item(String key,WorkspaceSkin.Icon icon,Runnable action,boolean enabled,boolean danger,String detail,List<Item> children){
        static Item action(String key,WorkspaceSkin.Icon icon,Runnable action,boolean enabled){return new Item(key,icon,action,enabled,false,"",List.of());}
        Item detail(String key){return new Item(this.key,icon,action,enabled,danger,key,children);}
        Item destructive(){return new Item(key,icon,action,enabled,true,detail,children);}
        static Item separator(){return new Item("",null,null,false,false,"",List.of());}
    }
    private record Panel(List<Item> items,int x,int y,int width,int height){}
    private final Font font;
    private Panel root,child;
    private int screenWidth,screenHeight,active=-1;
    WorkspaceMenu(Font font){this.font=font;}
    boolean open(){return root!=null;}
    void close(){root=child=null;active=-1;}
    private int rowHeight(Item item){return item.key.isEmpty()?7:item.detail.isEmpty()?24:36;}
    void show(List<Item> items,int x,int y,int width,int height){screenWidth=width;screenHeight=height;root=panel(items,x,y);child=null;active=-1;}
    private Panel panel(List<Item> items,int x,int y){
        int width=180,height=10;
        for(var item:items){height+=rowHeight(item);if(item.key.isEmpty())continue;width=Math.max(width,font.width(label(item.key))+48);if(!item.detail.isEmpty())width=Math.max(width,font.width(label(item.detail))+48);}
        width=Math.min(width,screenWidth-12);
        return new Panel(List.copyOf(items),Math.clamp(x,6,Math.max(6,screenWidth-width-6)),Math.clamp(y,WorkspaceSkin.BAR,Math.max(WorkspaceSkin.BAR,screenHeight-height-6)),width,height);
    }
    private int rowAt(Panel panel,double x,double y){if(panel==null||!at(x,y,panel.x,panel.y,panel.width,panel.height))return -1;int top=panel.y+5;for(int i=0;i<panel.items.size();i++){int height=rowHeight(panel.items.get(i));if(y>=top&&y<top+height)return panel.items.get(i).key.isEmpty()?-1:i;top+=height;}return -1;}
    private int rowTop(Panel panel,int index){int top=panel.y+5;for(int i=0;i<index;i++)top+=rowHeight(panel.items.get(i));return top;}
    void render(GuiGraphics g,int mx,int my){if(root==null)return;
        int over=rowAt(root,mx,my);if(over>=0){active=over;var item=root.items.get(over);if(item.children.isEmpty())child=null;else{var next=panel(item.children,root.x+root.width-1,rowTop(root,over)-5);if(next.x<root.x+root.width-1)next=panel(item.children,root.x-next.width+1,rowTop(root,over)-5);child=next;}}
        draw(g,root,mx,my,child!=null?active:-1);if(child!=null)draw(g,child,mx,my,-1);
    }
    private void draw(GuiGraphics g,Panel panel,int mx,int my,int parent){
        WorkspaceSkin.shadow(g,panel.x,panel.y,panel.width,panel.height);WorkspaceSkin.box(g,panel.x,panel.y,panel.width,panel.height,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
        int top=panel.y+5;
        for(int i=0;i<panel.items.size();i++){var item=panel.items.get(i);int height=rowHeight(item);
            if(item.key.isEmpty()){g.fill(panel.x+10,top+3,panel.x+panel.width-10,top+4,WorkspaceSkin.BORDER);top+=height;continue;}
            boolean hover=rowAt(panel,mx,my)==i||i==parent;int color=!item.enabled?WorkspaceSkin.FAINT:item.danger?WorkspaceSkin.DANGER:WorkspaceSkin.INK;
            if(hover)WorkspaceSkin.box(g,panel.x+4,top,panel.width-8,height,item.enabled?WorkspaceSkin.RAISED:WorkspaceSkin.SURFACE,WorkspaceSkin.RAISED);
            if(item.icon!=null)WorkspaceSkin.icon(g,item.icon,panel.x+12,top+(item.detail.isEmpty()?7:6),!item.enabled?WorkspaceSkin.FAINT:item.danger?WorkspaceSkin.DANGER:WorkspaceSkin.ACCENT);
            g.drawString(font,WorkspaceSkin.fit(font,label(item.key),panel.width-48),panel.x+31,top+(item.detail.isEmpty()?8:6),color,false);
            if(!item.detail.isEmpty())g.drawString(font,WorkspaceSkin.fit(font,label(item.detail),panel.width-48),panel.x+31,top+20,WorkspaceSkin.MUTED,false);
            if(!item.children.isEmpty())WorkspaceSkin.icon(g,WorkspaceSkin.Icon.RIGHT,panel.x+panel.width-19,top+8,WorkspaceSkin.MUTED);
            top+=height;
        }
    }
    void click(double x,double y,int button){
        if(root==null)return;Panel panel=child!=null&&rowAt(child,x,y)>=0?child:root;int row=rowAt(panel,x,y);
        if(button!=0||row<0){close();return;}var item=panel.items.get(row);if(!item.enabled)return;
        if(!item.children.isEmpty()){active=row;child=panel(item.children,root.x+root.width-1,rowTop(root,row)-5);return;}
        close();if(item.action!=null)item.action.run();
    }
}
