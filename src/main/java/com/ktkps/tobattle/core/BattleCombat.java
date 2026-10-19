package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.CardDefinition.Type;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Shared authoritative combat queries used by execution and visible snapshots. */
final class BattleCombat {
    private final BattleState state;
    BattleCombat(BattleState state) { this.state = state; }
    Card weapon(UUID owner) {
        return state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA && card.controller.equals(owner)
                && card.type() == Type.WEAPON && card.durability > 0).findFirst().orElse(null);
    }
    int attack(Card card) {
        if (card.type() != Type.HERO) return Math.max(0, card.attack);
        Card weapon = weapon(card.controller); return weapon == null ? 0 : Math.max(0, weapon.attack);
    }
    CardDefinition.AttackMode attackMode(Card card) {
        Card weapon = card.type() == Type.HERO ? weapon(card.controller) : null;
        return weapon == null ? card.definition.attackMode() : weapon.definition.attackMode();
    }
    boolean canAutoAttack(Card card) {
        return readyToAttack(card) && !attackSkipped(card);
    }
    boolean attackSkipped(Card card) {
        if (card.zone != Battle.Zone.PLAY_AREA) return false;
        return card.type() == Type.HERO ? state.players.get(card.controller).heroSkippedAttackTurn == state.turn
                : card.type() == Type.CREATURE && card.skippedAttackTurn == state.turn;
    }
    boolean readyToAttack(Card card) {
        if (card.zone != Battle.Zone.PLAY_AREA || !card.controller.equals(state.active) || !card.attackAllowed
                || card.health <= 0 || attack(card) <= 0) return false;
        if (card.type() == Type.HERO) return state.players.get(card.controller).heroAttackedTurn != state.turn;
        return card.type() == Type.CREATURE && card.attackedTurn != state.turn
                && (card.enteredTurn < state.turn || card.entryAttackAllowed);
    }
    Card target(Card attacker) {
        UUID opponent = state.players.keySet().stream().filter(player -> !player.equals(attacker.controller)).findFirst().orElseThrow();
        List<Card> creatures = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && card.type() == Type.CREATURE && card.health > 0 && card.controller.equals(opponent)).toList();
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
