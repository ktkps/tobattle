package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.core.CardDefinition;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;

/** A compact view of the existing weapon identity, using the same artwork crop as history. */
public final class WeaponWidgetRenderer {
    private WeaponWidgetRenderer(){}
    public static void render(GuiGraphics g,BattleFrame frame,BattleFrame.Card card,float layer){
        var hero=frame.equippedHero(card.id());
        if(hero==null||hero.flip()<.5f||hero.dissolve()>=1||card.width()<=.01f||card.dissolve()>=1)return;
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(card.x(),card.y(),layer);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(card.angle()+(card.shown().controller().equals(frame.viewer())?0:180))));
            g.pose().scale(card.width()/28,card.width()/28,1);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,(1-card.dissolve())*(1-hero.dissolve()));
            socket(g,15,5,card.selected()?0xFFFFCC66:card.candidate()||frame.hovered()==card.id()?0xFFFFFFFF:0xFFD6C6A1);
            socket(g,14,4,0xFF111923);g.flush();
            if(card.shown().face()!=null&&card.flip()>=.5f)
                BattleCardArt.thumbnail(g,card.shown().face().art(),null,-13,-13,26,4,CardDefinition.Type.ITEM);
            else BattleCardRenderer.backThumbnail(g,-13,-13,26,4);
        }
    }
    /** Arrival feedback belongs to the socket; the hero card itself never scales. */
    public static void pulse(GuiGraphics g,BattleFrame frame,BattleFrame.Card hero,float layer){
        float pulse=hero.equipmentPulse();if(pulse<=0||hero.flip()<.5f)return;
        var anchor=com.ktkps.tobattle.client.table.WeaponAttachment.geometry(hero.geometry(),!hero.shown().controller().equals(frame.viewer()));
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(anchor.x(),anchor.y(),layer+.1f);
            float scale=anchor.width()/28*(1+pulse*.18f);g.pose().scale(scale,scale,1);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);
            int halo=(int)(pulse*55)<<24|0xFFE4B0;
            int light=(int)(pulse*190)<<24|0xFFF4D8;
            socket(g,18,6,halo);
            socket(g,14,4,light);
            socket(g,11,3,((int)(pulse*120)<<24)|0x151C26);
        }
    }
    private static void socket(GuiGraphics g,int half,int radius,int color){
        for(int y=-half;y<half;y++){
            double dy=Math.max(0,Math.abs(y+.5)-(half-radius));
            int inset=dy==0?0:(int)Math.ceil(radius-Math.sqrt(Math.max(0,radius*radius-dy*dy)));
            g.fill(-half+inset,y,half-inset,y+1,color);
        }
    }
    public static void preview(GuiGraphics g,Font font,BattleFrame frame){
        var weapon=frame.hoveredWeapon();if(weapon==null||weapon.shown().face()==null||weapon.flip()<.5f)return;
        float scale=Math.min(1,(frame.layout().height-24)/200);
        float width=144*scale,height=200*scale;
        float x=frame.mouseX()+16;if(x+width>frame.layout().width-12)x=frame.mouseX()-width-16;
        float y=Math.clamp(frame.mouseY()-height/3,12,frame.layout().height-height-12);
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(Math.clamp(x,12,Math.max(12,frame.layout().width-width-12)),y,com.ktkps.tobattle.client.table.BattleUiTheme.PREVIEW);
            g.pose().scale(scale,scale,1);
            BattleCardRenderer.cardFace(g,font,weapon.shown(),frame.participantName(weapon.shown().controller()),frame.viewer());
        }
    }
}
