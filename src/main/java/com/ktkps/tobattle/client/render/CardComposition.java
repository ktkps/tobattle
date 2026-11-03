package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.client.gui.GuiGraphics;

/** Card-local composition and frame decoration. Contains no gameplay or finish selection. */
final class CardComposition {
    static final int TITLE_TOP=118,TITLE_HEIGHT=20,DESCRIPTION_TOP=140,STATS_TOP=176;
    private CardComposition(){}

    enum Rarity {
        COMMON(0xFFD6DFDC,1),RARE(0xFF83D5F4,2),MYTHIC(0xFFC7A4F4,3),LEGENDARY(0xFFF2CA79,4);
        final int accent,stars;
        Rarity(int accent,int stars){this.accent=accent;this.stars=stars;}
    }
    static Rarity rarity(Battle.Art art){
        return art==null?Rarity.COMMON:switch(art.frame()){
            case "rare" -> Rarity.RARE;case "mythic" -> Rarity.MYTHIC;
            case "legendary" -> Rarity.LEGENDARY;default -> Rarity.COMMON;
        };
    }
    static CardDefinition.Type type(Battle.Stats stats){return stats==null?CardDefinition.Type.SPELL:stats.type();}
    static int titleWidth(CardDefinition.Type type){return type==CardDefinition.Type.HERO?100:type==CardDefinition.Type.WEAPON?112:122;}
    static int descriptionBottom(CardDefinition.Type type){return type==CardDefinition.Type.SPELL?191:173;}

    /** Quiet staging shapes sit behind the subject; the generated artwork stays visible. */
    static void backdrop(GuiGraphics g,CardDefinition.Type type){
        switch(type){
            case BUILDING -> {
                diamond(g,72,104,47,9,0x65212C39);
                diamond(g,72,101,40,6,0x516C7C88);
                g.fill(49,104,95,106,0x70404D59);
            }
            case WEAPON -> {
                for(int y=32;y<112;y++){
                    int x=107-(y-32)*71/80;
                    g.fill(x-13,y,x+13,y+1,0x16303F56);
                    g.fill(x+16,y,x+17,y+1,0x345F7387);
                }
            }
            case HERO -> {
                for(int y=29;y<113;y++){
                    int half=(int)Math.sqrt(Math.max(0,45*45-(y-73)*(y-73)));
                    g.fill(72-half,y,72+half,y+1,0x1EAFB9C8);
                }
            }
            case CREATURE -> {
                for(int y=104;y<112;y++){
                    int half=(int)(39*Math.sqrt(Math.max(0,1-Math.pow((y-108)/4.0,2))));
                    g.fill(72-half,y,72+half,y+1,0x380C1721);
                }
            }
            case SPELL -> {
                for(int y=39;y<105;y++){
                    double v=(y-72)/33.0;
                    int half=(int)(33*Math.sqrt(Math.max(0,1-v*v)));
                    g.fill(72-half,y,72+half,y+1,0x1250A3BA);
                }
            }
        }
    }

