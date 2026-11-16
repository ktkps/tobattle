package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.CardDefinition.Hook;
import com.ktkps.tobattle.core.CardDefinition.Type;
import com.ktkps.tobattle.core.EffectRuntime.Operation;
import com.ktkps.tobattle.core.EffectRuntime.Resource;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Turn sequencing only; all mutations and lifecycle consequences use the shared execution. */
final class TurnFlow {
    private final BattleExecution execution;
    private final BattleState state;
    TurnFlow(BattleExecution execution) { this.execution = execution; this.state = execution.state; }

    void begin(boolean firstTurn) {
        for(var card:state.cards.values())if(card.controller.equals(state.active)&&card.skipOrdinaryAttack){
            card.skipOrdinaryAttack=false;execution.change(BattleChange.Kind.CARD_UPDATED,card.id,"ATTACK_PHASE_RESET");
        }
        execution.schedule(e -> e.turnStep("refill", true),
                e -> e.changeResource(e.state.active, Resource.ENERGY, null, Operation.SET, e.state.players.get(e.state.active).maximum),
                e -> e.turnStep("refill", false), e -> e.turnStep("draw", true),
                e -> { if (!firstTurn) e.drawCards(e.state.active, 1, result -> {}); },
                e -> e.turnStep("draw", false), e -> e.turnStep("start_effects", true),
                e -> e.boardHooks(Hook.TURN_START), e -> e.turnStep("start_effects", false), e -> e.stage(Battle.Stage.ACTIVE));
        execution.startTurnModifiers();
        execution.stage(Battle.Stage.START);
        execution.turnFact(true);
    }
    void end() {
        execution.schedule(e -> {
            e.schedule(next -> {next.turnStep("attacks", true);}, next -> new TurnFlow(next).nextAttack()); e.stage(Battle.Stage.ATTACKS);
        });

        execution.stage(Battle.Stage.END_LOCK);
    }
    private void nextAttack() {
        Card attacker = state.cards.values().stream().filter(card -> execution.combat.canAutoAttack(card) || execution.buildings.queued(card))
                .min(BattleCombat.TABLE_ORDER).orElse(null);
        if (attacker != null) {
            execution.schedule(e -> new TurnFlow(e).nextAttack());
            if(execution.buildings.queued(attacker))execution.buildings.demolish(attacker);
            else new BattleAttacks(execution).attack(attacker.id, null, false, ignored -> {});
            return;
        }
        execution.schedule(e -> e.turnStep("attacks", false), e -> new TurnFlow(e).beginEndEffects());
    }
    private void beginEndEffects() {
        execution.schedule(e -> e.turnStep("end_effects", true), e -> e.boardHooks(Hook.TURN_END),
                e -> e.turnStep("end_effects", false), e -> new TurnFlow(e).beginCleanup());
        execution.stage(Battle.Stage.END_EFFECTS);
    }
    private void beginCleanup() {
        execution.schedule(e -> e.turnStep("cleanup", true), e -> new TurnFlow(e).cleanup()); execution.stage(Battle.Stage.CLEANUP);
    }
    private void cleanup() {
        execution.schedule(e -> e.turnStep("cleanup", false), e -> {
            e.schedule(next -> new TurnFlow(next).handoff()); e.turnFact(false);
        });
        for (Card card : List.copyOf(state.cards.values())) {
            execution.work.step();
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.SPELL && card.cleanupAllowed) execution.depart(card, card.departure(), "TURN_CLEANUP");
        }
        execution.expireTurnModifiers();
    }
    private void handoff() {
        UUID previous = state.active;
        state.active = state.players.keySet().stream().filter(player -> !player.equals(previous)).findFirst().orElseThrow();
        state.turn = Math.incrementExact(state.turn);
        begin(false);
    }
}
