package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.animation.CardStateTransition;
import com.ktkps.tobattle.client.table.BattleFrame;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Stateless materials for committed card transitions. All lifetime and progress come from the frame. */
public final class CardStateEffectRenderer {
    private CardStateEffectRenderer() {}
    public static void render(GuiGraphics g,Font font,BattleFrame.Card card) {
        var effect=card.transition();if(effect==null || (effect.kind()==CardStateTransition.Kind.DAMAGE||effect.kind()==CardStateTransition.Kind.STATUS))return;
        if(card.shown().face()==null && effect.kind()!=CardStateTransition.Kind.DEPARTURE)return;
        float p=effect.progress(),alpha=(float)Math.sin(p*Math.PI);
        if(alpha<.025f)return;
        int rgb=switch(effect.kind()){
            case HEAL -> 0x89EDAE; case TRANSFORM -> 0xD5A6FF;
            case HERO_ARRIVAL -> 0xFFE5A0; case DEPARTURE -> 0xAD9DC4; case UPGRADE -> 0xD6A5F5;
            default -> switch(effect.tone()) {case BOOST -> 0x9BE7BD;case WEAKEN -> 0xE49AA8;default -> 0xC3B3EB;};
        };
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            g.pose().translate(card.x(),card.y(),0);
            float unit=card.height()/200;
            g.pose().scale(unit,unit,1);
            int color=((int)(alpha*210)<<24)|rgb;
            int count=effect.kind()==CardStateTransition.Kind.HERO_ARRIVAL?20:12;
            for(int i=0;i<count;i++){
                double angle=i*Math.PI*2/count+card.id()*.73;
                float spread=effect.kind()==CardStateTransition.Kind.DEPARTURE?1+p*.35f:1+(1-p)*.13f;
                float x=(float)Math.cos(angle)*78*spread,y=(float)Math.sin(angle)*105*spread-p*12;
                int size=effect.kind()==CardStateTransition.Kind.HEAL?3:2;
                g.fill((int)x-size,(int)y-1,(int)x+size+1,(int)y+2,color);
                if(effect.kind()==CardStateTransition.Kind.HEAL || effect.kind()==CardStateTransition.Kind.HERO_ARRIVAL)
                    g.fill((int)x-1,(int)y-size,(int)x+2,(int)y+size+1,color);
            }
            if(effect.kind()==CardStateTransition.Kind.HEAL && card.presentationBefore()!=null
                    && card.presentationBefore().visibleStats()!=null && card.shown().visibleStats()!=null){
                long amount=(long)card.shown().visibleStats().health()-card.presentationBefore().visibleStats().health();
                if(amount>0){
                    String text="+"+amount;float scale=2;
                    g.pose().translate(0,-p*30,1);g.pose().scale(scale,scale,1);
                    g.drawString(font,text,-font.width(text)/2,-font.lineHeight/2,((int)(alpha*255)<<24)|rgb,true);
                }
            }
        }
    }
}
