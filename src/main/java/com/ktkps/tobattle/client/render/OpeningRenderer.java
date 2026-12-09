package com.ktkps.tobattle.client.render;

import net.minecraft.client.resources.language.I18n;
import com.ktkps.tobattle.client.animation.OpeningPresentation;
import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Draws the same frame card objects over a blurred scene; no hand copies, decisions or timers. */
public final class OpeningRenderer {
    private OpeningRenderer(){}
    public static BattleFrame.Rect replaceButton(BattleLayout l){return new BattleFrame.Rect(l.width/2-104,l.height-53,120,24);}
    public static BattleFrame.Rect keepButton(BattleLayout l){return new BattleFrame.Rect(l.width/2+28,l.height-53,76,24);}
    public static boolean card(BattleFrame.Card card,BattleFrame frame){
        return card.shown().controller().equals(frame.viewer()) && (card.shown().zone()==com.ktkps.tobattle.core.Battle.Zone.HAND || card.inFlight());
    }
    public static void render(GuiGraphics g,Font font,BattleFrame frame,int width,int height,float partialTick){
        var phase=frame.opening();if(phase==null)return;float strength=phase.strength();
        BattleBackdropRenderer.render(g,partialTick,strength);
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            g.pose().translate(0,0,2000);g.fill(0,0,width,height,((int)(strength*115)<<24)|0x080C12);
            g.pose().scale(frame.layout().scale,frame.layout().scale,1);
            int layer=5;
            for(var card:frame.objects())if(card(card,frame))BattleCardRenderer.render(g,font,card,false,false,layer++,frame.participantName(frame.viewer()),false,false,1);
            if(phase.phase()==OpeningPresentation.Phase.EXIT)return;
            var opening=frame.view().opening();boolean enabled=frame.canOpening() && opening!=null && !opening.ready() && phase.phase()!=OpeningPresentation.Phase.ENTER;
            var a=replaceButton(frame.layout());var b=keepButton(frame.layout());
            g.pose().translate(0,0,50);
            BattleButtonRenderer.render(g,font,(int)a.x(),(int)a.y(),(int)a.width(),(int)a.height(),I18n.get("battle.tobattle.opening.replace"),enabled && opening.canReplace(),a.hit(frame.mouseX(),frame.mouseY()),false);
            String seconds=I18n.get("battle.tobattle.seconds", Math.max(0,(int)Math.ceil(phase.secondsRemaining())));
            BattleButtonRenderer.render(g,font,(int)b.x(),(int)b.y(),(int)b.width(),(int)b.height(),seconds,enabled,b.hit(frame.mouseX(),frame.mouseY()),true);
            if(opening!=null && opening.ready()){
                String label=I18n.get("battle.tobattle.opening.waiting");g.drawString(font,label,(int)(frame.layout().width-font.width(label))/2,(int)frame.layout().height-78,0xFFE5D8BD,true);
            }
        }
    }
}
