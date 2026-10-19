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
            Card attacker = state.cards.values().stream().filter(execution::canAutoAttack)
                    .min(Comparator.comparingDouble((Card card) -> card.pose.x())
                            .thenComparingDouble(card -> card.pose.y()).thenComparingLong(card -> card.id)).orElse(null);
            if (attacker == null) break;
            execution.autoAttack(attacker, target(attacker));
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
        UUID previous = state.active;
        state.active = state.players.keySet().stream().filter(player -> !player.equals(previous)).findFirst().orElseThrow();
        state.turn = Math.incrementExact(state.turn);
        begin(false);
    }
    private Card target(Card attacker) {
        UUID opponent = state.players.keySet().stream().filter(player -> !player.equals(attacker.owner)).findFirst().orElseThrow();
        List<Card> creatures = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && card.type() == Type.CREATURE && card.health > 0 && card.owner.equals(opponent)).toList();
        Comparator<Card> nearest = Comparator.comparingDouble((Card card) -> BoardGeometry.distanceSquared(attacker.pose, card.pose))
                .thenComparingLong(card -> card.id);
        int priority = creatures.stream().mapToInt(card -> card.targetPriority).max().orElse(0);
        if (priority > 0) {
            List<Card> preferred = creatures.stream().filter(card -> card.targetPriority == priority).toList();
            Card inRay = preferred.stream().filter(card -> BoardGeometry.inRay(attacker.pose, card.pose)).min(nearest).orElse(null);
            return inRay != null ? inRay : preferred.stream().min(nearest).orElseThrow();
        }
        return creatures.stream().filter(card -> BoardGeometry.inRay(attacker.pose, card.pose)).min(nearest)
                .orElse(state.cards.get(state.players.get(opponent).hero));
    }
}
