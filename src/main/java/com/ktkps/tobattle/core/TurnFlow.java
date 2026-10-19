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
        execution.changeResource(state.active, Resource.ENERGY, null, Operation.SET, state.players.get(state.active).maximum);
        if (!firstTurn) execution.drawCards(state.active, 1);
        if (execution.finished()) return;
        execution.boardHooks(Hook.TURN_START);
        execution.stage(Battle.Stage.ACTIVE);
    }
    void end() {
        execution.stage(Battle.Stage.END_LOCK);
        execution.releaseHolds(null, "TURN_END");
        execution.stage(Battle.Stage.ATTACKS);
        while (!execution.finished()) {
            execution.work.step();
            Card attacker = state.cards.values().stream().filter(execution.combat::canAutoAttack)
                    .min(Comparator.comparingDouble((Card card) -> card.pose.x())
                            .thenComparingDouble(card -> card.pose.y()).thenComparingLong(card -> card.id)).orElse(null);
            if (attacker == null) break;
            execution.autoAttack(attacker, execution.combat.target(attacker));
        }
        if (execution.finished()) return;
        execution.stage(Battle.Stage.END_EFFECTS);
        execution.boardHooks(Hook.TURN_END);
        if (execution.finished()) return;
        execution.stage(Battle.Stage.CLEANUP);
        for (Card card : List.copyOf(state.cards.values())) {
            execution.work.step();
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.SPELL) {
                execution.depart(card, card.departure(), "TURN_CLEANUP");
            }
        }
        execution.expireTurnModifiers();
        if (execution.finished()) return;
        UUID previous = state.active;
        state.active = state.players.keySet().stream().filter(player -> !player.equals(previous)).findFirst().orElseThrow();
        state.turn = Math.incrementExact(state.turn);
        begin(false);
    }
}
