package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;
import java.util.*;

/** Application flash and server-admitted target preview. Persistent badges use CardMarkers. */
public final class CardMarkerRenderer {
    private CardMarkerRenderer(){}
    public static void render(GuiGraphics g,Font font,BattleFrame frame,BattleFrame.Card card){
        if(card.shown().face()==null||card.flip()<.5f||card.burn()>0||card.dissolve()>0)return;
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(card.x(),card.y(),card.layer()+.2f);g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(card.angle()+(card.shown().controller().equals(frame.viewer())?0:180))));
            g.pose().scale(card.width()/144,card.height()/200,1);g.pose().translate(-72,-100,0);
            if(frame.choice()!=null&&frame.hovered()==card.id()&&frame.candidate(card.id())){
                var source=frame.card(frame.choice().source());
                if(source!=null&&source.shown().face()!=null){var previews=source.shown().face().keywords().stream().filter(k->k.preview()&&!k.symbol().isEmpty()&&!k.active(card.shown().visibleStats())).toList();
                    try(var previewPose=GuiRenderScope.pose(g)){g.pose().translate(0,22,0);CardMarkers.render(g,font,CardMarkers.layout(previews),.4f);}}
            }
            if(card.transition()==null)return;float p=card.transition().progress();
            var prior=card.presentationBefore()==null?null:card.presentationBefore().visibleStats();
            for(var badge:CardMarkers.layout(card.shown().face(),card.shown().visibleStats()))if(!badge.keyword().active(prior)){
                float scale=1+2*(1-p),alpha=(float)Math.sin(Math.PI*p)*.7f;if(alpha<.025f)continue;var r=badge.bounds();
                try(var flash=GuiRenderScope.pose(g)){g.pose().translate(72+(r.x()+r.width()/2-72)*p,50+(r.y()-50)*p,9);g.pose().scale(scale,scale,1);
                    g.drawString(font,badge.keyword().symbol(),-font.width(badge.keyword().symbol())/2,0,((int)(alpha*255)<<24)|badge.keyword().color(),false);}
            }
        }
    }
}
