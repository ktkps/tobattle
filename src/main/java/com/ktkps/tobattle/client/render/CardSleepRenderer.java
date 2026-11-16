package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.core.Battle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Stateless ambient particles from the displayed public sleep state, never from attack availability. */
public final class CardSleepRenderer {
    private CardSleepRenderer(){}
    public static void render(GuiGraphics g,Font font,BattleFrame frame){
        double time=frame.timeNanos()/1e9;
        for(var card:frame.objects()){
            var stats=card.shown().visibleStats();
            if(stats==null||!stats.sleeping()||card.shown().face()==null||card.shown().zone()!=Battle.Zone.PLAY_AREA
                    ||card.flip()<.5f||card.burn()>0||card.dissolve()>0||card.inFlight())continue;
            float unit=card.width()/72;
            for(int i=0;i<4;i++){
                float age=(float)((time+card.id()*.371+i*.8)%3.2)/3.2f;
                float opacity=(float)Math.sin(Math.PI*age)*.65f;
                if(opacity<.025f)continue;
                float x=card.x()+unit*(7+(float)Math.sin(age*3+i)*5+age*12),y=card.y()-card.height()*.2f-age*card.height()*.65f;
                try(var pose=GuiRenderScope.pose(g)){
                    g.pose().translate(x,y,0);float scale=unit*(.65f+age*.5f);g.pose().scale(scale,scale,1);
                    g.drawString(font,i%2==0?"z":"Z",0,0,((int)(opacity*255)<<24)|0xBCD8F0,false);
                }
            }
        }
    }
}
