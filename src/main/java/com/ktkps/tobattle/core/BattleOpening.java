package com.ktkps.tobattle.core;

import java.util.*;

/** Opening decisions and setup-only zone changes. No clock, presentation or ordinary draw triggers. */
final class BattleOpening {
    private BattleOpening(){}
    static boolean canReplace(BattleState state,UUID actor){
        long hand=state.cards.values().stream().filter(c -> c.controller.equals(actor) && c.zone==Battle.Zone.HAND).count();
        return hand>0 && state.cards.values().stream().filter(c -> c.controller.equals(actor) && c.zone==Battle.Zone.DRAW).count()>=hand;
    }
    static void decide(BattleExecution e,UUID actor,boolean replace){
        if(replace){
            var hand=e.cards.zones.cards(actor,Battle.Zone.HAND);
            var pool=e.random.shuffled(e.cards.zones.cards(actor,Battle.Zone.DRAW));
            var selected=List.copyOf(pool.subList(0,hand.size()));
            for(var card:hand){e.work.step();e.cards.zones.place(card,Battle.Zone.DRAW);e.projectCard(card,"MULLIGAN_RETURN");}
            for(var card:selected){e.work.step();e.cards.zones.place(card,Battle.Zone.HAND);e.projectCard(card,"MULLIGAN_DRAW");}
            var remainder=e.random.shuffled(e.cards.zones.cards(actor,Battle.Zone.DRAW));e.cards.zones.reorder(remainder);
            e.random.remember("mulligan",selected.stream().map(c -> new ProgramData.Reference(e.id,ProgramData.Kind.CARD,Long.toString(c.id))).toList());
        }
        e.state.players.get(actor).openingReady=true;
        e.change(BattleChange.Kind.OPENING_READY,0,"OPENING_READY");
        if(e.state.players.values().stream().allMatch(p -> p.openingReady))start(e);
    }
    static void expire(BattleExecution e){
        e.state.players.values().forEach(p -> p.openingReady=true);
        e.change(BattleChange.Kind.OPENING_READY,0,"OPENING_TIMEOUT");start(e);
    }
    private static void start(BattleExecution e){
        e.stage(Battle.Stage.START);
        List<BattlePrograms.Task> tasks=new ArrayList<>();
        for(var player:e.state.players.values())tasks.add(next -> next.hook(next.state.cards.get(player.hero),CardDefinition.Hook.ENTER_BOARD,null));
        for(var player:e.state.players.values())tasks.add(next -> next.hook(next.state.cards.get(player.hero),CardDefinition.Hook.BATTLE_START,null));
        tasks.add(next -> new TurnFlow(next).begin(true));e.schedule(tasks.toArray(BattlePrograms.Task[]::new));
    }
}
