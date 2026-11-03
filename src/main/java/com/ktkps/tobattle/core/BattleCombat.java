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
        if(card.type()==Type.BUILDING)return 0;
        if (card.type() != Type.HERO) return Math.max(0, card.attack);
        Card weapon = weapon(card.controller); return weapon == null ? 0 : Math.max(0, weapon.attack);
    }
    boolean canRetaliate(Card card){
        return card.zone==Battle.Zone.PLAY_AREA && card.health>0 && card.retaliationAllowed
                && (card.type()==Type.CREATURE || card.type()==Type.HERO) && attack(card)>0;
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
        if (card.type() == Type.HERO) {
            var player = state.players.get(card.controller);
            return (player.heroAutomaticAttemptTurn == state.turn ? player.heroAutomaticAttempts : 0) < card.attackCount;
        }
        return card.type() == Type.CREATURE && (card.automaticAttemptTurn == state.turn ? card.automaticAttempts : 0) < card.attackCount
                && (card.enteredTurn < state.turn || card.entryAttackAllowed);
    }
    String attackError(Card attacker, Card target, boolean forced) {
        if (attacker.zone != Battle.Zone.PLAY_AREA || attacker.health <= 0 || attacker.type() != Type.CREATURE && attacker.type() != Type.HERO
                || attacker.type() == Type.HERO && state.players.get(attacker.controller).hero != attacker.id) return "attacker_unavailable";
        if (!attacker.attackAllowed || attack(attacker) <= 0) return "attack_forbidden";
        if (!forced && !canAutoAttack(attacker)) return "automatic_attack_unavailable";
        if (target == null || target.zone != Battle.Zone.PLAY_AREA || target.health <= 0 || target.type() != Type.HERO && target.type() != Type.CREATURE && target.type()!=Type.BUILDING
                || target.controller.equals(attacker.controller)) return "invalid_attack_target";
        if (!forced && target.id != target(attacker).id) return "automatic_target_required";
        return null;
    }
    void reserveAutomatic(Card card) {
        if (card.type() == Type.HERO) {
            var player = state.players.get(card.controller);
            player.heroAutomaticAttempts = player.heroAutomaticAttemptTurn == state.turn ? Math.incrementExact(player.heroAutomaticAttempts) : 1;
            player.heroAutomaticAttemptTurn = state.turn;
        } else {
            card.automaticAttempts = card.automaticAttemptTurn == state.turn ? Math.incrementExact(card.automaticAttempts) : 1;
            card.automaticAttemptTurn = state.turn;
        }
    }
    Card target(Card attacker) {
        UUID opponent = state.players.keySet().stream().filter(player -> !player.equals(attacker.controller)).findFirst().orElseThrow();
        List<Card> creatures = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && (card.type() == Type.CREATURE || card.type()==Type.BUILDING || card.type()==Type.HERO && card.targetPriority>0) && card.health > 0 && card.controller.equals(opponent)).toList();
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
