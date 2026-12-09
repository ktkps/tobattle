package com.ktkps.tobattle.client.collection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.IntConsumer;
import static com.ktkps.tobattle.client.collection.WorkspaceWindow.at;

/** Scrollable selection popup shared by catalogue and analytics forms. A value is committed once on click. */
final class WorkspaceSelect {
    record Option(int value,Component title){}
    private final Font font;
    private List<Option> options=List.of();
    private IntConsumer select;
    private int x,y,width,rows,first,selected;
    WorkspaceSelect(Font font){this.font=font;}
    boolean open(){return !options.isEmpty();}
    void close(){options=List.of();select=null;}
    void show(List<Option> choices,int value,int anchorX,int anchorY,int anchorWidth,int sw,int sh,IntConsumer callback){
        options=List.copyOf(choices);if(options.isEmpty())return;selected=value;select=callback;
        int below=Math.max(18,sh-anchorY-4),above=Math.max(18,anchorY-20-WorkspaceSkin.BAR-4);boolean down=below>=above;
        rows=Math.max(1,Math.min(options.size(),(down?below:above)/20));
        width=Math.min(sw-8,Math.max(anchorWidth,options.stream().mapToInt(o->font.width(o.title)+34).max().orElse(100)));
        x=Math.clamp(anchorX,4,Math.max(4,sw-width-4));y=down?anchorY:anchorY-20-rows*20;
        int index=0;for(int i=0;i<options.size();i++)if(options.get(i).value==value){index=i;break;}first=Math.clamp(index-2,0,Math.max(0,options.size()-rows));
    }
    boolean contains(double mx,double my){return open()&&at(mx,my,x,y,width,rows*20);}
    void click(double mx,double my){if(!contains(mx,my))return;var option=options.get(first+(int)(my-y)/20);var callback=select;close();callback.accept(option.value);}
    void scroll(double amount){if(open())first=Math.clamp(first-(int)Math.signum(amount),0,Math.max(0,options.size()-rows));}
    void render(GuiGraphics g,int mx,int my){if(!open())return;
        try(var pose=com.ktkps.tobattle.client.render.GuiRenderScope.pose(g)){
            g.pose().translate(0,0,180);WorkspaceSkin.shadow(g,x,y,width,rows*20);WorkspaceSkin.box(g,x,y,width,rows*20,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
            for(int i=0;i<rows;i++){var option=options.get(first+i);int top=y+i*20;boolean hover=at(mx,my,x,top,width,20),chosen=option.value==selected;
                if(hover||chosen)g.fill(x+2,top+1,x+width-2,top+19,hover?WorkspaceSkin.RAISED:WorkspaceSkin.SURFACE);
                if(chosen)WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CHECK,x+7,top+6,WorkspaceSkin.ACCENT);
                g.drawString(font,WorkspaceSkin.fit(font,option.title.getString(),width-32),x+22,top+6,chosen?WorkspaceSkin.INK:WorkspaceSkin.MUTED,false);
            }
            if(options.size()>rows){int thumb=Math.max(8,rows*20*rows/options.size()),top=y+(rows*20-thumb)*first/Math.max(1,options.size()-rows);g.fill(x+width-4,top,x+width-2,top+thumb,WorkspaceSkin.ACCENT);}
        }
    }
}
