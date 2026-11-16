package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.CardDefinition.Type;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Shared authoritative combat queries used by execution and visible snapshots. */
final class BattleCombat {
    static final Comparator<Card> TABLE_ORDER=Comparator.comparingDouble((Card c)->c.pose.x()).thenComparingDouble(c->c.pose.y()).thenComparingLong(c->c.id);
    private final BattleState state;
    private final java.util.Map<Long,BoardGeometry.Pose> poses;

    BattleCombat(BattleState state){this(state,java.util.Map.of());}
    BattleCombat(BattleState state,java.util.Map<Long,BoardGeometry.Pose> poses){this.state=state;this.poses=poses;}
    private BoardGeometry.Pose pose(Card card){return poses.getOrDefault(card.id,card.pose);}
    Card weapon(UUID owner) {
        return state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA && card.controller.equals(owner)
                && card.type() == Type.ITEM && card.equipped && card.durability > 0).findFirst().orElse(null);
    }
    int attack(Card card) {
        if(card.type()==Type.STRUCTURE)return 0;
        if (card.type() != Type.HERO) return Math.max(0, card.attack);
        Card weapon = weapon(card.controller); return weapon == null ? 0 : Math.max(0, weapon.attack);
    }
    boolean canRetaliate(Card card){
        return card.zone==Battle.Zone.PLAY_AREA && card.alive() && card.retaliationAllowed
                && (card.type()==Type.CREATURE || card.type()==Type.HERO) && attack(card)>0;
    }
    boolean canAutoAttack(Card card) {
        return !card.skipOrdinaryAttack&&readyToAttack(card);
    }
    boolean readyToAttack(Card card) {
        if (card.zone != Battle.Zone.PLAY_AREA || !card.controller.equals(state.active) || !card.attackAllowed
                || BattleSleep.active(card) || !card.alive() || attack(card) <= 0) return false;
        if (card.type() == Type.HERO) {
            var player = state.players.get(card.controller);
            return (player.heroAutomaticAttemptTurn == state.turn ? player.heroAutomaticAttempts : 0) < card.attackCount;
        }
        return card.type() == Type.CREATURE && (card.automaticAttemptTurn == state.turn ? card.automaticAttempts : 0) < card.attackCount;
    }
    String attackError(Card attacker, Card target, boolean forced) {
        if (attacker.zone != Battle.Zone.PLAY_AREA || !attacker.alive() || attacker.type() != Type.CREATURE && attacker.type() != Type.HERO
                || attacker.type() == Type.HERO && state.players.get(attacker.controller).hero != attacker.id) return "attacker_unavailable";
        if (!attacker.attackAllowed || BattleSleep.active(attacker) || attack(attacker) <= 0) return "attack_forbidden";
        if (!forced && !canAutoAttack(attacker)) return "automatic_attack_unavailable";
        if (target == null || target.zone != Battle.Zone.PLAY_AREA || !target.alive() || target.type() != Type.HERO && target.type() != Type.CREATURE && target.type()!=Type.STRUCTURE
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
        UUID opponent=state.players.keySet().stream().filter(p->!p.equals(attacker.controller)).findFirst().orElseThrow();
        var candidates=state.cards.values().stream().filter(c->c.zone==Battle.Zone.PLAY_AREA&&c.alive()&&c.controller.equals(opponent)
                &&(c.type()==Type.CREATURE||c.type()==Type.STRUCTURE||c.type()==Type.HERO)).toList();
        Comparator<Card> nearest=Comparator.comparingDouble((Card c)->BoardGeometry.distanceSquared(pose(attacker),pose(c))).thenComparingLong(c->c.id);
        int priority=candidates.stream().mapToInt(c->c.targetPriority).max().orElse(0);
        if(priority>0){var preferred=candidates.stream().filter(c->c.targetPriority==priority).toList();return preferred.stream().filter(c->BoardGeometry.inRay(pose(attacker),pose(c))).min(nearest).orElseGet(()->preferred.stream().min(nearest).orElseThrow());}
        return candidates.stream().filter(c->BoardGeometry.inRay(pose(attacker),pose(c))).min(nearest).orElse(state.cards.get(state.players.get(opponent).hero));
    }
    java.util.List<Battle.AttackRay> rays(Card source){
        if(source.zone!=Battle.Zone.PLAY_AREA||!source.alive()||attack(source)<=0)return java.util.List.of();
        var target=target(source);
        return java.util.List.of(new Battle.AttackRay(CardSide.FRONT,target.id,BoardGeometry.incoming(pose(source),pose(target))));
    }

}
