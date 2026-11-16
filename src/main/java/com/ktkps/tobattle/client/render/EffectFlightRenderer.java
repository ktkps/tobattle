package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.animation.EffectFlights;
import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.core.EffectVisual;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import java.util.*;

/** Stateless energy material; waves share a front even when victims are reached at different times. */
public final class EffectFlightRenderer {
    private EffectFlightRenderer(){}
    public static void render(GuiGraphics g,BattleFrame frame,boolean waves){
        if(frame.view()==null||frame.effectFlights().stream().noneMatch(f->(f.style().kind()==EffectVisual.Kind.WAVE)==waves))return;
        try(var state=GuiRenderScope.state(g)){
        g.flush();RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);var matrix=g.pose().last().pose();
        var groups=new HashSet<String>();
        for(var flight:frame.effectFlights()){
            boolean wave=flight.style().kind()==EffectVisual.Kind.WAVE;if(wave!=waves)continue;
            if(wave&&!groups.add(flight.source()+":"+flight.group()))continue;
            var from=frame.layout().board(flight.from(),frame.view().reversed());
            var to=frame.layout().board(flight.to(),frame.view().reversed());
            float fade=(float)(flight.arrived()?Math.max(0,1-(flight.age()-flight.arrival())/EffectFlights.TAIL):1);
            if(wave){
                double age=flight.age();double end=flight.end();
                for(var other:frame.effectFlights())if(other.source()==flight.source()&&other.group()==flight.group()) {age=Math.max(age,other.age());end=Math.max(end,other.end());}
                fade=(float)Math.clamp((end-age)/EffectFlights.TAIL,0,1);
                float radius=(float)(Math.max(0,age-.08)*EffectFlights.WAVE_SPEED*frame.layout().cardWidth/20);
                for(int ring=0;ring<5;ring++){
                    float r=radius-ring*2.5f;if(r<=0)continue;
                    ring(mesh,matrix,from.x(),from.y(),r,flight.style().color(),fade*(1-ring/5f)*.65f);
                }
            }else{
                float t=(float)Math.clamp(flight.age()/flight.arrival(),0,1);
                for(int i=16;i>=0;i--){
                    float p=Math.max(0,t-i*.018f),x=from.x()+(to.x()-from.x())*p,y=from.y()+(to.y()-from.y())*p;
                    float alpha=fade*(1-i/17f),radius=i==0?3.5f:2.3f*(1-i/18f);
                    glow(mesh,matrix,x,y,radius,flight.style().color(),alpha);
                }
            }
        }
        var built=mesh.build();if(built!=null)BufferUploader.drawWithShader(built);
        }
    }
    private static void ring(BufferBuilder mesh,Matrix4f matrix,float x,float y,float radius,int rgb,float alpha){
        band(mesh,matrix,x,y,Math.max(0,radius-3),radius,rgb,0,alpha,128);
        band(mesh,matrix,x,y,radius,radius+2,rgb,alpha,0,128);
    }
    private static void glow(BufferBuilder mesh,Matrix4f matrix,float x,float y,float radius,int rgb,float alpha){
        band(mesh,matrix,x,y,0,radius*.45f,0xFFFFFF,alpha,alpha*.8f,20);
        band(mesh,matrix,x,y,radius*.45f,radius,rgb,alpha*.8f,alpha*.4f,20);
        band(mesh,matrix,x,y,radius,radius*2.5f,rgb,alpha*.4f,0,20);
    }
    private static void band(BufferBuilder mesh,Matrix4f matrix,float x,float y,float inner,float outer,int rgb,float inside,float outside,int segments){
        for(int i=0;i<segments;i++){
            double a=i*Math.PI*2/segments,b=(i+1)*Math.PI*2/segments;
            vertex(mesh,matrix,x,y,inner,a,rgb,inside);vertex(mesh,matrix,x,y,outer,a,rgb,outside);
            vertex(mesh,matrix,x,y,outer,b,rgb,outside);vertex(mesh,matrix,x,y,inner,b,rgb,inside);
        }
    }
    private static void vertex(BufferBuilder mesh,Matrix4f matrix,float x,float y,float radius,double angle,int rgb,float alpha){
        mesh.addVertex(matrix,x+(float)Math.cos(angle)*radius,y+(float)Math.sin(angle)*radius,0).setColor((rgb>>16)&255,(rgb>>8)&255,rgb&255,(int)(Math.clamp(alpha,0,1)*255));
    }
}
