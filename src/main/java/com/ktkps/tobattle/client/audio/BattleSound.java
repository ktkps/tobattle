package com.ktkps.tobattle.client.audio;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;

/** One permitted presentation occurrence; grouping never depends on wall-clock proximity. */
public record BattleSound(BattleAudio.Cue cue,long root,long event,long group,Battle.CardView card){
    public static BattleSound of(BattleAudio.Cue cue,BattleChange change){
        long group=switch(cue){
            case BOOST,WEAKEN -> change.action()==null?change.root():change.action().id();
            case CREATURE,DEATH,PLAY,HERO_ARRIVAL -> change.card()==null?change.group():change.card().id();
            default -> change.group();
        };
        return new BattleSound(cue,change.root(),change.sequence(),group,change.card()==null?null:cue==BattleAudio.Cue.DEATH?change.card().portrait():change.card().after());
    }
}
