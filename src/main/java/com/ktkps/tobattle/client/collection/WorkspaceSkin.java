package com.ktkps.tobattle.client.collection;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/** Shared pixel geometry, material colours and semantic icons for the administrative workbench. */
final class WorkspaceSkin {
    static final int BAR=36;
    static final int BACK=0xFF101323,PANEL=0xFF191E33,SURFACE=0xFF252C48,RAISED=0xFF333D60;
    static final int BORDER=0xFF515E88,EDGE=0xFF0A0D1B,INK=0xFFE7ECFF,MUTED=0xFFADBBDD,FAINT=0xFF8293BB;
    static final int ACCENT=0xFFB8B0F4,ACCENT_DARK=0xFF3F3B69,GOOD=0xFF8DD6D0,DANGER=0xFFF0A6BF;
    enum Icon {
        CARDS("001111110","001000010","111111010","100001010","100001010","100001110","100001000","100001000","111111000"),
        DECK("001111100","011111110","110000011","101111101","101000101","101000101","101111101","100000001","111111111"),
        MOB("001111100","011111110","110000011","110101011","110000011","110111011","011000110","001111100","000101000"),
        ADD("000000000","000010000","000010000","000010000","011111110","000010000","000010000","000010000","000000000"),
        CHART("000000010","000000010","000100010","000100010","000101010","010101010","010101010","010101010","111111111"),
        SEARCH("001110000","010001000","100000100","100000100","100000100","010001000","001110100","000000010","000000001"),
        CLOSE("000000000","010000010","001000100","000101000","000010000","000101000","001000100","010000010","000000000"),
        MAXIMIZE("000000000","011111110","010000010","010000010","010000010","010000010","010000010","011111110","000000000"),
        RESTORE("000111110","000100010","011111010","010001010","010001110","010001000","010001000","011111000","000000000"),
        DOWN("000000000","000000000","000000000","010000010","001000100","000101000","000010000","000000000","000000000"),
        RIGHT("000000000","000100000","000010000","000001000","000000100","000001000","000010000","000100000","000000000"),
        CHECK("000000000","000000010","000000100","000001000","010010000","001100000","000100000","000000000","000000000"),
        RENAME("000000110","000001110","000011100","000111000","001110000","011100000","111000000","110000000","111111110"),
        COPY("001111110","001000010","111111010","100001010","100001010","100001110","100001000","111111000","000000000"),
        EXPORT("000010000","000111000","001010100","010010010","000010000","000010000","100000001","100000001","111111111"),
        DELETE("000111000","011111110","000000000","001010100","001010100","001010100","001010100","001000100","001111100"),
        ARRANGE("111001110","101001010","111001110","000000000","000000000","111001110","101001010","111001110","000000000"),
        RESET("001111100","010000010","100000001","100000000","111100000","100000000","100000001","010000010","001111100");
        final String[] pixels;
        Icon(String...pixels){this.pixels=pixels;}
    }
    static void icon(GuiGraphics g,Icon icon,int x,int y,int color){
        for(int row=0;row<icon.pixels.length;row++)for(int col=0;col<icon.pixels[row].length();col++)if(icon.pixels[row].charAt(col)=='1')g.fill(x+col,y+row,x+col+1,y+row+1,color);
    }
    static void box(GuiGraphics g,int x,int y,int w,int h,int fill,int border){
        if(w<3||h<3)return;
        g.fill(x+1,y,x+w-1,y+h,fill);g.fill(x,y+1,x+w,y+h-1,fill);
        g.fill(x+2,y,x+w-2,y+1,border);g.fill(x+2,y+h-1,x+w-2,y+h,border);
        g.fill(x,y+2,x+1,y+h-2,border);g.fill(x+w-1,y+2,x+w,y+h-2,border);
        g.fill(x+1,y+1,x+2,y+2,border);g.fill(x+w-2,y+1,x+w-1,y+2,border);
        g.fill(x+1,y+h-2,x+2,y+h-1,border);g.fill(x+w-2,y+h-2,x+w-1,y+h-1,border);
    }
    /** Compact soft highlight follows only the hovered edge or the two sides of a corner. */
    static void resizeGlow(GuiGraphics g,int x,int y,int width,int height,int edges,int mouseX,int mouseY){
        int horizontal=WorkspaceWindowGeometry.TOP|WorkspaceWindowGeometry.BOTTOM;
        for(int edge:new int[]{WorkspaceWindowGeometry.LEFT,WorkspaceWindowGeometry.RIGHT,WorkspaceWindowGeometry.TOP,WorkspaceWindowGeometry.BOTTOM}){
            if((edges&edge)==0)continue;boolean alongX=(edge&horizontal)!=0;
            int start=alongX?x+2:y+2,end=alongX?x+width-2:y+height-2;
            int center=Math.clamp(alongX?mouseX:mouseY,start,Math.max(start,end-1));
            int axis=edge==WorkspaceWindowGeometry.LEFT?x:edge==WorkspaceWindowGeometry.RIGHT?x+width-1:edge==WorkspaceWindowGeometry.TOP?y:y+height-1;
            for(int at=Math.max(start,center-48);at<Math.min(end,center+49);at++){
                float distance=(at-center)/48f,fade=1-distance*distance;fade*=fade;
                for(int offset=-2;offset<=2;offset++){
                    int alpha=Math.round(190*fade*(float)Math.exp(-offset*offset*.7));if(alpha==0)continue;
                    int color=(alpha<<24)|(ACCENT&0xFFFFFF);
                    if(alongX)g.fill(at,axis+offset,at+1,axis+offset+1,color);else g.fill(axis+offset,at,axis+offset+1,at+1,color);
                }
            }
        }
    }
    static void shadow(GuiGraphics g,int x,int y,int w,int h){box(g,x+2,y+4,w,h,0x60000000,0x25000000);box(g,x+1,y+2,w,h,0x80000000,0x50000000);}
    static String fit(Font font,String value,int width){if(width<=0)return "";return font.width(value)<=width?value:font.plainSubstrByWidth(value,Math.max(0,width-6))+"…";}
    static void button(GuiGraphics g,Font font,int x,int y,int w,int h,Component text,boolean hover,boolean primary){
        box(g,x,y,w,h,primary?(hover?0xFF514B85:ACCENT_DARK):(hover?RAISED:SURFACE),primary?ACCENT:BORDER);
        g.fill(x+2,y+1,x+w-2,y+2,primary?0xFF807AB9:0xFF53628E);
        g.drawString(font,fit(font,text.getString(),w-12),x+6,y+(h-8)/2,primary?0xFFF0EDFF:INK,false);
    }
    static void tab(GuiGraphics g,Font font,int x,int y,int w,Component label,boolean selected,boolean hovered){
        if(selected||hovered)g.fill(x,y,x+w,y+20,selected?SURFACE:0xFF20273E);
        g.drawCenteredString(font,fit(font,label.getString(),w-8),x+w/2,y+6,selected?INK:MUTED);
        if(selected)g.fill(x+5,y+19,x+w-5,y+21,ACCENT);
    }
    static void tooltip(GuiGraphics g,Font font,Component title,int mouseX,int mouseY,int viewportWidth,int viewportHeight){
        var lines=font.split(title,Math.max(70,Math.min(240,viewportWidth-24)));int width=lines.stream().mapToInt(font::width).max().orElse(0)+16,height=lines.size()*11+12;
        int x=Math.clamp(mouseX+12,4,Math.max(4,viewportWidth-width-4)),y=Math.clamp(mouseY+14,WorkspaceSkin.BAR,Math.max(WorkspaceSkin.BAR,viewportHeight-height-4));
        try(var pose=com.ktkps.tobattle.client.render.GuiRenderScope.pose(g)){g.pose().translate(0,0,250);shadow(g,x,y,width,height);box(g,x,y,width,height,PANEL,BORDER);for(int i=0;i<lines.size();i++)g.drawString(font,lines.get(i),x+8,y+6+i*11,INK,false);}
    }
    static Icon windowIcon(String id){return switch(id){case "mobs","statistics_pick_2"->Icon.MOB;case "statistics","statistics_card"->Icon.CHART;case "decks"->Icon.DECK;default->Icon.CARDS;};}
    private WorkspaceSkin(){}
}
