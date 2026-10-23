package com.ktkps.tobattle.client.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Shared gold face for battle decisions. Widgets own input and confirmed enabled state. */
public final class BattleButtonRenderer {
    private BattleButtonRenderer(){}
    public static void render(GuiGraphics g,Font font,int x,int y,int w,int h,String text,boolean enabled,boolean hovered,boolean play){
        hovered&=enabled;
        g.fill(x+1,y+h,x+w-1,y+h+2,0x44000000);
        g.fillGradient(x,y,x+w,y+h,!enabled?0xEE25272B:hovered?0xEE4E400C:0xEE3E3408,!enabled?0xEE181A20:hovered?0xEE40340A:0xEE322A06);
        g.renderOutline(x,y,w,h,enabled?(hovered?0xFFFFEE44:0xFFECC010):0xFF62656C);
        g.fill(x+1,y+1,x+w-1,y+2,enabled?0xFF9C8C40:0xFF42464F);
        int width=font.width(text)+(play?15:0),tx=x+(w-width)/2;
        if(play){for(int i=0;i<8;i++){int half=Math.max(1,(8-i)/2);g.fill(tx+i,y+h/2-half,tx+i+1,y+h/2+half,enabled?0xFFFFEDBD:0xFF999999);}tx+=15;}
        g.drawString(font,text,tx,y+(h-font.lineHeight)/2,enabled?0xFFFFFFFF:0xFF9299A3,true);
    }
}
