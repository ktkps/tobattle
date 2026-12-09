package com.ktkps.tobattle.client.collection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import com.ktkps.tobattle.network.CollectionProtocol;
import static com.ktkps.tobattle.client.collection.WorkspaceWindow.*;

/** Context, add, statistics and a single arrange command; zoom belongs to the screen corner. */
final class WorkspaceToolbar {
    enum Action{NONE,MOB,ADD,STATISTICS,ARRANGE}
    private record Rect(int x,int y,int w,int h){boolean contains(double x,double y){return at(x,y,this.x,this.y,w,h);}}
    private final Font font;
    private final MobPortraits portraits=new MobPortraits();
    private Rect mob,add,stats,arrange;
    private boolean compact;
    WorkspaceToolbar(Font font){this.font=font;}
    void resize(int width){
        compact=width<300;int addWidth=compact?24:82;
        int statistics=compact?24:104;
        int mobWidth=Math.max(48,Math.min(190,width-12-addWidth-statistics-24-12));int left=6;
        mob=new Rect(left,4,mobWidth,28);left+=mobWidth+4;
        add=new Rect(left,4,addWidth,28);left+=addWidth+4;
        stats=new Rect(left,4,statistics,28);arrange=new Rect(width-30,4,24,28);
    }
    int anchorX(Action action){return action==Action.ADD?add.x:mob.x;}
    Action hit(double x,double y){if(mob.contains(x,y))return Action.MOB;if(add.contains(x,y))return Action.ADD;if(stats.contains(x,y))return Action.STATISTICS;if(arrange.contains(x,y))return Action.ARRANGE;return Action.NONE;}
    void render(GuiGraphics g,int width,int height,int mx,int my,CollectionProtocol.MobType selected){
        g.fill(0,0,width,WorkspaceSkin.BAR,WorkspaceSkin.BACK);g.fill(0,WorkspaceSkin.BAR-1,width,WorkspaceSkin.BAR,WorkspaceSkin.BORDER);
        String name=selected==null?label("mobs.choose"):Component.translatable(selected.translationKey()).getString();
        WorkspaceSkin.box(g,mob.x,mob.y,mob.w,mob.h,mob.contains(mx,my)?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
        if(selected==null)WorkspaceSkin.icon(g,WorkspaceSkin.Icon.MOB,mob.x+9,mob.y+9,WorkspaceSkin.MUTED);else portraits.render(g,selected.id(),mob.x+3,mob.y+2,23,25,mx,my);
        int textX=mob.x+29,textWidth=mob.w-43;
        g.drawString(font,WorkspaceSkin.fit(font,name,textWidth),textX,mob.y+(mob.w>=110?5:10),WorkspaceSkin.INK,false);
        if(mob.w>=110)g.drawString(font,WorkspaceSkin.fit(font,label("workspace.mob_editor"),textWidth),textX,mob.y+17,WorkspaceSkin.MUTED,false);
        WorkspaceSkin.icon(g,WorkspaceSkin.Icon.DOWN,mob.x+mob.w-13,mob.y+10,WorkspaceSkin.MUTED);
        boolean addHovered=add.contains(mx,my);
        WorkspaceSkin.button(g,font,add.x,add.y,add.w,add.h,Component.empty(),addHovered,false);
        WorkspaceSkin.icon(g,WorkspaceSkin.Icon.ADD,add.x+8,add.y+10,addHovered?WorkspaceSkin.ACCENT:WorkspaceSkin.MUTED);
        if(!compact)g.drawString(font,WorkspaceSkin.fit(font,label("workspace.add"),add.w-28),add.x+24,add.y+10,WorkspaceSkin.INK,false);
        WorkspaceSkin.button(g,font,stats.x,stats.y,stats.w,stats.h,Component.empty(),stats.contains(mx,my),false);
        WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CHART,stats.x+7,stats.y+9,WorkspaceSkin.MUTED);
        if(!compact)g.drawString(font,WorkspaceSkin.fit(font,label("toolbar.statistics"),stats.w-28),stats.x+22,stats.y+10,WorkspaceSkin.INK,false);
        WorkspaceSkin.button(g,font,arrange.x,arrange.y,arrange.w,arrange.h,Component.empty(),arrange.contains(mx,my),false);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.ARRANGE,arrange.x+8,arrange.y+9,WorkspaceSkin.MUTED);
        if(mob.contains(mx,my))WorkspaceSkin.tooltip(g,font,Component.literal(name),mx,my,width,height);
        else if(add.contains(mx,my)&&compact)WorkspaceSkin.tooltip(g,font,text("workspace.add"),mx,my,width,height);
        else if(stats.contains(mx,my)&&compact)WorkspaceSkin.tooltip(g,font,text("toolbar.statistics"),mx,my,width,height);
        else if(arrange.contains(mx,my))WorkspaceSkin.tooltip(g,font,text("arrange"),mx,my,width,height);
    }
}
