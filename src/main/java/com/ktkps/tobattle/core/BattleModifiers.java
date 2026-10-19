package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.EffectRuntime.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Ordered stat ledger and side-effect-free continuous queries. Card fields are its derived cache. */
final class BattleModifiers {
    record Modifier(long sequence, long order, long source, long target, Property property, Operation operation,
                    int value, long expiresTurn, String key, boolean onBoard, boolean retainOnReturn) {}
    private record Key(long source, long target, Property property, String key) {}
    private record Numbers(int attack, int maximum, int health) {}
    private final UUID battle;
    private final BattleState state;
    private final BattleContent content;
    private final EffectRuntime runtime;
    private final Work work;
    private final BiConsumer<Card, Map<String, Integer>> changed;

    BattleModifiers(UUID battle, BattleState state, BattleContent content, EffectRuntime runtime, Work work, BiConsumer<Card, Map<String, Integer>> changed) {
        this.battle = battle; this.state = state; this.content = content; this.runtime = runtime; this.work = work; this.changed = changed;
    }
    void add(long source, long target, Property property, Operation operation, int value, Duration duration, boolean retainOnReturn) {
        Objects.requireNonNull(operation); Objects.requireNonNull(duration);
        work.step(); validate(target, property, false);
        if (duration == Duration.TURN_END && state.modifierExpiryTurn >= state.turn) return;
        long sequence = next();
        put(new Modifier(sequence, sequence, source, target, property, operation, value,
                duration == Duration.TURN_END ? state.turn : 0, null, state.cards.get(target).zone == Battle.Zone.PLAY_AREA, retainOnReturn));
    }
    void expireTurn() {
        state.modifierExpiryTurn = state.turn;
        state.modifiers.values().removeIf(modifier -> modifier.expiresTurn() > 0 && modifier.expiresTurn() <= state.turn);
    }
    private long next() { state.modifierSequence = Math.incrementExact(state.modifierSequence); return state.modifierSequence; }
    private void put(Modifier modifier) {
        if (!state.modifiers.containsKey(modifier.sequence()) && state.modifiers.size() >= 4096) throw new IllegalStateException("Modifier limit exceeded");
        state.modifiers.put(modifier.sequence(), modifier);
    }
    private void validate(long target, Property property, boolean continuous) {
        Card card = state.cards.get(target);
        if (card == null || (continuous ? card.zone != Battle.Zone.PLAY_AREA
                : card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.ASH || card.zone == Battle.Zone.DISCARD)) {
            throw new IllegalArgumentException("Invalid modifier target");
        }
        if (property == Property.ATTACK) {
            if (card.type() == CardDefinition.Type.HERO) throw new IllegalArgumentException("Hero has no intrinsic attack");
        } else if (property == Property.MAXIMUM_HEALTH) {
            if (card.type() != CardDefinition.Type.CREATURE && card.type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Health requires character");
        } else throw new IllegalArgumentException("Modifier supports attack and maximum_health");
    }
    private static boolean active(Card card) {
        if (card.zone != Battle.Zone.PLAY_AREA) return false;
        return switch (card.type()) {
            case CREATURE, HERO -> card.health > 0;
            case WEAPON -> card.durability > 0;
            case SPELL -> true;
        };
    }
    private boolean reconcile() {
        Map<Key, Modifier> previous = new HashMap<>();
        for (Modifier modifier : state.modifiers.values()) {
            work.step();
            if (modifier.key() != null) previous.put(new Key(modifier.source(), modifier.target(), modifier.property(), modifier.key()), modifier);
        }
        for (Card source : state.cards.values()) {
            if (!active(source)) source.continuousSince = 0;
            else if (source.definition.programs().containsKey(CardDefinition.Hook.CONTINUOUS) && source.continuousSince == 0) source.continuousSince = next();
        }
        Map<Key, Modifier> expected = new LinkedHashMap<>();
        var sources = state.cards.values().stream().filter(card -> active(card) && card.definition.programs().containsKey(CardDefinition.Hook.CONTINUOUS))
                .sorted(Comparator.comparingLong(card -> card.continuousSince)).toList();
        // Every source sees the same pass; no source's new descriptors are applied during these queries.
        for (Card source : sources) {
            work.step(); var player = state.players.get(source.controller);
            var context = new Context(battle, source.controller, state.active, player.hero, source.id, null, null,
                    "CONTINUOUS", player.resources(), Battle.visibleCards(state, source.controller), null, null, null, source.definition.data(), state.turn, state.stage, state.players.keySet().stream().filter(id -> !id.equals(source.controller)).findFirst().orElseThrow());
            String program = source.definition.programs().get(CardDefinition.Hook.CONTINUOUS);
            for (Continuous effect : runtime.continuous(content.programs().get(program), context, work)) {
                Objects.requireNonNull(effect.operation());
                work.step(); validate(effect.target(), effect.property(), true);
                if (effect.key() == null || effect.key().isBlank() || effect.key().length() > 128) throw new IllegalArgumentException("Invalid continuous key");
                Key key = new Key(source.id, effect.target(), effect.property(), effect.key());
                Modifier old = previous.get(key);
                long identity = old == null ? next() : old.sequence();
                Modifier modifier = new Modifier(identity, old == null ? identity : old.order(), source.id, effect.target(), effect.property(),
                        effect.operation(), effect.value(), 0, effect.key(), true, false);
                if (expected.put(key, modifier) != null) throw new IllegalArgumentException("Duplicate continuous key/target/property");
            }
        }
        if (previous.equals(expected)) return false;
        state.modifiers.values().removeIf(modifier -> modifier.key() != null);
        expected.values().forEach(this::put);
        return true;
    }
    void refresh() {
        Map<Long, Numbers> before = new LinkedHashMap<>();
        Set<Long> lethal = new HashSet<>();
        for (Card card : state.cards.values()) {
            before.put(card.id, new Numbers(card.attack, card.maximumHealth, card.health));
            if (card.zone == Battle.Zone.PLAY_AREA && card.health <= 0
                    && (card.type() == CardDefinition.Type.CREATURE || card.type() == CardDefinition.Type.HERO)) lethal.add(card.id);
        }
        boolean stable = false;
        for (int pass = 0; pass < 32; pass++) {
            work.step(); boolean descriptorsChanged = reconcile();
            Map<Long, ArrayList<Modifier>> ordered = new HashMap<>();
            for (Modifier modifier : state.modifiers.values().stream().sorted(Comparator.comparingLong(Modifier::order).thenComparingLong(Modifier::sequence)).toList()) {
                work.step(); ordered.computeIfAbsent(modifier.target(), ignored -> new ArrayList<>()).add(modifier);
            }
            boolean numbersChanged = false;
            for (Card card : state.cards.values()) {
                work.step(); int attack = card.definition.attack(), maximum = card.definition.maxHealth();
                var applied = ordered.get(card.id);
                if (applied != null) for (Modifier modifier : applied) {
                    work.step();
                    if (modifier.property() == Property.ATTACK) attack = apply(attack, modifier);
                    else maximum = apply(maximum, modifier);
                }
                maximum = Math.max(0, maximum);
                Numbers baseline = before.get(card.id);
                int health = maximum > baseline.maximum() && baseline.health() > 0
                        ? Math.addExact(baseline.health(), maximum - baseline.maximum()) : Math.min(baseline.health(), maximum);
                if (lethal.contains(card.id)) health = Math.min(0, baseline.health());
                if (card.zone == Battle.Zone.PLAY_AREA && health <= 0
                        && (card.type() == CardDefinition.Type.CREATURE || card.type() == CardDefinition.Type.HERO)) lethal.add(card.id);
                numbersChanged |= attack != card.attack || maximum != card.maximumHealth || health != card.health;
                card.attack = attack; card.maximumHealth = maximum; card.health = health;
            }
            if (!descriptorsChanged && !numbersChanged) { stable = true; break; }
        }
        if (!stable) throw new IllegalStateException("Continuous effects did not converge");
        for (Card card : state.cards.values()) {
            Numbers old = before.get(card.id);
            if (old.attack() != card.attack || old.maximum() != card.maximumHealth || old.health() != card.health)
                changed.accept(card, Map.of("attack", old.attack(), "maximum_health", old.maximum(), "health", old.health()));
        }
    }
    void resetSource(long source) {
        state.modifiers.values().removeIf(modifier -> modifier.source() == source && modifier.key() != null);
        state.cards.get(source).continuousSince = 0;
    }
    void returned(long target) {
        resetSource(target);
        state.modifiers.values().removeIf(modifier -> modifier.target() == target && (modifier.key() != null || modifier.onBoard() && !modifier.retainOnReturn()));
    }
    void transformed(long target) {
        resetSource(target); state.modifiers.values().removeIf(modifier -> modifier.target() == target);
    }
    void copyTo(long source, long target, boolean board) {
        for (Modifier old : java.util.List.copyOf(state.modifiers.values())) {
            work.step(); if (old.target() != source) continue;
            long sequence = next(); put(new Modifier(sequence, old.order(), old.key() == null && old.source() == source ? target : old.source(), target, old.property(), old.operation(), old.value(),
                    old.expiresTurn(), old.key(), board && old.onBoard(), old.retainOnReturn()));
        }
    }
    private static int apply(int value, Modifier modifier) {
        return modifier.operation() == Operation.SET ? modifier.value() : Math.addExact(value, modifier.value());
    }
}
