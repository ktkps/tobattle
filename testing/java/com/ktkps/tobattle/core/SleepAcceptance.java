package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;

/** Exercise the real entry hooks, native tool, ledger expiry, and shared combat admission. */
final class SleepAcceptance {
    static void run(Checks checks,BattleContent content){
        checks.run("sleep: first board fact is sleeping and entry reactions cannot attack through it",()->{
            String id="test:sleep_entry";
            var cards=new java.util.LinkedHashMap<>(content.cards());var programs=new java.util.LinkedHashMap<>(content.programs());
            programs.put(id,new BattleContent.Program(id,"return function(c) return api.perform('attack',{attacker=c.source,mode='forced'},function(result) return api.finish() end) end"));
            var definition=new CardDefinition(id,CardDefinition.Type.CREATURE,0,3,5,0,CardDefinition.Departure.DEFAULT,java.util.Set.of(),"Entry attacker","",java.util.Map.of(CardDefinition.Hook.ENTER_BOARD,id),java.util.Map.of(),java.util.Map.of(),new ProgramData.Schema(java.util.Map.of()),false,true,EffectRuntime.Access.OWN,true);
            cards.put(id,definition);var pack=new BattleContent(cards,programs);var f=new CardDesignAcceptance(pack);
            var unit=f.e.cards.initial(A,definition,Battle.Zone.HAND,new BoardGeometry.Pose(0,0,0));f.e.state.journal.baseline(f.e.state,pack);
            f.e.cards.playOnBoard(unit,unit.pose);f.e.drain();
            equal(content.card("tobattle_catalog:hero").maxHealth(),f.e.card(f.e.state.players.get(B).hero).health);
            var move=f.events.stream().map(event->event.projections().get(A)).filter(change->change!=null&&change.kind()==BattleChange.Kind.CARD_MOVED&&change.card().id()==unit.id).findFirst().orElseThrow();
            equal(Battle.Zone.HAND,move.card().before().zone());equal(Battle.Zone.PLAY_AREA,move.card().after().zone());
            check(move.card().after().visibleStats().sleeping(),"Move published an awake intermediate state");
        });
        checks.run("sleep: play sleeps, summon stays awake, owner end removes sleep after attacks",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("club",A,Battle.Zone.HAND);
            f.e.cards.playOnBoard(unit,unit.pose);f.e.drain();
            check(BattleSleep.active(unit),"Played creature has no sleep");check(!f.e.combat.readyToAttack(unit),"Sleeping creature ready");
            equal("attack_forbidden",f.e.combat.attackError(unit,f.e.card(f.e.state.players.get(B).hero),true));
            check(unit.attackAllowed,"Sleep rewrote generic attack permission");
            var summoned=f.e.cards.create("tobattle_catalog:club",A,Battle.Zone.PLAY_AREA,false,EffectRuntime.InitialCharacteristics.DEFAULT);f.e.drain();
            check(!BattleSleep.active(f.e.card(summoned.card()))&&f.e.combat.readyToAttack(f.e.card(summoned.card())),"Summon was treated as play");
            f.e.expireTurnModifiers();check(!BattleSleep.active(unit)&&f.e.combat.readyToAttack(unit),"Owner end did not wake creature");
        });
        checks.run("sleep: vigor avoids play sleep but not authored sleep; repeated sleep shares expiry",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("angry_pig",A,Battle.Zone.HAND);
            f.e.cards.playOnBoard(unit,unit.pose);f.e.drain();
            check(unit.entryAttackAllowed&&!BattleSleep.active(unit)&&f.e.combat.readyToAttack(unit),"Entry vigor did not prevent sleep");
            equal(EffectRuntime.Outcome.APPLIED,f.e.sleep.apply(f.e.state.players.get(B).hero,unit.id).outcome());
            f.e.sleep.apply(unit.id,unit.id);check(BattleSleep.active(unit)&&!f.e.combat.readyToAttack(unit),"Vigor prevented later sleep");
            var view=Battle.cardView(f.e.state,unit,A);check(view.visibleStats().sleeping(),"Public state has no sleep");
            check(view.face().keywords().stream().anyMatch(k->k.active(view.visibleStats())&&k.tag().equals(CardDefinition.SLEEPING_TAG)),"Public sleep has no badge");
            f.e.expireTurnModifiers();check(!BattleSleep.active(unit),"One of the sleep grants outlived owner end");
        });
        checks.run("sleep: enemy sleeps through caster end and its own start, wakes at its own end",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("club",B,Battle.Zone.PLAY_AREA);
            f.e.sleep.apply(f.e.state.players.get(A).hero,unit.id);f.e.expireTurnModifiers();check(BattleSleep.active(unit),"Caster end removed enemy sleep");
            f.e.state.active=B;f.e.state.turn++;f.e.startTurnModifiers();check(BattleSleep.active(unit)&&!f.e.combat.readyToAttack(unit),"Owner start removed sleep");
            f.e.expireTurnModifiers();check(!BattleSleep.active(unit),"Owner end kept sleep");
        });
        checks.run("sleep: control changes and board copies expire with their current controller",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("club",B,Battle.Zone.PLAY_AREA);
            f.e.sleep.apply(f.e.state.players.get(A).hero,unit.id);
            var copy=f.e.cards.copy(unit.id,A,Battle.Zone.PLAY_AREA,false);f.e.drain();
            check(BattleSleep.active(f.e.card(copy.card())),"Board copy lost current sleep");
            f.e.expireTurnModifiers();check(BattleSleep.active(unit)&&!BattleSleep.active(f.e.card(copy.card())),"Copy used original controller expiry");
            f.e.cards.control(unit.id,A);f.e.drain();check(BattleSleep.active(unit),"Control change woke the creature");
            f.e.state.turn+=2;f.e.expireTurnModifiers();check(!BattleSleep.active(unit),"Sleep did not follow new controller");
        });
        checks.run("sleep: ordinary return clears sleep and replay applies it again; removal uses ledger",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("club",A,Battle.Zone.HAND);
            f.e.cards.playOnBoard(unit,unit.pose);f.e.drain();f.e.cards.returned(unit.id);f.e.drain();
            check(!BattleSleep.active(unit)&&unit.zone==Battle.Zone.HAND,"Ordinary return retained sleep");
            f.e.cards.playOnBoard(unit,unit.pose);f.e.drain();check(BattleSleep.active(unit),"Replay did not sleep");
            f.e.cards.configureEffects(unit.id,false,null,true,true);f.e.drain();check(!BattleSleep.active(unit),"Effect removal missed native sleep");
        });
    }
}
