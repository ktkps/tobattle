package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;

/** Battle visibility and choice admission for the shared inspector gesture. */
public final class CardInspection {
    private final com.ktkps.tobattle.client.InspectionGesture<Long> state=new com.ktkps.tobattle.client.InspectionGesture<>();
    public void update(BattleFrame frame,boolean enabled){state.update(enabled,id->readable(frame.card(id)));}
    public void press(BattleFrame frame,long id,double x,double y){state.press(frame.choice()==null&&readable(frame.card(id))?id:null,x,y);}
    public void move(double x,double y){state.move(x,y);}
    public boolean release(BattleFrame frame,double x,double y){return state.release(x,y,id->frame.choice()==null&&readable(frame.card(id)));}
    public void open(BattleFrame frame,long id){state.open(id,key->readable(frame.card(key)));}
    private static boolean readable(BattleFrame.Card card){
        return card!=null && card.shown().face()!=null && card.burn()==0 && card.dissolve()==0 && card.flip()>=.5f
                && (card.shown().zone()==Battle.Zone.PLAY_AREA
                || card.shown().zone()==Battle.Zone.HAND);
    }
    public BattleFrame.Card card(BattleFrame frame){return state.selected()==null?null:frame.card(state.selected());}
    public boolean active(){return state.active();}
    public void dismiss(){state.dismiss();}
}
