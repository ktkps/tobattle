package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.CardDefinition;
import java.util.Objects;

/** Presentation of one committed delta. Contains no card state, rules or rendering resources. */
public record CardStateTransition(Kind kind, Tone tone, float progress) {
    public enum Kind { STATS, DAMAGE, HEAL, TRANSFORM, HERO_ARRIVAL, DEPARTURE, UPGRADE, STATUS }
    public enum Tone { BOOST, WEAKEN, MIXED, NEUTRAL }
    public CardStateTransition sample(double value) { return new CardStateTransition(kind,tone,(float)Math.clamp(value,0,1)); }
    public double duration() {
        return switch(kind) {
            case STATS -> .42; case DAMAGE -> .22; case HEAL -> .5;
            case TRANSFORM -> .56; case HERO_ARRIVAL -> .48; case DEPARTURE -> .4; case UPGRADE -> .58;case STATUS -> .4;
        };
    }
    public static CardStateTransition start(BattleChange change) {
        var delta=change.card();if(delta==null)return null;
        var before=delta.before();var after=delta.after();
        if(change.kind()==BattleChange.Kind.CARD_MOVED && (after==null || after.zone()==Battle.Zone.VOID))
            return new CardStateTransition(Kind.DEPARTURE,Tone.NEUTRAL,0);
        if(after==null || after.face()==null || after.visibleStats()==null)return null;
        if((change.kind()==BattleChange.Kind.CARD_MOVED || change.kind()==BattleChange.Kind.CARD_CREATED)
                && after.zone()==Battle.Zone.PLAY_AREA && after.visibleStats().type()==CardDefinition.Type.HERO)
            return new CardStateTransition(Kind.HERO_ARRIVAL,Tone.NEUTRAL,0);
        if(before==null || before.face()==null || before.visibleStats()==null)return null;
        if(change.kind()==BattleChange.Kind.HEALTH_RESTORED && change.health().amount()>0)
            return new CardStateTransition(Kind.HEAL,Tone.BOOST,0);
        if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED && change.health().amount()>0)
            return new CardStateTransition(Kind.DAMAGE,Tone.WEAKEN,0);
        if(!switch(change.kind()) {case CARD_UPDATED,CARD_RECALCULATED,CARD_CHANGED -> true;default -> false;})return null;
        if(!Objects.equals(before.visibleDefinition(),after.visibleDefinition()) || before.visibleStats().type()!=after.visibleStats().type())
            return new CardStateTransition(Kind.TRANSFORM,Tone.NEUTRAL,0);
        var a=before.visibleStats();var b=after.visibleStats();
        int[] signs={Integer.compare(b.armor(),a.armor()),Integer.compare(b.health(),a.health()),Integer.compare(b.maximumHealth(),a.maximumHealth()),
                Integer.compare(b.attack(),a.attack()),Integer.compare(b.durability(),a.durability()),
                Integer.compare(before.face().displayCost(),after.face().displayCost())};
        boolean up=false,down=false;
        for(int sign:signs){up|=sign>0;down|=sign<0;}
        if(up||down)return new CardStateTransition(Kind.STATS,up&&down?Tone.MIXED:up?Tone.BOOST:Tone.WEAKEN,0);
        return !a.tags().equals(b.tags())||a.targetPriority()!=b.targetPriority()?new CardStateTransition(Kind.STATUS,Tone.NEUTRAL,0):null;
    }
}
