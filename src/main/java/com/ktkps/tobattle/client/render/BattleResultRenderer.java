package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.animation.BattleResult;
import com.ktkps.tobattle.client.table.BattleFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** A result portrait and ribbon. Reads only the frozen result; confirmation remains a server command. */
public final class BattleResultRenderer {
    private BattleResultRenderer() {}
    public static void render(GuiGraphics g,Font font,BattleFrame frame) {
        var result=frame.result();if(result==null)return;
        float age=result.skipped()?2:result.age(),fade=smooth(age/.35f),arrival=Math.clamp(age/.6f,0,1);
        boolean win=result.kind()==BattleResult.Kind.VICTORY,draw=result.kind()==BattleResult.Kind.DRAW;
        int gold=win?0xE9BF61:draw?0xB2CAD4:0xA85C56;
        int light=win?0xFFF0B8:draw?0xEBF5FA:0xF3B4A2;
        int dark=win?0x513811:draw?0x283B48:0x36171B;
        float cx=frame.layout().width/2,cy=frame.layout().height/2-25;
        g.fillGradient(0,0,(int)frame.layout().width,(int)frame.layout().height,color(0x080D13,.76f*fade),color(0x05080D,.92f*fade));
        try(var portrait=GuiRenderScope.pose(g)){
            float back=arrival-1;
            float pop=1+2.70158f*back*back*back+1.70158f*back*back;
            float scale=.72f+.28f*pop;
            g.pose().translate(cx,cy+(1-smooth(arrival))*24,0);g.pose().scale(scale,scale,1);
            rays(g,gold,fade*(win?.28f:.10f),age*(win?.05f:-.025f));
            oval(g,-64,-99,128,169,0x020406,.65f*fade);
            oval(g,-62,-101,124,164,gold,fade);
            oval(g,-59,-98,118,158,dark,fade);
            oval(g,-57,-96,114,154,light,.8f*fade);
            oval(g,-54,-93,108,148,win?0x192D31:draw?0x1B2731:0x25191F,fade);
            var participant=BattleCardArt.participant(frame.viewer());
            if(participant!=null)try(var state=GuiRenderScope.state(g)){
                g.flush();RenderSystem.setShaderColor(win?1:draw?.9f:.8f,win?1:draw?.94f:.72f,win?1:draw?.98f:.72f,fade);
                CreaturePortraitRenderer.render(g,participant,-55,-93,110,148,52);
            }
            // Small crest over the portrait; defeat uses a split emblem.
            try(var crest=GuiRenderScope.pose(g)){
                g.pose().translate(0,-100,2);
                diamond(g,0,0,9,dark,fade);diamond(g,0,-1,6,gold,fade);
                if(!win && !draw){g.fill(-1,-6,1,1,color(0x271014,fade));g.fill(0,0,3,6,color(0x271014,fade));}
            }
            String name=frame.participantName(frame.viewer());if(name==null)name=net.minecraft.network.chat.Component.translatable("battle.tobattle.result.participant").getString();
            text(g,font,name,0,45,1,103,light,fade);
            float banner=smooth((age-.16f)/.36f);
            try(var ribbon=GuiRenderScope.pose(g)){
                g.pose().translate(0,77+(1-banner)*15,3);g.pose().scale(.85f+.15f*banner,1,1);
                ribbon(g,260,47,dark,fade*banner);
                ribbon(g,252,41,gold,fade*banner);
                ribbon(g,246,35,win?0x62431A:draw?0x344955:0x542329,fade*banner);
                g.fill(-100,-14,100,-13,color(light,.55f*fade*banner));
                String title=net.minecraft.network.chat.Component.translatable(win?"battle.tobattle.result.victory":draw?"battle.tobattle.result.draw":"battle.tobattle.result.defeat").getString();
                text(g,font,title,0,-8,2,218,light,fade*banner);
            }
        if(win&&!result.skipped())for(int i=0;i<24;i++){
                float born=i*.035f,t=age-born;
                if(t<0 || t>1.8f)continue;
                double a=i*2.39996;
                float x=(float)Math.cos(a)*(30+t*65),y=-20+(float)Math.sin(a)*(40+t*38)-t*25;
                float alpha=(1-t/1.8f)*fade;
                diamond(g,(int)x,(int)y,i%3==0?2:1,i%2==0?0xFFE8A0:0xC99542,alpha);
            }
        }
        if(result.canConfirm()){
            float alpha=smooth((age-.8f)/.3f);
            String hint=net.minecraft.network.chat.Component.translatable(frame.ready()?"battle.tobattle.result.continue":"battle.tobattle.result.waiting").getString();
            text(g,font,hint,cx,frame.layout().height-32,1,400,0xD1CBC0,alpha);
        }
    }
    private static void text(GuiGraphics g,Font font,String text,float x,float y,float maximum,int width,int rgb,float alpha) {
        if(alpha<.025f)return;
        float scale=Math.min(maximum,width/(float)Math.max(1,font.width(text)));
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(x,y,3);g.pose().scale(scale,scale,1);
            int left=-font.width(text)/2;
            g.drawString(font,text,left+1,2,color(0x150F0B,alpha),false);
            g.drawString(font,text,left,0,color(rgb,alpha),false);
        }
    }
    private static void ribbon(GuiGraphics g,int width,int height,int rgb,float alpha) {
        for(int row=0;row<height;row++){
            int y=row-height/2,inset=(int)(Math.abs(y)/(height/2f)*13);
            g.fill(-width/2+inset,y,width/2-inset,y+1,color(rgb,alpha));
        }
    }
    private static void oval(GuiGraphics g,int x,int y,int width,int height,int rgb,float alpha) {
        for(int row=0;row<height;row++){
            double t=(row+.5-height/2)/(height/2.0);
            int half=(int)(width/2.0*Math.sqrt(Math.max(0,1-t*t)));
            g.fill(x+width/2-half,y+row,x+width/2+half,y+row+1,color(rgb,alpha));
        }
    }
    private static void diamond(GuiGraphics g,int x,int y,int radius,int rgb,float alpha) {
        for(int i=-radius;i<=radius;i++){int w=radius-Math.abs(i);g.fill(x-w,y+i,x+w+1,y+i+1,color(rgb,alpha));}
    }
    private static void rays(GuiGraphics g,int rgb,float alpha,float rotation) {
        try(var state=GuiRenderScope.state(g)){
            g.flush();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.setShaderColor(1,1,1,1);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
            Matrix4f pose=g.pose().last().pose();
            for(int i=0;i<18;i++){
                double a=rotation+i*Math.PI*2/18;
                vertex(mesh,pose,Math.cos(a-.075)*51,Math.sin(a-.075)*51-18,rgb,alpha);
                vertex(mesh,pose,Math.cos(a)*138,Math.sin(a)*138-18,rgb,0);
                vertex(mesh,pose,Math.cos(a+.075)*51,Math.sin(a+.075)*51-18,rgb,alpha);
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private static void vertex(BufferBuilder mesh,Matrix4f pose,double x,double y,int rgb,float alpha) {
        mesh.addVertex(pose,(float)x,(float)y,0).setColor(rgb>>16&255,rgb>>8&255,rgb&255,(int)(alpha*255));
    }
    private static int color(int rgb,float alpha){return ((int)(Math.clamp(alpha,0,1)*255)<<24)|rgb;}
    private static float smooth(float t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
}
