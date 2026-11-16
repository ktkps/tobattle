package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import java.util.ArrayList;
import java.util.List;

/** Finish-specific print design; all faces share the same compositor and gameplay data. */
final class CardComposition {
    static final int COST_X=16,COST_Y=16;
    static final int RESOURCE_Y=112,ARMOR_TOP=82;
    static int healthX(Battle.Stats stats){return stats.type()==CardDefinition.Type.CREATURE||stats.type()==CardDefinition.Type.ITEM?120:72;}
    static int armorX(Battle.Stats stats){return stats.type()==CardDefinition.Type.HERO?72:120;}
    record ArtArea(int x,int y,int width,int height){}
    static ArtArea modelArea(int x,int y,int width,int height,Layout layout){
        if(height>width&&layout==Layout.COLLECTIBLE)return new ArtArea(x+4,y+6,width-8,134);
        return height>width?new ArtArea(x+4,y+6,width-8,height-12):new ArtArea(x,y,width,height);
    }
    private CardComposition() {}

    enum Rarity { COMMON,RARE,MYTHIC,LEGENDARY }
    static Rarity rarity(Battle.Art art) {
        return art == null ? Rarity.COMMON : switch (art.frame()) {
            case "rare" -> Rarity.RARE; case "mythic" -> Rarity.MYTHIC;
            case "legendary" -> Rarity.LEGENDARY; default -> Rarity.COMMON;
        };
    }
    static CardDefinition.Type type(Battle.Stats stats) {
        return stats == null ? CardDefinition.Type.SPELL : stats.type();
    }
    /** Participant portraits are the server's existing presentation marker for base heroes. */
    static boolean showCost(Battle.Face face,Battle.Stats stats){
        return stats==null||stats.type()!=CardDefinition.Type.HERO||!stats.tags().contains(CardDefinition.STARTING_HERO_TAG)&&(face==null||face.art()==null||face.art().participant()==null);
    }
    /** Both finishes share the ordinary card's composition; only print materials differ. */
    enum Layout {
        STANDARD,COLLECTIBLE;
        final int titleCenter=72,titleTop=128,titleHeight=14,titleWidth=122,
                descriptionTop=152,descriptionBottom=184,descriptionWidth=120,typeTop=188,typeWidth=90;
        final float titleScale=.95f,typeScale=.65f;
        Style titleStyle(){return Style.EMPTY.withBold(true);}
        int titleColor(){return this==COLLECTIBLE?0xFFF0F0E7:0xFFFFFFFF;}
        int bodyColor(){return this==COLLECTIBLE?0xFFE8ECE5:0xFFE1E8EE;}
        int typeColor(){return this==COLLECTIBLE?0xFFC3CCC4:0xFFAFBBC3;}
        float typeTextTop(){return typeTop+1;}
        CardTextLayout.Rect typeBounds(){return new CardTextLayout.Rect(27,typeTop,90,8);}
    }
    static Layout layout(Battle.Art art){return art!=null&&CardFinish.fromId(art.finish()).holographic()?Layout.COLLECTIBLE:Layout.STANDARD;}
    @FunctionalInterface interface Fill { void fill(int left,int top,int right,int bottom,int color); }
    static CardSide displaySide(CardSide side, int sideOffset) {
        if((sideOffset&4)!=0&&(side==CardSide.LEFT||side==CardSide.RIGHT))side=BoardGeometry.opposite(side);
        return CardSide.values()[(side.ordinal() + (sideOffset&3)) % 4];
    }
    static void backdrop(GuiGraphics g, CardDefinition.Type type) {
        if (type == CardDefinition.Type.STRUCTURE) {
            diamond(g::fill, 72, 112, 38, 5, 0x45202C39);
        }
    }
    static int titleCut(CardDefinition.Type type){return type==CardDefinition.Type.STRUCTURE?1:type==CardDefinition.Type.ITEM?5:3;}
    static void panels(GuiGraphics g,CardDefinition.Type type,Battle.Stats stats,Layout layout){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,2);paintPanels(g::fill,type,stats,layout);
        }
    }
    /** Shared print geometry for native rendering, cached materials and layout verification. */
    static void paintPanels(Fill g,CardDefinition.Type type,Battle.Stats stats,Layout layout){
        boolean collector=layout==Layout.COLLECTIBLE;
        int substrate=collector?0x17212B:0x10151E;
        for(int y=112;y<198;y++){
            int alpha=Math.min(246,(y-112)*12),inset=y>192?2+(y-192)/2:2;
            g.fill(inset,y,144-inset,y+1,(alpha<<24)|substrate);
        }
        int cut=titleCut(type),top=layout.titleTop;
        chamfer(g,7,top-2,137,top+18,cut,0xC0081018);
        chamfer(g,8,top-2,136,top+16,cut,collector?0xFFB8C2BC:0xFF8D9B9E);
        chamfer(g,9,top-1,135,top+15,Math.max(1,cut-1),collector?0xFF424E4D:0xFF39474E);
        chamfer(g,10,top,134,top+14,Math.max(1,cut-2),collector?0xFF222E38:0xFF1A2530);
        // Shared shallow socket grows from the nameplate; identical silhouette for every type and rarity.
        chamfer(g,65,140,79,149,4,0xC0081018);
        chamfer(g,66,140,78,148,3,collector?0xFFB8C2BC:0xFF8D9B9E);
        for(var badge:resources(stats))badge.paint(g,stats);
    }
    /** Decorations follow the fitted label width so long subtypes retain a clear gap. */
    static void typeDecoration(Fill g,float labelWidth,Layout layout){
        int left=(int)Math.floor(72-labelWidth/2)-5,right=(int)Math.ceil(72+labelWidth/2)+5,y=layout.typeTop+3;
        int color=layout==Layout.COLLECTIBLE?0xFF687571:0xFF53636E;
        if(left>17){g.fill(Math.max(14,left-20),y,left,y+1,color);diamond(g,Math.max(12,left-22),y,2,1,color);}
        if(right<127){g.fill(right,y,Math.min(130,right+20),y+1,color);diamond(g,Math.min(132,right+22),y,2,1,color);}
    }
    /** Visible digit ink in Minecraft's default ASCII provider spans rows 0 through 6. */
    static float numberTop(float center,float scale){return center-7*scale/2;}
    enum Stat { ATTACK,HEALTH,DURABILITY,ARMOR }
    record StatBadge(Stat stat,int x,int y,CardTextLayout.Rect bounds,float scale,int numberWidth){
        /** Original resource frames, shared by ordinary and collectible printing. */
        void paint(Fill g,Battle.Stats stats){
            switch(stat){
                case ATTACK->{
                    boolean ranged=stats.rangedAttack();
                    chamfer(g,x-14,y-8,x+14,y+8,3,ranged?0xFF6DCDD8:0xFFE5AE70);
                    chamfer(g,x-13,y-7,x+13,y+7,2,ranged?0xFF12313B:0xFF38261B);
                }
                case HEALTH,DURABILITY->{
                    hexagon(g,x,y,15,9,0xFF7E8B92);hexagon(g,x,y,13,7,0xFF17232D);
                }
                case ARMOR->{
                    shield(g,x,ARMOR_TOP,12,16,0xFF7E8B92);
                    shield(g,x,ARMOR_TOP+2,10,12,0xFF17232D);
                }
            }
        }
        boolean contains(double px,double py){
            if(!bounds.contains(px,py))return false;
            int row=(int)Math.floor(py-y);
            return switch(stat){
                case ATTACK->{
                    if(row< -8||row>=8)yield false;
                    int cut=Math.max(0,3-Math.min(row+8,7-row));
                    yield px>=x-14+cut&&px<x+14-cut;
                }
                case HEALTH,DURABILITY->{
                    if(row< -9||row>=9)yield false;
                    int half=15-(int)Math.ceil(Math.abs(row+.5f));
                    yield px>=x-half&&px<x+half;
                }
                case ARMOR->{
                    int level=(int)Math.floor(py-ARMOR_TOP);if(level<0||level>=16)yield false;
                    int cut=Math.max(Math.max(0,2-level),Math.max(0,level-11)*3),half=Math.max(1,12-cut);
                    yield px>=x-half&&px<x+half;
                }
            };
        }
    }

    /** Only public displayed statistics select badges. Paint, numbers and hover use these same placements. */
    static List<StatBadge> resources(Battle.Stats stats){
        if(stats==null)return List.of();var badges=new ArrayList<StatBadge>(4);var type=stats.type();
        boolean attack=type==CardDefinition.Type.CREATURE||type==CardDefinition.Type.ITEM&&stats.attack()>0||type==CardDefinition.Type.HERO&&stats.weapon()!=0;
        boolean health=type==CardDefinition.Type.CREATURE||type==CardDefinition.Type.HERO;
        boolean durability=type==CardDefinition.Type.ITEM||type==CardDefinition.Type.STRUCTURE||type==CardDefinition.Type.HERO&&stats.weapon()!=0;
        boolean armor=stats.armor()>0&&(type==CardDefinition.Type.HERO||type==CardDefinition.Type.CREATURE);
        if(attack)badges.add(new StatBadge(Stat.ATTACK,24,112,new CardTextLayout.Rect(9,103,30,18),1.1f,20));
        if(health)badges.add(new StatBadge(Stat.HEALTH,healthX(stats),112,new CardTextLayout.Rect(healthX(stats)-15,103,30,18),1.1f,20));
        if(durability){int x=type==CardDefinition.Type.STRUCTURE?72:120;badges.add(new StatBadge(Stat.DURABILITY,x,112,new CardTextLayout.Rect(x-15,103,30,18),1.1f,20));}
        if(armor)badges.add(new StatBadge(Stat.ARMOR,armorX(stats),90,new CardTextLayout.Rect(armorX(stats)-13,82,26,18),1.1f,17));
        return List.copyOf(badges);
    }
    private static void shield(Fill g,int cx,int top,int halfWidth,int height,int color) {
        for(int y=0;y<height;y++) {
            int cut=Math.max(Math.max(0,2-y),Math.max(0,y-(height-5))*3);
            int half=Math.max(1,halfWidth-cut);
            g.fill(cx-half,top+y,cx+half,top+y+1,color);
        }
    }
    /** Flat top and bottom, with sloped ends; all edges use whole logical pixels. */
    private static void hexagon(Fill g,int cx,int cy,int halfWidth,int halfHeight,int color) {
        for(int y=-halfHeight;y<halfHeight;y++) {
            int half=halfWidth-(int)Math.ceil(Math.abs(y+.5f));
            g.fill(cx-half,cy+y,cx+half,cy+y+1,color);
        }
    }
    private static void chamfer(Fill g, int x0, int y0, int x1, int y1, int cut, int color) {
        for (int y = y0; y < y1; y++) {
            int inset = Math.max(0, cut - Math.min(y - y0, y1 - 1 - y));
            g.fill(x0 + inset, y, x1 - inset, y + 1, color);
        }
    }
    private static void diamond(Fill g, int cx, int cy, int width, int height, int color) {
        for (int y = -height; y <= height; y++) {
            int half = Math.round(width * (1 - Math.abs(y) / (float)height));
            g.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, color);
        }
    }
}
