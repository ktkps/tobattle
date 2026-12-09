package com.ktkps.tobattle.client.render;

import net.minecraft.client.resources.language.I18n;
import com.ktkps.tobattle.client.table.BattleFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Draws a frozen announcement. Timing and sound belong to the presentation timeline. */
public final class TurnTransitionRenderer {
    private TurnTransitionRenderer() {}
    public static void render(GuiGraphics g,Font font,BattleFrame frame) {
        var turn=frame.turnTransition();if(turn==null)return;
        float p=turn.progress(),enter=smooth(p/.2f),exit=smooth((p-.76f)/.24f);
        float opacity=enter*(1-exit);
        if(opacity<.004f)return;
        float cx=frame.layout().width/2,cy=frame.layout().height*.43f;
        float drift=(turn.own()?1:-1)*((1-enter)*38-exit*24);
        float scale=.92f+.08f*enter-.025f*exit;
        int accent=turn.own()?0x80D6A0:0xE88B7D;
        int edge=turn.own()?0xC8AF6E:0xBF9270;
        try(var pose=GuiRenderScope.pose(g)) {
            g.pose().translate(cx+drift,cy,0);g.pose().scale(scale,scale,1);
            // Tapered ribbon with a soft shadow. No full-screen dimming or input surface.
            ribbon(g,2,3,284,48,0x05090C,.35f*opacity);
            ribbon(g,0,0,284,46,edge,.85f*opacity);
            ribbon(g,0,0,278,43,turn.own()?0x172B27:0x30201F,.95f*opacity);
            ribbon(g,0,0,268,38,turn.own()?0x1D3530:0x3A2724,.55f*opacity);
            int extent=(int)(168+24*enter);
            g.fill(-extent,-1,-148,1,color(accent,.7f*opacity));
            g.fill(148,-1,extent,1,color(accent,.7f*opacity));
            diamond(g,-143,0,3,accent,opacity);diamond(g,143,0,3,accent,opacity);
            g.fill(-78,-18,78,-17,color(edge,.55f*opacity));
            g.fill(-52,19,52,20,color(edge,.45f*opacity));
            // A brief travelling glint accompanies the arrival and ends before the hold.
            if(p<.28f){
                int x=(int)(-124+248*smooth(p/.28f));
                g.fill(x,-20,x+14,-19,color(0xFFF2C6,.65f*opacity*(1-p/.28f)));
            }
            // Minecraft treats text alpha below four as opaque; omit the almost invisible tail.
            if(opacity>.025f){
            try(var title=GuiRenderScope.pose(g)) {
                g.pose().translate(0,-8,1);g.pose().scale(1.65f,1.65f,1);
                g.drawCenteredString(font,turn.own()?I18n.get("battle.tobattle.turn.own"):I18n.get("battle.tobattle.turn.opponent"),0,0,color(0xFFF0CD,opacity));
            }
            g.drawCenteredString(font,I18n.get("battle.tobattle.turn.number", turn.number()),0,11,color(accent,.9f*opacity));
            }
        }
    }
    private static void ribbon(GuiGraphics g,int cx,int cy,int width,int height,int rgb,float alpha) {
        for(int row=0;row<height;row++){
            int y=row-height/2;
            int inset=Math.round(Math.abs(y)/(height/2f)*12);
            g.fill(cx-width/2+inset,cy+y,cx+width/2-inset,cy+y+1,color(rgb,alpha));
        }
    }
    private static void diamond(GuiGraphics g,int x,int y,int radius,int rgb,float opacity) {
        for(int row=-radius;row<=radius;row++){
            int w=radius-Math.abs(row);g.fill(x-w,y+row,x+w+1,y+row+1,color(rgb,opacity));
        }
    }
    private static int color(int rgb,float alpha) {return ((int)(Math.clamp(alpha,0,1)*255)<<24)|rgb;}
    private static float smooth(float t) {t=Math.clamp(t,0,1);return t*t*(3-2*t);}
}
