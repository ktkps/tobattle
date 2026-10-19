package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.BattleState.Player;
import com.ktkps.tobattle.core.CardDefinition.Hook;
import com.ktkps.tobattle.core.CardDefinition.Type;
import com.ktkps.tobattle.core.EffectRuntime.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Owns mutation, effect boundaries and immediate lifecycle consequences within one root command. */
final class BattleExecution {
    final BattleState state;
    final Work work;
    final BattleCombat combat;
    private final UUID id;
    private final BattleContent content;
    private final EffectRuntime runtime;
    private final List<Battle.Event> events;
    private final BattleTriggers triggers;
    private final BattleModifiers modifiers;
    private long damageGroup;

    BattleExecution(UUID id, BattleContent content, EffectRuntime runtime, BattleState state,
                    List<Battle.Event> events, Work work) {
        this.id = id; this.content = content; this.runtime = runtime; this.state = state;
        this.events = events; this.work = work; this.combat = new BattleCombat(state);
        this.triggers = new BattleTriggers(state, work, sourceOrder(true), this::finished, this::react);
        this.modifiers = new BattleModifiers(id, state, content, runtime, work,
                card -> cardEvent(card, "card_recalculated", Map.of("card", Long.toString(card.id))));
    }
    boolean finished() { return state.stage == Battle.Stage.FINISHED || state.stage == Battle.Stage.FAULTED; }
    void event(String name, Map<String, String> values) { events.add(new Battle.Event(++state.sequence, name, values, Set.of())); }
    void publicEvent(String name, Map<String, String> values) {
        events.add(new Battle.Event(++state.sequence, name, values, state.players.keySet()));
    }
    private void privateEvent(UUID viewer, String name, Map<String, String> values) {
        events.add(new Battle.Event(++state.sequence, name, values, Set.of(viewer)));
    }
    private void cardEvent(Card card, String name, Map<String, String> values) {
        // Visibility is captured at the effect boundary, before subsequent effects can move the card.
        Set<UUID> viewers = state.players.keySet().stream().filter(card::faceVisibleTo).collect(Collectors.toSet());
        events.add(new Battle.Event(++state.sequence, name, values, viewers, Battle.cardView(state, card, card.owner)));
    }
    void stage(Battle.Stage stage) {
        if (!finished()) { state.stage = stage; publicEvent("stage_changed", Map.of("stage", stage.name(), "turn", Long.toString(state.turn))); }
    }
    void toggleAttackSkip(Card card) {
        boolean skip = !combat.attackSkipped(card);
        long turn = skip ? state.turn : 0;
        if (card.type() == Type.HERO) state.players.get(card.owner).heroSkippedAttackTurn = turn;
        else card.skippedAttackTurn = turn;
        cardEvent(card, "attack_skip_changed", Map.of("card", Long.toString(card.id), "skipped", Boolean.toString(skip)));
    }
    Card create(UUID owner, CardDefinition definition, Battle.Zone zone, BoardGeometry.Pose pose) {
        work.step();
        Card card = new Card(++state.nextCard, owner, definition, zone, pose, state.turn);
        state.cards.put(card.id, card); return card;
    }
    BoardGeometry.Pose placement(UUID owner) {
        Card hero = state.cards.get(state.players.get(owner).hero);
        // Provisional placement can overlap; increasing the creature limit must not exceed coordinate bounds.
        int slot = (int) (Battle.creatureCount(state, owner) % 4);
        return new BoardGeometry.Pose(-90 + 60 * slot, hero.pose.y() > 0 ? 60 : -60, hero.pose.angle());
    }
    void hook(Card source, Hook hook, Long sacrificed) {
        hook(source, hook, sacrificed, null);
    }
    private void hook(Card source, Hook hook, Long sacrificed, Long target) {
        if (finished()) return;
        String program = source.definition.programs().get(hook);
        if (program == null) return;
        invoke(source, program, hook.name(), sacrificed, target, null, null);
    }
    private void invoke(Card source, String program, String trigger, Long sacrificed, Long target,
                        BattleSignal event, Battle.CardView sourceAtTrigger) {
        if (finished()) return;
        work.enter();
        try {
            Player player = state.players.get(source.owner);
            Context context = new Context(id, source.owner, state.active, player.hero, source.id, sacrificed, target,
                    trigger, player.resources(), Battle.visibleCards(state, source.owner), event, sourceAtTrigger);
            runtime.execute(content.programs().get(program), context, host(source.owner, source.id), work);
        } finally { work.leave(); }
    }
    private void react(BattleTriggers.Invocation reaction) {
        Card source = state.cards.get(reaction.source().id());
        Map<String, String> values = Map.of("card", Long.toString(source.id), "event", reaction.event().kind().name(),
                "event_sequence", Long.toString(reaction.event().sequence()), "event_card", Long.toString(reaction.event().card().id()));
        publicEvent("trigger_started", values);
        invoke(source, reaction.program(), reaction.event().kind().name(), null, null, reaction.event(), reaction.source());
        if (!finished()) publicEvent("trigger_finished", values);
    }
    void sacrifice(Card card) {
        triggers.batch(() -> {
            var listeners = triggers.capture();
            publicEvent("sacrifice_accepted", Map.of("actor", card.owner.toString(), "card", Long.toString(card.id)));
            card.zone = Battle.Zone.SACRIFICE_AREA;
            burn(card.id, "SACRIFICE");
            triggers.emit(new BattleSignal(BattleSignal.Kind.CARD_SACRIFICED, ++state.signalSequence,
                    Battle.cardView(state, card, card.owner), Battle.Zone.HAND, Battle.Zone.ASH, "SACRIFICE"), listeners);
            Card hero = state.cards.get(state.players.get(card.owner).hero);
            hook(hero, Hook.SACRIFICE, card.id);
            if (!finished()) publicEvent("sacrifice_finished", Map.of("hero", Long.toString(hero.id)));
        });
    }
    void boardHooks(Hook hook) {
        // Snapshot membership and order; sources created during this event do not receive it retroactively.
        List<Card> sources = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA)
                .sorted(sourceOrder(false)).toList();
        for (Card card : sources) {
            work.step();
            if (finished()) return;
            if (card.zone == Battle.Zone.PLAY_AREA) hook(card, hook, null);
        }
    }
    Comparator<Card> sourceOrder(boolean death) {
        Comparator<Card> geometry = Comparator.comparingDouble((Card card) -> card.pose.x());
        geometry = geometry.thenComparingDouble(card -> death ? -card.pose.y() : card.pose.y());
        return Comparator.comparingInt((Card card) -> card.owner.equals(state.active) ? 0 : 1)
                .thenComparing(geometry).thenComparingLong(card -> card.id);
    }
    void play(Card card, BoardGeometry.Pose pose, Long target) {
        work.step();
        changeResource(card.owner, Resource.ENERGY, null, Operation.ADD, -card.definition.cost());
        if (finished()) return;
        publicEvent("card_played", Map.of("card", Long.toString(card.id), "actor", card.owner.toString(),
                "target", target == null ? "0" : Long.toString(target)));
        if (card.type() == Type.HERO) {
            installHero(card, pose);
        } else {
            if (card.type() == Type.WEAPON) {
                Card previous = combat.weapon(card.owner);
                if (previous != null) { previous.durability = 0; depart(previous, previous.departure(), "WEAPON_REPLACED"); }
            }
            enterBoard(card, pose == null ? placement(card.owner) : pose, "card_entered_board");
        }
        if (!finished()) hook(card, Hook.PLAY, null, target);
    }
    void replaceHero(UUID participant, String definition) {
        Card previous = state.cards.get(state.players.get(participant).hero);
        Card replacement = create(participant, content.card(definition), Battle.Zone.HAND, previous.pose);
        installHero(replacement, null);
    }
    private void installHero(Card card, BoardGeometry.Pose pose) {
        Player player = state.players.get(card.owner);
        Card previous = state.cards.get(player.hero);
        previous.health = 0;
        depart(previous, Battle.Zone.VOID, "HERO_REPLACED");
        player.hero = card.id;
        publicEvent("hero_replaced", Map.of("participant", card.owner.toString(), "previous", Long.toString(previous.id),
                "current", Long.toString(card.id)));
        enterBoard(card, pose == null ? previous.pose : pose, "card_entered_board");
    }
    private void enterBoard(Card card, BoardGeometry.Pose pose, String fact) {
        card.zone = Battle.Zone.PLAY_AREA; card.pose = pose; card.enteredTurn = state.turn;
        cardEvent(card, fact, Map.of("card", Long.toString(card.id), "definition", card.definition.id()));
        settle();
        if (!finished() && card.zone == Battle.Zone.PLAY_AREA) hook(card, Hook.ENTER_BOARD, null);
    }
    void autoAttack(Card attacker, Card target) {
        work.step();
        attacker.attackedTurn = state.turn;
        Card equipped = attacker.type() == Type.HERO ? combat.weapon(attacker.owner) : null;
        if (attacker.type() == Type.HERO) state.players.get(attacker.owner).heroAttackedTurn = state.turn;
        publicEvent("attack_started", Map.of("attacker", Long.toString(attacker.id), "target", Long.toString(target.id)));
        List<Hit> hits = new ArrayList<>();
        hits.add(new Hit(target.id, combat.attack(attacker)));
        // Ranged and hybrid attacks do not receive retaliation; hybrid can retaliate against melee.
        if (combat.attackMode(attacker) == CardDefinition.AttackMode.MELEE
                && combat.attackMode(target) != CardDefinition.AttackMode.RANGED && combat.attack(target) > 0) {
            hits.add(new Hit(attacker.id, combat.attack(target)));
        }
        // Weapon wear and grouped combat damage share one commit boundary before lethal checks.
        applyDamage(hits, equipped);
        publicEvent("attack_finished", Map.of("attacker", Long.toString(attacker.id), "target", Long.toString(target.id)));
    }
    private Host host(UUID actor, long source) {
        return new Host() {
            @Override public int change(Resource resource, String token, Operation operation, int value) {
                requireRunning(); return changeResource(actor, resource, token, operation, value);
            }
            @Override public DrawResult draw(int count) { requireRunning(); return drawCards(actor, count); }
            @Override public List<HealthResult> damage(List<Hit> targets) { requireRunning(); return applyDamage(targets, null); }
            @Override public HealthResult heal(long target, int amount) {
                requireRunning(); work.step(); nonnegative(amount);
                Card card = living(target); int before = card.health;
                card.health = (int) Math.min(card.maximumHealth, (long) before + amount);
                int after = card.health;
                publicEvent("health_restored", Map.of("card", Long.toString(target), "amount", Integer.toString(after - before)));
                settle(); return new HealthResult(target, after - before, before, after);
            }
            @Override public void burn(long target) { requireRunning(); BattleExecution.this.burn(target, "EFFECT"); }
            @Override public void changeCard(long target, Property property, Operation operation, int value) {
                requireRunning(); BattleExecution.this.changeCard(source, target, property, operation, value);
            }
            @Override public void modifyCard(long target, Property property, Operation operation, int value, Duration duration) {
                requireRunning();
                if (card(target).zone != Battle.Zone.PLAY_AREA) throw new IllegalArgumentException("modify_card requires board target");
                modifiers.add(source, target, property, operation, value, duration); settle();
            }
            @Override public long summon(String definition) {
                requireRunning(); work.step(); CardDefinition template = content.card(definition);
                if (template.type() != Type.CREATURE) throw new IllegalArgumentException("Summon requires creature definition");
                if (Battle.creatureCount(state, actor) >= state.players.get(actor).creatureLimit) return 0;
                Card card = create(actor, template, Battle.Zone.HAND, placement(actor));
                enterBoard(card, card.pose, "card_summoned"); return card.id;
            }
            @Override public boolean finished() { return BattleExecution.this.finished(); }
        };
    }
    private void requireRunning() { if (finished()) throw new IllegalStateException("Battle execution has stopped"); }
    int changeResource(UUID actor, Resource resource, String token, Operation operation, int value) {
        work.step(); Player player = state.players.get(actor);
        int before = switch (resource) {
            case ENERGY -> player.energy;
            case MAXIMUM_ENERGY -> player.maximum;
            case ENERGY_CAP -> player.cap;
            case CREATURE_LIMIT -> player.creatureLimit;
            case HAND_LIMIT -> player.handLimit;
            case TOKEN -> { CardDefinition.requireId(token); yield player.tokens.getOrDefault(token, 0); }
        };
        int next = operation == Operation.ADD ? Math.addExact(before, value) : value;
        nonnegative(next);
        if (resource == Resource.MAXIMUM_ENERGY) next = Math.min(next, player.cap);
        if (resource == Resource.ENERGY_CAP && next < player.maximum) throw new IllegalArgumentException("Cap below existing maximum is not supported yet");
        switch (resource) {
            case ENERGY -> player.energy = next;
            case MAXIMUM_ENERGY -> player.maximum = next;
            case ENERGY_CAP -> player.cap = next;
            case CREATURE_LIMIT -> player.creatureLimit = next;
            case HAND_LIMIT -> player.handLimit = next;
            case TOKEN -> player.tokens.put(token, next);
        }
        if (next != before) privateEvent(actor, "resource_changed", Map.of("participant", actor.toString(), "resource", resource.name(),
                "token", token == null ? "" : token, "before", Integer.toString(before), "after", Integer.toString(next)));
        if (resource == Resource.HAND_LIMIT) {
            List<Card> hand = zone(actor, Battle.Zone.HAND);
            for (int index = next; index < hand.size(); index++) { work.step(); depart(hand.get(index), Battle.Zone.VOID, "HAND_LIMIT"); }
        }
        settle(); return next;
    }
    DrawResult drawCards(UUID actor, int count) {
        nonnegative(count); List<Long> received = new ArrayList<>(), overflow = new ArrayList<>();
        for (int index = 0; index < count && !finished(); index++) {
            work.step(); Player player = state.players.get(actor);
            List<Card> pile = zone(actor, Battle.Zone.DRAW);
            if (pile.isEmpty()) {
                int fatigue = player.fatigue;
                player.fatigue = Math.addExact(fatigue, 1);
                publicEvent("fatigue", Map.of("participant", actor.toString(), "amount", Integer.toString(fatigue)));
                applyDamage(List.of(new Hit(player.hero, fatigue)), null);
            } else {
                Card card = pile.getFirst();
                boolean full = zone(actor, Battle.Zone.HAND).size() >= player.handLimit;
                card.zone = full ? Battle.Zone.VOID : Battle.Zone.HAND;
                publicEvent("card_drawn", Map.of("participant", actor.toString(), "card", Long.toString(card.id)));
                if (!full) cardEvent(card, "card_view_changed", Map.of("card", Long.toString(card.id)));
                if (full) {
                    overflow.add(card.id);
                    publicEvent("card_departed", Map.of("card", Long.toString(card.id), "from", "DRAW", "to", "VOID", "cause", "HAND_OVERFLOW"));
                } else received.add(card.id);
                settle();
            }
        }
        return new DrawResult(received, overflow);
    }
    List<Card> zone(UUID actor, Battle.Zone zone) {
        return state.cards.values().stream().filter(card -> card.owner.equals(actor) && card.zone == zone).toList();
    }
    void burn(long target, String cause) {
        work.step(); Card card = card(target);
        if (card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.ASH
                || card.type() == Type.HERO && card.zone == Battle.Zone.PLAY_AREA) {
            throw new IllegalArgumentException("Card cannot be burned in its current state");
        }
        if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.CREATURE) {
            card.health = 0;
            settle(card, cause);
        } else { moveBurned(card, cause); settle(); }
    }
    private void moveBurned(Card card, String cause) {
        Battle.Zone from = card.zone;
        if (card.holder != null) release(card, "CARD_LEFT_BOARD");
        card.zone = Battle.Zone.ASH;
        cardEvent(card, "card_burned", Map.of("card", Long.toString(card.id), "from", from.name(), "to", "ASH", "cause", cause));
    }
    private void changeCard(long source, long target, Property property, Operation operation, int value) {
        work.step(); Card card = card(target);
        if (card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.ASH || card.zone == Battle.Zone.DISCARD) {
            throw new IllegalArgumentException("Card is outside mutable zones");
        }
        int before = switch (property) {
            case ATTACK -> card.attack;
            case HEALTH -> card.health;
            case MAXIMUM_HEALTH -> card.maximumHealth;
            case DURABILITY -> card.durability;
            case ATTACK_ALLOWED -> card.attackAllowed ? 1 : 0;
            case ENTRY_ATTACK_ALLOWED -> card.entryAttackAllowed ? 1 : 0;
            case TARGET_PRIORITY -> card.targetPriority;
        };
        int next = operation == Operation.ADD ? Math.addExact(before, value) : value;
        switch (property) {
            case ATTACK, MAXIMUM_HEALTH -> {
                if (property == Property.MAXIMUM_HEALTH && next <= 0) throw new IllegalArgumentException("Maximum health must be positive");
                modifiers.add(source, target, property, operation, value, Duration.PERMANENT);
                settle(); return;
            }
            case HEALTH -> { requireCharacter(card); card.health = Math.min(next, card.maximumHealth); }
            case DURABILITY -> {
                if (card.type() != Type.WEAPON) throw new IllegalArgumentException("Durability requires weapon");
                card.durability = next;
            }
            case ATTACK_ALLOWED, ENTRY_ATTACK_ALLOWED -> {
                requireCharacter(card);
                if (operation != Operation.SET || next < 0 || next > 1) throw new IllegalArgumentException("Permission needs SET 0 or 1");
                if (property == Property.ATTACK_ALLOWED) card.attackAllowed = next == 1;
                else card.entryAttackAllowed = next == 1;
            }
            case TARGET_PRIORITY -> { nonnegative(next); card.targetPriority = next; }
        }
        cardEvent(card, "card_changed", Map.of("card", Long.toString(target), "property", property.name(),
                "before", Integer.toString(before), "after", Integer.toString(next)));
        settle();
    }
    private List<HealthResult> applyDamage(List<Hit> hits, Card weaponWear) {
        work.step(); Set<Long> unique = new HashSet<>(); List<HealthResult> result = new ArrayList<>();
        // Validate the entire group and compute every bounded result before writing any health.
        for (Hit hit : hits) {
            work.step(); nonnegative(hit.amount());
            if (!unique.add(hit.target())) throw new IllegalArgumentException("Duplicate damage target");
            Card card = living(hit.target());
            result.add(new HealthResult(card.id, hit.amount(), card.health, Math.subtractExact(card.health, hit.amount())));
        }
        String group = result.isEmpty() ? "" : Long.toString(++damageGroup);
        for (HealthResult hit : result) {
            state.cards.get(hit.target()).health = hit.after();
            publicEvent("damage_applied", Map.of("card", Long.toString(hit.target()), "amount", Integer.toString(hit.amount()),
                    "before", Integer.toString(hit.before()), "after", Integer.toString(hit.after()), "group", group));
        }
        if (weaponWear != null) {
            weaponWear.durability--;
            publicEvent("weapon_worn", Map.of("card", Long.toString(weaponWear.id), "durability", Integer.toString(weaponWear.durability)));
        }
        settle(); return List.copyOf(result);
    }
    void depart(Card card, Battle.Zone destination, String cause) {
        if (card.holder != null) release(card, "CARD_LEFT_BOARD");
        Battle.Zone from = card.zone; card.zone = destination;
        publicEvent("card_departed", Map.of("card", Long.toString(card.id), "from", from.name(), "to", destination.name(), "cause", cause));
    }
    void release(Card card, String reason) {
        UUID previous = card.holder;
        card.holder = null;
        publicEvent("card_released", Map.of("card", Long.toString(card.id), "actor", previous.toString(), "cause", reason));
    }
    void releaseHolds(UUID holder, String reason) {
        for (Card card : state.cards.values()) {
            if (card.holder != null && (holder == null || card.holder.equals(holder))) release(card, reason);
        }
    }
    void settle() {
        settle(null, null);
    }
    private void settle(Card burned, String burnCause) {
        if (finished()) return;
        triggers.batch(() -> settleBatch(burned, burnCause));
    }
    private void settleBatch(Card burned, String burnCause) {
        modifiers.refresh();
        List<Card> deaths = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && card.type() == Type.CREATURE && card.health <= 0).sorted(sourceOrder(true)).toList();
        var listeners = deaths.isEmpty() ? List.<BattleTriggers.Listener>of() : triggers.capture();
        // Capture the entire group before the first departure, including listeners dying in this group.
        for (Card card : deaths) {
            boolean burning = card == burned;
            triggers.emit(new BattleSignal(BattleSignal.Kind.CREATURE_DIED, ++state.signalSequence,
                    Battle.cardView(state, card, card.owner), Battle.Zone.PLAY_AREA, burning ? Battle.Zone.ASH : card.departure(),
                    burning ? "BURN" : "DEATH"), listeners);
        }
        // All lethal objects leave together; every slot is free before the first death hook.
        for (Card card : deaths) {
            if (card == burned) moveBurned(card, burnCause);
            else depart(card, card.departure(), "DEATH");
            publicEvent("creature_died", Map.of("card", Long.toString(card.id)));
        }
        for (Card card : state.cards.values()) {
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.WEAPON && card.durability <= 0) {
                depart(card, card.departure(), "DURABILITY");
            }
        }
        List<UUID> defeated = state.players.entrySet().stream()
                .filter(entry -> state.cards.get(entry.getValue().hero).health <= 0).map(Map.Entry::getKey).toList();
        if (!defeated.isEmpty()) {
            boolean draw = defeated.size() == state.players.size();
            UUID winner = draw ? null : state.players.keySet().stream().filter(player -> !defeated.contains(player)).findFirst().orElseThrow();
            finish(winner, draw, "LETHAL");
            return;
        }
        for (Card card : deaths) { if (finished()) return; hook(card, Hook.DEATH, null); }
    }
    void finish(UUID winner, boolean draw, String reason) {
        if (finished()) return;
        state.winner = winner;
        state.draw = draw;
        state.stage = Battle.Stage.FINISHED;
        triggers.clear();
        releaseHolds(null, "BATTLE_FINISHED");
        publicEvent("battle_finished", Map.of("draw", Boolean.toString(draw), "winner", winner == null ? "" : winner.toString(), "reason", reason));
    }
    void expireTurnModifiers() {
        modifiers.expireTurn();
        settle();
    }
    private Card card(long id) {
        Card card = state.cards.get(id);
        if (card == null) throw new IllegalArgumentException("Unknown battle card");
        return card;
    }
    private Card living(long id) {
        Card card = card(id); requireCharacter(card);
        if (card.zone != Battle.Zone.PLAY_AREA || card.health <= 0) throw new IllegalArgumentException("Target is not a living board character");
        return card;
    }
    private static void requireCharacter(Card card) {
        if (card.type() != Type.HERO && card.type() != Type.CREATURE) throw new IllegalArgumentException("Expected character");
    }
    private static void nonnegative(int value) { if (value < 0) throw new IllegalArgumentException("Expected nonnegative value"); }
}
