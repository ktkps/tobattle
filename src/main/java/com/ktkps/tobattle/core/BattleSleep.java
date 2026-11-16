package com.ktkps.tobattle.core;

import static com.ktkps.tobattle.core.EffectRuntime.*;

/** One sleep state, backed by the modifier ledger. Play and authored effects use the same grant. */
final class BattleSleep {
    private final BattleExecution execution;
    BattleSleep(BattleExecution execution){this.execution=execution;}
    static boolean active(BattleState.Card card){return card.tags.contains(CardDefinition.SLEEPING_TAG);}
    ModifierResult apply(long source,long target){
        var card=execution.card(target);
        if(card.zone!=Battle.Zone.PLAY_AREA||!card.alive()||card.type()!=CardDefinition.Type.CREATURE&&card.type()!=CardDefinition.Type.HERO)
            return new ModifierResult(Outcome.SKIPPED,0);
        var result=execution.modifiers.add(source,target,Property.parse("tag/"+CardDefinition.SLEEPING_TAG),Operation.GRANT,true,
                new Term(Duration.CONTROLLER_TURN_END,null,null,0,java.util.Set.of()),false);
        execution.settle();return result;
    }
    void played(long id,long form){
        var card=execution.card(id);
        if(card.form==form&&card.zone==Battle.Zone.PLAY_AREA&&card.type()==CardDefinition.Type.CREATURE&&!card.entryAttackAllowed)apply(id,id);
    }
}
