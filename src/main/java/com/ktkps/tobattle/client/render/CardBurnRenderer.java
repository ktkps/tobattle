package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.animation.BurnTrail;
import com.ktkps.tobattle.client.table.BattleFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/** Legacy paper-burning look, sampled from immutable progress instead of pixel readback or renderer-owned particles. */
public final class CardBurnRenderer {
    private CardBurnRenderer() {}
    static void face(GuiGraphics g,int texture,long seed,float progress) {
        float[] tint=RenderSystem.getShaderColor().clone();
        cut(g,texture,seed,progress,false);
        RenderSystem.setShaderColor(tint[0],tint[1],tint[2],tint[3]);
        if(progress<=0 || progress>=1)return;
        for(int x=0;x<144;x+=2){
            int y=Math.round(BurnTrail.edge(seed,progress,x+1));
            g.fill(x,y-6,x+2,y+3,0x497A1A04);
            g.fill(x,y-4,x+2,y,0xEE3E160B);
            g.fill(x,y-1,x+2,y+2,0xFFFF7822);
            g.fill(x,y-1,x+2,y,0xFFFFE79A);
        }
        g.flush();
    }
    /** Destination decorations share the card-local burn edge with paper and lettering. */
    static void fill(GuiGraphics g,int left,int top,int right,int bottom,int color,long seed,float burn){
        if(burn>=1)return;
        if(burn<=0){g.fill(left,top,right,bottom,color);return;}
        for(int x=left;x<right;x+=2){
            int edge=(int)Math.floor(BurnTrail.edge(seed,burn,x+1));
            int clipped=Math.min(bottom,edge);if(clipped>top)g.fill(x,top,Math.min(x+2,right),clipped,color);
        }
    }
    static void shadow(GuiGraphics g,int texture,long seed,float progress) {cut(g,texture,seed,progress,true);}
    private static void cut(GuiGraphics g,int texture,long seed,float progress,boolean shadow) {
        if(progress>=1)return;
        float[] tint=RenderSystem.getShaderColor().clone();
        try(var state=CardRenderPass.begin(g)){
            g.flush();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
            if(shadow)RenderSystem.defaultBlendFunc();
            else RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);RenderSystem.setShaderTexture(0,texture);
            RenderSystem.setShaderColor(tint[0],tint[1],tint[2],tint[3]);
            float x0=shadow?-4:0,y0=shadow?-3:0,w=shadow?156:144,h=shadow?212:200;
            int alpha=shadow?(int)(255*Math.pow(1-progress,.8)):255;
            Matrix4f pose=g.pose().last().pose();
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(float x=x0;x<x0+w;x+=2){
                float right=Math.min(x+2,x0+w);
                float leftEdge=Math.min(y0+h,BurnTrail.edge(seed,progress,Math.clamp(x,0,144))+(shadow?9:0));
                float rightEdge=Math.min(y0+h,BurnTrail.edge(seed,progress,Math.clamp(right,0,144))+(shadow?9:0));
                vertex(mesh,pose,x,y0,x0,y0,w,h,alpha,shadow);
                vertex(mesh,pose,x,leftEdge,x0,y0,w,h,alpha,shadow);
                vertex(mesh,pose,right,rightEdge,x0,y0,w,h,alpha,shadow);
                vertex(mesh,pose,right,y0,x0,y0,w,h,alpha,shadow);
            }
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private static void vertex(BufferBuilder mesh,Matrix4f pose,float x,float y,float x0,float y0,float w,float h,int alpha,boolean shadow) {
        float v=(y-y0)/h;
        mesh.addVertex(pose,x,y,0).setUv((x-x0)/w,shadow?v:1-v).setColor(255,255,255,alpha);
    }
    public static void particles(GuiGraphics g,BattleFrame frame) {
        if(frame.view()==null || frame.burns().isEmpty())return;
        try(var state=CardRenderPass.begin(g)){
        g.flush();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.setShaderColor(1,1,1,1);
        var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        var pose=g.pose().last().pose();
        for(var trail:frame.burns()){
            var point=frame.layout().board(trail.pose(),frame.view().reversed());
            double angle=Math.toRadians(point.angle()+(trail.reverseFace()?180:0)),c=Math.cos(angle),s=Math.sin(angle);
            float sx=frame.layout().cardWidth/144,sy=frame.layout().cardHeight/200;
            for(int i=0;i<110;i++){
                boolean ash=i%3==0;
                float born=i/110f*BurnTrail.DURATION;
                float age=trail.age()-born,life=ash?.36f+random(trail.card(),i,2)*.18f:.18f+random(trail.card(),i,3)*.16f;
                if(age<0 || age>=life)continue;
                float localX=random(trail.card(),i,0)*140+2;
                float localY=BurnTrail.edge(trail.card(),born/BurnTrail.DURATION,localX);
                double dx=(localX-72)*sx,dy=(localY-100)*sy;
                float vx=(random(trail.card(),i,1)-.5f)*(ash?12:24),vy=ash?-16:-35;
                float x=point.x()+(float)(dx*c-dy*s)+(float)(vx*c-vy*s)*age;
                float y=point.y()+(float)(dx*s+dy*c)+(float)(vx*s+vy*c)*age-age*12;
                if(ash)x+=(float)Math.sin(age*17+i)*age*9;
                float remaining=1-age/life;
                float size=(ash?1.1f: .65f)+random(trail.card(),i,4)*(ash?1.2f:.7f);
                int rgb=ash?(i%2==0?0x49433E:0x96908A):(i%2==0?0xFFCB45:0xFF6722);
                int alpha=(int)(remaining*(ash?210:255));
                double rotation=i+age*(ash?4:1),cos=Math.cos(rotation),sin=Math.sin(rotation);
                // All sparks and flakes share one mesh; no per-particle flush or mutable renderer state.
                particle(mesh,pose,x,y,-size,-size,cos,sin,rgb,alpha);
                particle(mesh,pose,x,y,-size,size,cos,sin,rgb,alpha);
                particle(mesh,pose,x,y,size,size,cos,sin,rgb,alpha);
                particle(mesh,pose,x,y,size,-size,cos,sin,rgb,alpha);
            }
        }
        var data=mesh.build();if(data!=null)BufferUploader.drawWithShader(data);
        }
    }
    private static void particle(BufferBuilder mesh,Matrix4f pose,float x,float y,float dx,float dy,double c,double s,int rgb,int alpha) {
        mesh.addVertex(pose,x+(float)(dx*c-dy*s),y+(float)(dx*s+dy*c),0).setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha);
    }
    private static float random(long seed,int index,int salt) {
        long n=seed*0x9E3779B97F4A7C15L+index*0xBF58476D1CE4E5B9L+salt*0x94D049BB133111EBL;
        n=(n^(n>>>30))*0xBF58476D1CE4E5B9L;n=(n^(n>>>27))*0x94D049BB133111EBL;
        return ((n^(n>>>31))>>>40)/16777216f;
    }
}
