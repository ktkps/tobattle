package com.ktkps.tobattle.client.collection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import com.ktkps.tobattle.client.render.GuiRenderScope;

/** One desktop window owns its widgets and content input, never the cards below it. */
abstract class WorkspaceWindow {
    final String id;
    int x=24,y=42,width=340,height=230;
    int viewportWidth=640,viewportHeight=360;
    static final int HEADER=24;
    boolean open,maximized,positioned;
    WorkspaceWindowGeometry.Rect restored;
    final net.minecraft.client.gui.Font font=Minecraft.getInstance().font;
    EditBox search;
    WorkspaceWindow(String id){this.id=id;}
    static Component text(String key,Object...args){return Component.translatable("admin.tobattle."+key,args);}
    static String label(String key,Object...args){return text(key,args).getString();}
    boolean contains(double mx,double my){return open&&mx>=x&&mx<x+width&&my>=y&&my<y+height;}
    WorkspaceWindowGeometry.Rect bounds(){return new WorkspaceWindowGeometry.Rect(x,y,width,height);}
    void bounds(WorkspaceWindowGeometry.Rect value){x=value.x();y=value.y();width=value.width();height=value.height();}
    int minimumWidth(){return id.equals("statistics")?320:260;}
    int minimumHeight(){return id.equals("statistics")?210:180;}
    int resizeAt(double mx,double my){return open&&!maximized?WorkspaceWindowGeometry.edges(bounds(),mx,my):0;}
    void constrain(int screenWidth,int screenHeight){
        viewportWidth=screenWidth;viewportHeight=screenHeight;
        bounds(maximized?WorkspaceWindowGeometry.maximized(screenWidth,screenHeight):WorkspaceWindowGeometry.recover(bounds(),screenWidth,screenHeight,minimumWidth(),minimumHeight()));
    }
    void toggleMaximized(int screenWidth,int screenHeight){
        blur();if(maximized){maximized=false;if(restored!=null)bounds(restored);}else{restored=bounds();maximized=true;}constrain(screenWidth,screenHeight);
    }
    boolean persistent(){return true;}
    Component headerTitle(){return text("window."+id);}
    Component headerBadge(){return Component.empty();}
    void render(GuiGraphics g,int mx,int my,boolean focused){
        WorkspaceSkin.shadow(g,x,y,width,height);WorkspaceSkin.box(g,x,y,width,height,WorkspaceSkin.PANEL,focused?WorkspaceSkin.BORDER:0xFF333D60);
        g.fill(x+2,y+HEADER,x+width-2,y+height-2,WorkspaceSkin.BACK);
        g.fill(x+3,y+1,x+width-3,y+2,focused?0xFF7C85B8:0xFF424E75);g.fill(x+2,y+HEADER-1,x+width-2,y+HEADER,WorkspaceSkin.EDGE);
        g.fill(x+1,y+5,x+3,y+HEADER-5,focused?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);
        WorkspaceSkin.icon(g,WorkspaceSkin.windowIcon(id),x+10,y+8,focused?WorkspaceSkin.ACCENT:WorkspaceSkin.MUTED);
        var badge=headerBadge();int badgeWidth=badge.getString().isEmpty()?0:font.width(badge)+12;
        g.drawString(font,WorkspaceSkin.fit(font,headerTitle().getString(),Math.max(12,width-88-badgeWidth)),x+28,y+8,WorkspaceSkin.INK,false);
        if(badgeWidth>0){WorkspaceSkin.box(g,x+width-50-badgeWidth,y+5,badgeWidth,14,WorkspaceSkin.SURFACE,WorkspaceSkin.BORDER);g.drawCenteredString(font,badge,x+width-50-badgeWidth/2,y+8,WorkspaceSkin.MUTED);}
        boolean close=at(mx,my,x+width-22,y+3,19,18),maximize=at(mx,my,x+width-43,y+3,20,18);
        if(close)WorkspaceSkin.box(g,x+width-22,y+3,19,18,0xFF56344E,0xFF9D688F);
        if(maximize)WorkspaceSkin.box(g,x+width-43,y+3,20,18,WorkspaceSkin.RAISED,WorkspaceSkin.BORDER);
        WorkspaceSkin.icon(g,maximized?WorkspaceSkin.Icon.RESTORE:WorkspaceSkin.Icon.MAXIMIZE,x+width-37,y+8,WorkspaceSkin.MUTED);
        WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CLOSE,x+width-17,y+8,close?WorkspaceSkin.DANGER:WorkspaceSkin.MUTED);
        for(int i=0;i<3;i++)g.fill(x+width-4-i*3,y+height-4,x+width-3-i*3,y+height-3,WorkspaceSkin.BORDER);
        int edge=resizeAt(mx,my);if(edge!=0)WorkspaceSkin.resizeGlow(g,x,y,width,height,edge,mx,my);
        try(var clip=GuiRenderScope.clipLocal(g,x+2,y+HEADER+1,width-4,height-HEADER-4)){content(g,mx,my);}
        overlay(g,mx,my);
        if(maximize)WorkspaceSkin.tooltip(g,font,text(maximized?"window.restore":"window.maximize"),mx,my,viewportWidth,viewportHeight);
        else if(close)WorkspaceSkin.tooltip(g,font,text("workspace.close"),mx,my,viewportWidth,viewportHeight);
    }
    EditBox search(String key){var field=new EditBox(font,0,0,100,18,text(key));field.setHint(text(key));field.setMaxLength(128);field.setBordered(false);field.setTextColor(WorkspaceSkin.INK);field.setTextColorUneditable(WorkspaceSkin.MUTED);return field;}
    void renderSearch(GuiGraphics g,int mx,int my,int reserved){
        int w=Math.max(50,width-20-reserved);WorkspaceSkin.box(g,x+10,y+30,w,22,WorkspaceSkin.PANEL,search.isFocused()?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);
        WorkspaceSkin.icon(g,WorkspaceSkin.Icon.SEARCH,x+17,y+37,WorkspaceSkin.FAINT);
        search.setX(x+31);search.setY(y+37);search.setWidth(Math.max(20,w-28));search.render(g,mx,my,0);
    }
    boolean searchClick(double mx,double my,int button){
        if(search==null)return false;boolean hit=at(mx,my,x+10,y+30,search.getWidth()+28,22);search.setFocused(hit);if(hit)search.mouseClicked(mx,my,button);return hit;
    }
    void blur(){if(search!=null)search.setFocused(false);}
    boolean key(int key,int scan,int modifiers){return search!=null&&search.isFocused()&&search.keyPressed(key,scan,modifiers);}
    boolean character(char c,int modifiers){return search!=null&&search.isFocused()&&search.charTyped(c,modifiers);}
    boolean typing(){return search!=null&&search.isFocused();}
    void button(GuiGraphics g,int bx,int by,int bw,String key,boolean hover){buttonText(g,bx,by,bw,text(key),hover);}
    void buttonText(GuiGraphics g,int bx,int by,int bw,Component title,boolean hover){WorkspaceSkin.button(g,font,bx,by,bw,18,title,hover,false);}

    static boolean at(double mx,double my,int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    abstract void content(GuiGraphics g,int mx,int my);
    abstract void click(double mx,double my,int button);
    boolean closeOverlay(){return false;}
    void overlay(GuiGraphics g,int mx,int my){}
    boolean overlayContains(double mx,double my){return false;}
    boolean dismissOverlay(double mx,double my){return false;}
    void cancelPointer(){}
    void move(double mx,double my){}
    void release(double mx,double my,int button){}
    void scroll(double mx,double my,double amount){}
}
