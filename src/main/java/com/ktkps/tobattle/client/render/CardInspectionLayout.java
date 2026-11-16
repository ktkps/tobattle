package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.*;
import net.minecraft.client.gui.Font;
import java.util.*;

/** Card-local inspector hotspots; text and badges use their actual shared layouts. */
public final class CardInspectionLayout {
    public record Hint(CardTextLayout.Rect bounds,String title,String description){}
    private CardInspectionLayout(){}
    public static CardTextLayout.Rect card(int width,int height){float h=Math.max(1,height-28),w=Math.min(h*144/200,Math.max(1,width-32));h=w*200/144;return new CardTextLayout.Rect((width-w)/2,(height-h)/2,w,h);}
    public static Hint at(Font font,Battle.Face face,Battle.Stats stats,double x,double y){
        for(var badge:CardMarkers.layout(face,stats))if(badge.bounds().contains(x,y))return new Hint(badge.bounds(),badge.keyword().title(),badge.keyword().description());
        for(var keyword:CardTextLayout.keywords(font,face,stats))if(keyword.bounds().contains(x,y))return new Hint(keyword.bounds(),keyword.keyword().title(),keyword.keyword().description());
        var hints=new ArrayList<Hint>();
        if(CardComposition.showCost(face,stats))hints.add(new Hint(new CardTextLayout.Rect(3,3,27,27),"@tobattle.inspect.cost","@tobattle.inspect.cost.description"));
        if(stats!=null){var type=stats.type();
            for(var badge:CardComposition.resources(stats)){
                String key=badge.stat().name().toLowerCase(Locale.ROOT);
                String title=badge.stat()==CardComposition.Stat.ARMOR?"@tobattle.armor":"@tobattle.inspect."+key;
                String description=badge.stat()==CardComposition.Stat.ATTACK?"@tobattle.inspect.attack."+(stats.rangedAttack()?"ranged":"melee"):title+".description";
                if(badge.contains(x,y))return new Hint(badge.bounds(),title,description);
            }
            hints.add(new Hint(CardComposition.layout(face.art()).typeBounds(),"@tobattle.type."+type.name().toLowerCase(Locale.ROOT),"@tobattle.type."+type.name().toLowerCase(Locale.ROOT)+".description"));
        }
        return hints.stream().filter(hint->hint.bounds().contains(x,y)).findFirst().orElse(null);
    }
}