    /** Large type-specific edges and a separate title band, clipped inside the rounded rim. */
    static void panels(GuiGraphics g,CardDefinition.Type type,Rarity rarity,boolean foil){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,2);
            int body=foil?0x180C1521:0xDD111C29;
            int title=foil?0x14202D40:mix(0xFF192637,rarity.accent,.16f,0xE8);
            for(int x=3;x<141;x++){
                float u=(x-72)/69f;
                int top=switch(type){
                    case BUILDING -> 112;
                    case CREATURE -> 112+Math.round(7*u*u);
                    case SPELL -> 112+Math.round(6*(1-u*u));
                    case WEAPON -> 112+Math.round(8*Math.abs(u));
                    case HERO -> x<18 || x>=126?126:x<34 || x>=110?118:112;
                };
                int corner=Math.max(0,Math.max(8-x,x-136));
                int bottom=corner==0?198:192+(int)Math.sqrt(Math.max(0,36-corner*corner));
                g.fill(x,top,x+1,bottom,body);
                g.fill(x,top,x+1,138,title);
                // A broad, translucent lip defines the panel without a bright outline.
                g.fill(x,top,x+1,top+2,alpha(rarity.accent,foil?0x18:0x52));
            }
            if(type==CardDefinition.Type.HERO){
                g.fill(34,136,110,138,alpha(rarity.accent,0x70));
                g.fill(43,138,101,139,alpha(rarity.accent,0x28));
            }else if(type==CardDefinition.Type.BUILDING){
                g.fill(10,112,134,115,alpha(rarity.accent,0x70));
                g.fill(19,137,125,139,alpha(rarity.accent,0x48));
            }else if(type==CardDefinition.Type.WEAPON){
                for(int i=0;i<6;i++){
                    g.fill(9+i,123+i,11+i,126+i,alpha(rarity.accent,0x8A));
                    g.fill(133-i,123+i,135-i,126+i,alpha(rarity.accent,0x8A));
                }
            }
            if(type!=CardDefinition.Type.SPELL){
                if(type==CardDefinition.Type.CREATURE || type==CardDefinition.Type.WEAPON){footer(g,40,rarity);footer(g,104,rarity);}
                else footer(g,72,rarity);
            }
            rarityTrim(g,rarity);
            // Monochrome type badge shares a fixed location with the cost badge opposite it.
            disk(g,125,18,12,0xA5101A27);
        }
    }
    private static void footer(GuiGraphics g,int center,Rarity rarity){
        g.fill(center-25,STATS_TOP,center+25,194,0x68202E3E);
        g.fill(center-18,193,center+18,195,alpha(rarity.accent,0x75));
    }
    private static void rarityTrim(GuiGraphics g,Rarity rarity){
        int color=rarity.accent,n=rarity.stars;
        if(n>=2){
            for(int side=0;side<2;side++){
                int x=side==0?5:137;
                g.fill(x,35,x+2,49,alpha(color,0xB8));
                g.fill(side==0?5:129,35,side==0?15:139,37,alpha(color,0xB8));
                if(n>=3){
                    g.fill(x,91,x+2,105,alpha(color,0xA0));
                    diamond(g,side==0?9:135,108,4,4,alpha(color,0xCA));
                }
                if(n==4){
                    g.fill(side==0?14:114,5,side==0?30:130,7,alpha(color,0xB8));
                    g.fill(side==0?20:112,8,side==0?32:124,9,alpha(color,0x70));
                    diamond(g,side==0?24:120,140,4,3,alpha(color,0xCA));
                }
            }
        }
        int half=7+n*4;
        for(int x=72-half;x<=72+half;x++){
            int inset=Math.max(0,Math.abs(x-72)-(half-4));
            g.fill(x,7+inset,x+1,24-inset,0xB5121E2C);
            g.fill(x,23-inset,x+1,25-inset,alpha(color,n==1?0x70:0xC0));
        }
        if(n==3){g.fill(60,4,84,6,alpha(color,0x90));}
        if(n==4){
            diamond(g,72,5,5,3,color);
            diamond(g,58,7,3,2,alpha(color,0xB0));
            diamond(g,86,7,3,2,alpha(color,0xB0));
        }
    }
    static void disk(GuiGraphics g,int cx,int cy,int radius,int color){
        for(int y=-radius;y<radius;y++){
            int half=(int)Math.floor(Math.sqrt(radius*radius-(y+.5f)*(y+.5f))+.5f);
            g.fill(cx-half,cy+y,cx+half,cy+y+1,color);
        }
    }
    private static void diamond(GuiGraphics g,int cx,int cy,int width,int height,int color){
        for(int y=-height;y<=height;y++){
            int half=Math.round(width*(1-Math.abs(y)/(float)height));
            g.fill(cx-half,cy+y,cx+half+1,cy+y+1,color);
        }
    }
    private static int alpha(int color,int alpha){return (color&0xFFFFFF)|(alpha<<24);}
    private static int mix(int a,int b,float amount,int alpha){
        int r=Math.round(((a>>16)&255)*(1-amount)+((b>>16)&255)*amount);
        int g=Math.round(((a>>8)&255)*(1-amount)+((b>>8)&255)*amount);
        int blue=Math.round((a&255)*(1-amount)+(b&255)*amount);
        return alpha<<24|r<<16|g<<8|blue;
    }
}
