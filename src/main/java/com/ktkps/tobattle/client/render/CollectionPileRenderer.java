package com.ktkps.tobattle.client.render;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Quaternionf;
import java.util.List;
/** Shared collection pile geometry and ribbon, also used to present a newly opened deck. */
public final class CollectionPileRenderer {
    public record Card(Battle.Face face,Battle.Stats stats){}
    private CollectionPileRenderer(){}
    private static void drawCard(GuiGraphics g,net.minecraft.client.gui.Font font,Card card,float x,float y,float angle,float size,float layer,boolean face,boolean shadow){
        BattleCardRenderer.print(g,font,card.face(),card.stats(),x,y,72*size,100*size,angle,layer,face,shadow);
    }
    public static void render(GuiGraphics g,net.minecraft.client.gui.Font font,List<Card> cards,String name,boolean active,float x,float y,float angle,float size,int layer,boolean hovered){
        if(cards.size()==1){drawCard(g,font,cards.getFirst(),x,y,angle,size,layer,true,true);return;}
        int layers=Math.min(cards.size(),10);
        for(int v=0;v<layers;v++){
            int index=v==layers-1?cards.size()-1:(int)((float)v/(layers-1)*(cards.size()-1));
            int depth=layers-1-v;float factor=depth<=5?depth:5+(float)Math.sqrt(depth-5)*1.5f;
            float dx=factor*.85f*size,dy=factor*1.25f*size;double radians=Math.toRadians(angle);
            drawCard(g,font,cards.get(index),x+dx*(float)Math.cos(radians)-dy*(float)Math.sin(radians),y+dx*(float)Math.sin(radians)+dy*(float)Math.cos(radians),angle,size,layer+v*4,v==layers-1,v==0);
        }
        float depth=layers-1<=5?layers-1:5+(float)Math.sqrt(layers-6)*1.5f;
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(x,y,layer+layers*4+6);g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(angle)));g.pose().scale(size,size,1);g.pose().translate(-36,-50,0);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            int alpha=hovered?0x26:0xFF;
            int front=(active?0x144D29:0x181C26)|(alpha<<24),side=(active?0x0E381D:0x10131B)|(alpha<<24),gold=(active?0x38A169:0xE0A020)|(alpha<<24);
            g.fill(0,70,72,86,front);g.fill(0,70,72,71,gold);g.fill(0,85,72,86,gold);g.fill(0,70,1,86,gold);
            float dx=depth*.85f,dy=depth*1.25f;g.flush();
            RenderSystem.disableDepthTest();RenderSystem.disableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);var matrix=g.pose().last().pose();
            mesh.addVertex(matrix,72,70,0).setColor(side);mesh.addVertex(matrix,72+dx,70+dy,0).setColor(side);
            mesh.addVertex(matrix,72+dx,86+dy,0).setColor(side);mesh.addVertex(matrix,72,86,0).setColor(side);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
            ribbonLine(g,72,70,72+dx,70+dy,gold);ribbonLine(g,72+dx,70+dy,72+dx,86+dy,gold);ribbonLine(g,72,86,72+dx,86+dy,gold);
            g.fill(71,70,72,86,(active?0x0A2B16:0x0D0F16)|(alpha<<24));
            ribbonText(g,font,name,cards.size(),alpha);
        }
    }
    /** Front face in 72x100 card coordinates, shared with the physical deck print. */
    public static void frontRibbon(GuiGraphics g,net.minecraft.client.gui.Font font,String name,int count){
        g.pose().pushPose();
        try{
            g.fill(0,70,72,86,0xFF181C26);g.fill(0,70,72,71,0xFFE0A020);
            g.fill(0,85,72,86,0xFFE0A020);g.fill(0,70,1,86,0xFFE0A020);
            ribbonText(g,font,name,count,255);
        }finally{g.pose().popPose();}
    }
    private static void ribbonText(GuiGraphics g,net.minecraft.client.gui.Font font,String name,int count,int alpha){
        String text=name+" §6• §e"+count;float s=Math.min(1,66f/Math.max(1,font.width(text)));
        g.pose().translate(36,74,1);g.pose().scale(s,s,1);g.drawString(font,text,-font.width(text)/2,0,(alpha<<24)|0xFFFFFF,false);
    }
    private static void ribbonLine(GuiGraphics g,float x1,float y1,float x2,float y2,int color){
        float length=(float)Math.hypot(x2-x1,y2-y1);if(length<.001f)return;
        float nx=-(y2-y1)/length*.5f,ny=(x2-x1)/length*.5f;
        var matrix=g.pose().last().pose();var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        mesh.addVertex(matrix,x1+nx,y1+ny,0).setColor(color);mesh.addVertex(matrix,x2+nx,y2+ny,0).setColor(color);
        mesh.addVertex(matrix,x2-nx,y2-ny,0).setColor(color);mesh.addVertex(matrix,x1-nx,y1-ny,0).setColor(color);BufferUploader.drawWithShader(mesh.buildOrThrow());
    }
}
