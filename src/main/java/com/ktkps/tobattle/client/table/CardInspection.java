package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;

/** Local read-only gesture. Pins an existing visible identity while Alt is held; never sends commands. */
public final class CardInspection {
    private final com.ktkps.tobattle.client.InspectionGesture<Long> state=new com.ktkps.tobattle.client.InspectionGesture<>();
    public void update(BattleFrame frame,boolean alt,boolean enabled){
        var candidate=frame.pick(frame.mouseX(),frame.mouseY());
        state.update(alt,enabled,readable(candidate)?candidate.id():null,id->readable(frame.card(id)));
    }
    private static boolean readable(BattleFrame.Card card){
        return card!=null && card.shown().face()!=null && card.burn()==0 && card.dissolve()==0 && card.flip()>=.5f
                && (card.shown().zone()==Battle.Zone.PLAY_AREA
                || card.shown().zone()==Battle.Zone.HAND);
    }
    public BattleFrame.Card card(BattleFrame frame){return state.selected()==null?null:frame.card(state.selected());}
    public boolean active(){return state.active();}
    public float scroll(){return state.scroll();}
    public void scroll(double amount){state.scroll(amount);}
    public void dismiss(){state.dismiss();}
}
