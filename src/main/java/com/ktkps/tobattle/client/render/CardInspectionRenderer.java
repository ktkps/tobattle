package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.client.ClientCardTexts;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Shared modal, read-only view. Paint and contextual hover only; no commands or card state. */
public final class CardInspectionRenderer {
    private final CardInspectionPose motion=new CardInspectionPose();
    public CardInspectionRenderer(){}
    public static void clear(){BattleBackdropRenderer.clear();}
    public void render(GuiGraphics g,Font font,Battle.CardView card,String name,int width,int height,double mouseX,double mouseY,float partialTick,java.util.UUID viewer){
        if(card!=null&&card.face()!=null)render(g,font,card.face(),card.visibleStats(),width,height,mouseX,mouseY,partialTick,card.id(),(local,light)->BattleCardRenderer.cardFace(local,font,card,name,viewer,light));
    }
    public void render(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,java.util.UUID copy,int width,int height,double mouseX,double mouseY,float partialTick){
        if(face!=null)render(g,font,face,stats,width,height,mouseX,mouseY,partialTick,copy,(local,light)->BattleCardRenderer.face(local,font,face,stats,light));
    }
    private void render(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,int width,int height,double mx,double my,float partial,Object identity,
                               java.util.function.BiConsumer<GuiGraphics,CardFoilRenderer.Light> paint){
        BattleBackdropRenderer.render(g,partial,1);var rect=CardInspectionLayout.card(width,height);
        var transform=motion.update(identity,rect,mx,my,System.nanoTime());
        var pointer=CardInspectionPose.local(transform,mx,my);

        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            g.pose().translate(0,0,1950);g.fill(0,0,width,height,0x90080C12);
            try(var cardPose=GuiRenderScope.pose(g)){
                g.pose().last().pose().mul(transform);
                paint.accept(g,CardFoilRenderer.light(g));
            }
            hover(g,font,face,stats,pointer.x,pointer.y,mx,my,width,height);
        }
    }
    /** The same card-local hotspots serve both screen and physical world inspection. */
    public static void hover(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,double localX,double localY,double mx,double my,int width,int height){
        if(face==null)return;var hint=CardInspectionLayout.at(font,face,stats,localX,localY);if(hint==null)return;
        int max=Math.max(70,Math.min(220,width/3));var lines=new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
        lines.addAll(font.split(Component.literal(ClientCardTexts.keyword(hint.title(),face)).withStyle(net.minecraft.ChatFormatting.GOLD),max));
        if(!hint.description().isBlank())lines.addAll(font.split(Component.literal(ClientCardTexts.keyword(hint.description(),face)),max));
        int w=lines.stream().mapToInt(font::width).max().orElse(0)+16,h=lines.size()*(font.lineHeight+2)+14;
        int x=(int)Math.clamp(mx+14,6,Math.max(6,width-w-6)),y=(int)Math.clamp(my+14,6,Math.max(6,height-h-6));
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,2500);g.fill(x,y,x+w,y+h,0xF5101925);
            for(int i=0;i<lines.size();i++)g.drawString(font,lines.get(i),x+8,y+7+i*(font.lineHeight+2),0xFFF1EEE4,false);
        }
    }
}
