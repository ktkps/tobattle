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
        execution.stage(Battle.Stage.START);
        execution.schedule(e -> { if (!firstTurn) e.drawCards(e.state.active, 1); },
                e -> e.boardHooks(Hook.TURN_START), e -> e.stage(Battle.Stage.ACTIVE));
        execution.changeResource(state.active, Resource.ENERGY, null, Operation.SET, state.players.get(state.active).maximum);
    }
    void end() {
        execution.stage(Battle.Stage.END_LOCK);
        execution.releaseHolds(null, "TURN_END");
        execution.stage(Battle.Stage.ATTACKS);
        execution.schedule(e -> new TurnFlow(e).nextAttack());
    }
    private void nextAttack() {
        Card attacker = state.cards.values().stream().filter(execution.combat::canAutoAttack)
                .min(Comparator.comparingDouble((Card card) -> card.pose.x())
                        .thenComparingDouble(card -> card.pose.y()).thenComparingLong(card -> card.id)).orElse(null);
        if (attacker != null) {
            execution.schedule(e -> new TurnFlow(e).nextAttack());
            execution.autoAttack(attacker, execution.combat.target(attacker));
            return;
        }
        execution.stage(Battle.Stage.END_EFFECTS);
        execution.schedule(e -> e.boardHooks(Hook.TURN_END), e -> new TurnFlow(e).cleanup());
    }
    private void cleanup() {
        execution.stage(Battle.Stage.CLEANUP);
        for (Card card : List.copyOf(state.cards.values())) {
            execution.work.step();
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.SPELL) execution.depart(card, card.departure(), "TURN_CLEANUP");
        }
        execution.schedule(e -> new TurnFlow(e).handoff());
        execution.expireTurnModifiers();
    }
    private void handoff() {
        UUID previous = state.active;
        state.active = state.players.keySet().stream().filter(player -> !player.equals(previous)).findFirst().orElseThrow();
        state.turn = Math.incrementExact(state.turn);
        begin(false);
    }
}
