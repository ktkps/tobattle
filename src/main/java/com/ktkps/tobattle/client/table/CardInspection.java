package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;

/** Local read-only gesture. Pins an existing visible identity while Alt is held; never sends commands. */
public final class CardInspection {
    private long card;
    private float scroll;
    private boolean dismissed;
    public void update(BattleFrame frame,boolean alt,boolean enabled){
        if(!alt){card=0;scroll=0;dismissed=false;return;}
        if(!enabled || dismissed){card=0;scroll=0;return;}
        if(card!=0){if(!readable(frame.card(card))){card=0;dismissed=true;}return;}
        var candidate=frame.pick(frame.mouseX(),frame.mouseY());
        if(readable(candidate))card=candidate.id();
    }
    private static boolean readable(BattleFrame.Card card){
        return card!=null && card.shown().face()!=null && card.burn()==0 && card.dissolve()==0 && card.flip()>=.5f
                && (card.shown().zone()==Battle.Zone.PLAY_AREA
                || card.shown().zone()==Battle.Zone.HAND);
    }
    public BattleFrame.Card card(BattleFrame frame){return card==0?null:frame.card(card);}
    public boolean active(){return card!=0;}
    public float scroll(){return scroll;}
    public void scroll(double amount){if(active())scroll=Math.clamp(scroll-(float)amount*.08f,0,1);}
    public void dismiss(){card=0;scroll=0;dismissed=true;}
}
