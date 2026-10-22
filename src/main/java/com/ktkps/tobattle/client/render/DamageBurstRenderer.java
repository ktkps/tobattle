package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.animation.DamageImpact;
import com.ktkps.tobattle.client.table.BattleFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;

/** Legacy burst material, shared by live impacts and static history badges. No mutable effects. */
public final class DamageBurstRenderer {
    private DamageBurstRenderer() {}
    public static void impacts(GuiGraphics g,Font font,BattleFrame frame) {
        if(frame.view()==null)return;
        for(var impact:frame.impacts()){
            var point=frame.layout().board(impact.pose(),frame.view().reversed());
            float t=impact.age()/DamageImpact.DURATION;
            float pop=Math.clamp(t/.2f,0,1);
            float scale=t<.2f?.3f+.75f*(1-(float)Math.pow(1-pop,3))+.23f*(float)Math.sin(pop*Math.PI)
                    :1.05f+.025f*(float)Math.sin(t*14);
            float alpha=t<.72f?1:Math.max(0,(1-t)/.28f);
            float unit=frame.layout().cardWidth/60;
            try(var pose=GuiRenderScope.pose(g)){
                g.pose().translate(point.x(),point.y()-t*8,0);
                for(int i=0;i<9;i++){
                    double a=i*2.39996+impact.sequence();float distance=8+29*t;
                    int x=(int)(Math.cos(a)*distance*unit),y=(int)(Math.sin(a)*distance*unit-t*6);
                    int size=t<.3f?2:1;
                    g.fill(x-size,y-size,x+size,y+size,color(i%2==0?0xFFDD33:0xFF8822,alpha*(1-t)));
                }
                draw(g,font,0,0,impact.amount(),scale*unit,alpha,impact.fatal(),(float)Math.sin(t*5)*4);
            }
        }
    }
    public static void draw(GuiGraphics g,Font font,float x,float y,long damage,float scale,float alpha,boolean fatal,float rotation) {
        if(damage<=0 || alpha<.025f)return;
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(rotation)));
            squares(g,26.5f,2,2,color(0,.35f*alpha));
            squares(g,25.8f,0,0,color(fatal?0x880000:0xC82800,alpha));
            squares(g,24,0,0,color(fatal?0xFF8822:0xFFD010,alpha));
            squares(g,15.6f,0,0,color(0xFFF688,alpha));
            String text="-"+damage;
            float textScale=Math.min(fatal?1.85f:1.65f,40f/Math.max(1,font.width(text)));
            try(var number=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,1);g.pose().scale(textScale,textScale,1);
                int tx=-font.width(text)/2,ty=-font.lineHeight/2;
                g.drawString(font,text,tx+1,ty+1,color(0x4A0500,alpha),false);
                g.drawString(font,text,tx-1,ty,color(0x4A0500,alpha),false);
                g.drawString(font,text,tx,ty,color(fatal?0xFFFFFF:0xFF1414,alpha),false);
            }
        }
    }
    private static void squares(GuiGraphics g,float radius,float x,float y,int color) {
        int half=(int)(radius*.72f);
        for(int i=0;i<4;i++)try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(x,y,0);g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(i*22.5)));
            g.fill(-half,-half,half,half,color);
        }
    }
    private static int color(int rgb,float alpha) {return ((int)(Math.clamp(alpha,0,1)*255)<<24)|rgb;}
}
