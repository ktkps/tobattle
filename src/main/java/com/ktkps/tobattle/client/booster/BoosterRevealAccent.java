package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.client.cards.CardFanScene;


import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.renderer.GameRenderer;
import java.util.*;

/** Finite, card-centred reveal accents. The caller supplies age only after the face switch. */
public final class BoosterRevealAccent {
    private BoosterRevealAccent(){}
    public record Quad(float[] xy,int color){}
    public static int rank(String rarity){return switch(rarity){case "rare"->1;case "mythic"->2;case "legendary"->3;default->0;};}
    public static int color(String rarity){return switch(rank(rarity)){case 1->0xFF67AFFF;case 2->0xFFC17AFF;case 3->0xFFFFC45E;default->0xFF90BCC6;};}
    public static List<Quad> geometry(CardFanScene.Pose pose,String rarity,float age,long seed){
        int rank=rank(rarity);float life=.30f+rank*.31f;
        if(rank==0||age<0||age>=life)return List.of();
        float fade=(1-age/life)*(1-age/life),attack=Math.min(1,age/.035f),strength=fade*attack;
        int rgb=color(rarity)&0xffffff;float w=pose.width(),h=pose.height();
        var out=new ArrayList<Quad>();
        for(int layer=0;layer<4;layer++){
            float radius=.65f+rank*.045f+layer*.075f;
            for(int i=0;i<32;i++){
                double a=i*Math.PI/16,b=(i+1)*Math.PI/16;
                add(out,pose,new float[]{0,0,(float)Math.cos(a)*w*radius,(float)Math.sin(a)*h*radius,(float)Math.cos(b)*w*radius,(float)Math.sin(b)*h*radius,0,0},((int)(strength*(rank*4+5))<<24)|rgb);
            }
        }
        float ring=w*(.58f+(float)Math.sqrt(age)*.55f);
        for(int i=0;i<32;i++){
            double a=i*Math.PI/16,b=(i+.65)*Math.PI/16;
            line(out,pose,(float)Math.cos(a)*ring,(float)Math.sin(a)*ring*1.20f,(float)Math.cos(b)*ring,(float)Math.sin(b)*ring*1.20f,rank==3?2:1,((int)(strength*150)<<24)|rgb);
        }
        float phase=(seed&65535)/65535f*6.283185f;
        for(int i=0;i<8+rank*8;i++){
            double angle=i*2.399963+phase;float travel=w*(.40f+age*(.8f+(i%5)*.16f));
            float x=(float)Math.cos(angle)*travel,y=(float)Math.sin(angle)*travel*1.1f+age*age*w*.22f;
            float size=rank==3?2+i%3:2;
            add(out,pose,new float[]{x-size,y-size,x+size,y-size,x+size,y+size,x-size,y+size},((int)(strength*220)<<24)|(i%4==0?0xFFF3CD:rgb));
            if(rank==3&&i%4==0){line(out,pose,x-5,y,x+5,y,1,((int)(strength*240)<<24)|0xFFF4CE);line(out,pose,x,y-5,x,y+5,1,((int)(strength*240)<<24)|0xFFF4CE);}
        }
        return out;
    }
    private static void add(List<Quad> out,CardFanScene.Pose pose,float[] xy,int color){
        float a=(float)Math.toRadians(pose.angle()),c=(float)Math.cos(a),s=(float)Math.sin(a);
        for(int i=0;i<4;i++){float x=xy[i*2],y=xy[i*2+1];xy[i*2]=pose.x()+x*c-y*s;xy[i*2+1]=pose.y()+x*s+y*c;}
        out.add(new Quad(xy,color));
    }
    private static void line(List<Quad> out,CardFanScene.Pose pose,float x,float y,float bx,float by,float width,int color){
        float length=(float)Math.hypot(bx-x,by-y);if(length<.001f)return;
        float dx=-(by-y)/length*width*.5f,dy=(bx-x)/length*width*.5f;
        add(out,pose,new float[]{x+dx,y+dy,bx+dx,by+dy,bx-dx,by-dy,x-dx,y-dy},color);
    }
    static void world(com.mojang.blaze3d.vertex.PoseStack pose,List<Quad> quads,float unit,int width,int height){
        if(quads.isEmpty())return;
        RenderSystem.enableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();
        RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for(var q:quads)for(int i=0;i<4;i++)mesh.addVertex(pose.last().pose(),(q.xy[i*2]-width*.5f)*unit,(height*.5f-q.xy[i*2+1])*unit,-.015f).setColor(q.color);
        BufferUploader.drawWithShader(mesh.buildOrThrow());RenderSystem.depthMask(true);
    }
}
