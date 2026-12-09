package com.ktkps.tobattle.client.collection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.Locale;
import com.ktkps.tobattle.client.render.GuiRenderScope;

/** A translucent magnifier expands on hover; wheel adjustment is independent of its animation. */
final class WorkspaceZoom {
    private int right,y;
    private float expansion;
    private long frame;
    void resize(int width,int height){right=width-8;y=height-30;}
    private int width(){return 22+Math.round(42*expansion);}
    boolean contains(double mx,double my){return WorkspaceWindow.at(mx,my,right-width(),y,width(),22);}
    void render(GuiGraphics g,Font font,float value,String language,int mx,int my){
        long now=System.nanoTime();float dt=frame==0?0:Math.min(.1f,(now-frame)/1e9f);frame=now;
        expansion+=(contains(mx,my)?1-expansion:-expansion)*(1-(float)Math.exp(-dt*19));if(expansion<.001f)expansion=0;if(expansion>.999f)expansion=1;
        int width=width(),x=right-width;
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,9500);WorkspaceSkin.box(g,x,y,width,22,0x78191E33,0x80515E88);
            WorkspaceSkin.icon(g,WorkspaceSkin.Icon.SEARCH,x+7,y+7,0xBFE7ECFF);
            if(width>24){try(var clip=GuiRenderScope.clipLocal(g,x+22,y,width-23,22)){
                var format=java.text.NumberFormat.getPercentInstance(Locale.forLanguageTag(language.replace('_','-')));
                g.drawString(font,format.format(value),x+23,y+7,(Math.round(191*expansion)<<24)|0xE7ECFF,false);
            }}
        }
    }
}
