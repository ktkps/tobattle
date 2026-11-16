package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;

/** Public-state badges and their exact card-local rectangles. No state or effect inference. */
public final class CardMarkers {
    public record Badge(Battle.Keyword keyword,CardTextLayout.Rect bounds){}
    private CardMarkers(){}
    public static List<Badge> layout(Battle.Face face,Battle.Stats stats){
        return layout(face==null?List.of():face.keywords().stream().filter(k->k.active(stats)).toList(),6,36,122,2);
    }
    public static List<Badge> layout(List<Battle.Keyword> markers){return layout(markers,6,36,122,2);}
    private static List<Badge> layout(List<Battle.Keyword> markers,int top,int height,int center,int maxColumns){
        if(markers.isEmpty())return List.of();int columns=Math.min(maxColumns,markers.size()),rows=(markers.size()+columns-1)/columns;float size=Math.min(18,height/(float)rows);var result=new ArrayList<Badge>();
        for(int i=0;i<markers.size();i++)result.add(new Badge(markers.get(i),new CardTextLayout.Rect(center-columns*size/2+(i%columns)*size,top+(i/columns)*size,size,size)));
        return List.copyOf(result);
    }
    static float symbolScale(CardTextLayout.Rect bounds,int textWidth,int lineHeight){
        return Math.min(bounds.width()*.8f/Math.max(1,textWidth),bounds.height()*.8f/Math.max(1,lineHeight));
    }
    public static void render(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,float opacity){render(g,font,layout(face,stats),opacity);}
    public static void render(GuiGraphics g,Font font,List<Badge> badges,float opacity){
        for(var badge:badges){var rect=badge.bounds();var keyword=badge.keyword();int alpha=(int)(Math.clamp(opacity,0,1)*220);
            try(var pose=GuiRenderScope.pose(g)){
                float scale=symbolScale(rect,font.width(keyword.symbol()),font.lineHeight);
                g.pose().translate(rect.x()+rect.width()/2,rect.y()+(rect.height()-font.lineHeight*scale)/2,7);g.pose().scale(scale,scale,1);
                g.drawString(font,keyword.symbol(),-font.width(keyword.symbol())/2,0,(alpha<<24)|keyword.color(),false);
            }
        }
    }
}
