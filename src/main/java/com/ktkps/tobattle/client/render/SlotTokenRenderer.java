package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;
import java.util.UUID;

/** Legacy PhysicalResolveToken disc material, adapted to immutable slot frames. No physics or counters. */
public final class SlotTokenRenderer {
    private SlotTokenRenderer(){}
    public static void render(GuiGraphics g,Font font,BattleFrame.Token token,UUID viewer,boolean held){
        if(token.opacity()<=.01f)return;
        var shape=token.geometry();var shown=token.shown();boolean own=viewer.equals(shown.participant());
        boolean item=shown.kind()==Battle.SlotKind.ITEM,building=shown.kind()!=Battle.SlotKind.CREATURE&&!item,shared=shown.kind()==Battle.SlotKind.SHARED_STRUCTURE;
        int body=shared?0x497C9A:building?(own?0x8E24AA:0x512DA8):(own?0xD4AF37:0x8B0000);
        int rim=shared?0x182D3B:building?0x311432:own?0x3E2723:0x21080A;
        int inner=shared?0x9BCDE2:building?0xBA68C8:own?0xFFC107:0xB71C1C;
        int core=shared?0x142430:building?0x1D0924:own?0x2C1E14:0x1A090C;
        int icon=shared?0xDBF5FF:building?0xE1BEE7:own?0xFFD54F:0xFFCDD2;
        if(item){body=own?0x397B86:0x294E64;rim=0x102C35;inner=0x80D8DE;core=0x10252E;icon=0xDCFAFF;}
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,token.opacity());
            g.pose().translate(shape.x(),shape.y(),token.layer());
            float scale=shape.width()/22;
            try(var shadow=GuiRenderScope.pose(g)){
                g.pose().translate(held?3:1.2f,held?4:1.8f,0);g.pose().scale(scale,scale,1);disc(g,11.5f,0x42000000);
            }
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(shape.angle()+(own || shared?0:180))));
            g.pose().scale(scale,scale,1);
            disc(g,11,0xFF000000|rim);disc(g,9.8f,0xFF000000|body);
            disc(g,8.5f,0xFF000000|inner);disc(g,7.2f,0xFF000000|core);
            for(int i=0;i<6;i++){
                double a=Math.toRadians(i*60);int x=(int)(Math.cos(a)*9),y=(int)(Math.sin(a)*9);
                g.fill(x-1,y-1,x+1,y+1,0xFFF3E5D5);
            }
            int color=0xFF000000|icon;
            if(item){g.fill(-1,-6,2,2,color);g.fill(-4,0,5,2,color);g.fill(0,2,2,6,color);}
            else if(building){
                g.fill(-4,-2,5,5,color);g.fill(-5,-5,-2,-1,color);g.fill(-1,-5,2,-1,color);g.fill(3,-5,6,-1,color);
                g.fill(-1,1,2,5,0xFF000000|core);
            }else{
                g.fill(-4,-4,5,5,color);g.fill(-3,-2,-1,0,0xFF000000|core);g.fill(2,-2,4,0,0xFF000000|core);
                g.fill(-1,1,2,4,0xFF000000|core);
            }
            if(shown.units()>1){
                String text=Integer.toString(shown.units());g.pose().translate(0,10,1);
                g.drawString(font,text,-font.width(text)/2,0,0xFFFFE9B7,true);
            }
            g.flush();
        }
    }
    /** The shared slot stays empty while occupied; its card carries the shared rim and owner's colour. */
    public static void buildingOwner(GuiGraphics g,BattleFrame.Card card,UUID viewer){
        if(card.shown().zone()!=Battle.Zone.PLAY_AREA || card.shown().slot()==null
                || card.shown().slot().kind()!=Battle.SlotKind.SHARED_STRUCTURE || card.burn()>0 || card.dissolve()>0)return;
        boolean own=viewer.equals(card.shown().controller());
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            g.pose().translate(card.x(),card.y(),0);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(card.angle()+(own?0:180))));
            g.pose().translate(0,-card.height()/2-5,0);
            disc(g,6,0xFF182D3B);disc(g,5,0xFF9BCDE2);disc(g,3.6f,own?0xFFD4AF37:0xFFB13C45);
            g.fill(-1,-2,2,2,0xFFF3E5D5);g.flush();
        }
    }
    private static void disc(GuiGraphics g,float radius,int color){
        for(int y=-(int)Math.ceil(radius);y<(int)Math.ceil(radius);y++){
            double dy=y+.5;int half=(int)Math.floor(Math.sqrt(Math.max(0,radius*radius-dy*dy)));
            if(half>0)g.fill(-half,y,half,y+1,color);
        }
    }
}
