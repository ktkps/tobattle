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
    private long currentExecution;

    BattleExecution(UUID id, BattleContent content, EffectRuntime runtime, BattleState state,
                    List<Battle.Event> events, Work work) {
        this.id = id; this.content = content; this.runtime = runtime; this.state = state;
        this.events = events; this.work = work; this.combat = new BattleCombat(state);
        this.triggers = new BattleTriggers(state, work);
        this.modifiers = new BattleModifiers(id, state, content, runtime, work,
                this::recalculated);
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
        if (!finished()) {
            Battle.Stage previous = state.stage; state.stage = stage;
            publicEvent("stage_changed", Map.of("stage", stage.name(), "turn", Long.toString(state.turn)));
            if (previous != stage && previous != Battle.Stage.WAITING && stage != Battle.Stage.WAITING) publish(fact(BattleSignal.Kind.STAGE_CHANGED.key(), null, null, null, "STAGE", 0,
                    Map.of("before", previous.name().toLowerCase(java.util.Locale.ROOT), "after", stage.name().toLowerCase(java.util.Locale.ROOT), "turn", Long.toString(state.turn))));
        }
    }
    void toggleAttackSkip(Card card) {
        boolean skip = !combat.attackSkipped(card);
        long turn = skip ? state.turn : 0;
        if (card.type() == Type.HERO) state.players.get(card.owner).heroSkippedAttackTurn = turn;
        else card.skippedAttackTurn = turn;
        cardEvent(card, "attack_skip_changed", Map.of("card", Long.toString(card.id), "skipped", Boolean.toString(skip)));
    }
    void turnFact(boolean start) {
        publish(fact((start ? BattleSignal.Kind.TURN_STARTED : BattleSignal.Kind.TURN_FINISHED).key(), null, null, null,
                "TURN", 0, Map.of("participant", state.active.toString(), "turn", Long.toString(state.turn))));
    }
    Card create(UUID owner, CardDefinition definition, Battle.Zone zone, BoardGeometry.Pose pose) {
        work.step();
        Card card = new Card(++state.nextCard, owner, definition, zone, pose, state.turn);
        state.cards.put(card.id, card);
        for (var entry : definition.listeners().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var listener = entry.getValue(); var resource = content.programs().get(listener.program());
            var instance = state.programs.instance(card.id, resource, runtime, work);
            var subscription = listener.subscription(entry.getKey());
            runtime.validateSubscription(resource, subscription, work);
            triggers.register(card.id, instance.id(), resource.id(), 0, subscription);
        }
        if (!state.initializing) publish(fact(BattleSignal.Kind.CARD_CREATED.key(), card, null, zone, "CREATE", 0, Map.of()));
        return card;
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
    void schedule(BattlePrograms.Task... tasks) { state.programs.schedule(currentExecution, tasks); }
    void drain() {
        while (!finished() && state.programs.waiting == null && !state.programs.tasks.isEmpty()) {
            work.step(); var next = state.programs.tasks.removeFirst(); state.programs.boundary++; state.programs.action++;
            long parent = currentExecution; currentExecution = next.parent();
            try { next.task().run(this); } finally { currentExecution = parent; }
        }
    }
    private Context context(BattlePrograms.Frame frame) {
        Player player = state.players.get(frame.actor());
        var instance = state.programs.instance(frame.program());
        return new Context(id, frame.actor(), state.active, player.hero, frame.source(), frame.sacrificed(), frame.target(),
                frame.trigger(), player.resources(), Battle.visibleCards(state, frame.actor()), frame.event(), frame.lastKnown(),
                new Invocation(state.programs.root, state.programs.action, frame.id(), frame.parent(), instance.id(), instance.revision(), instance.values(), frame.handler(), frame.registration()),
                card(frame.source()).definition.data(), state.turn, state.stage);
    }
    private void invoke(Card source, String program, String trigger, Long sacrificed, Long target,
                        BattleSignal event, Battle.CardView sourceAtTrigger) {
        long sourceId = source.id, parent = currentExecution;
        schedule(execution -> execution.startProgram(sourceId, program, trigger, sacrificed, target, event, sourceAtTrigger, parent, "run", 0));
    }
    private void startProgram(long sourceId, String program, String trigger, Long sacrificed, Long target,
                              BattleSignal event, Battle.CardView lastKnown, long parent, String handler, long registration) {
        if (finished()) return;
        if (state.programs.frames.size() >= 32) throw new IllegalStateException("Live continuation limit exceeded");
        var source = card(sourceId); var resource = content.programs().get(program);
        var instance = state.programs.instance(sourceId, resource, runtime, work);
        long executionId = ++state.programs.nextExecution;
        var metadata = new BattlePrograms.Frame(executionId, parent, instance.id(), sourceId, source.owner,
                program, trigger, sacrificed, target, event, lastKnown, handler, registration, null);
        Fiber fiber = runtime.start(resource, context(metadata), work);
        state.programs.frames.put(executionId, new BattlePrograms.Frame(executionId, parent, instance.id(), sourceId,
                source.owner, program, trigger, sacrificed, target, event, lastKnown, handler, registration, fiber));
        schedule(execution -> execution.advanceProgram(executionId));
    }
    private void advanceProgram(long executionId) {
        var frame = state.programs.frames.get(executionId);
        if (frame == null || finished()) return;
        // Children scheduled by an operation run before its Lua continuation.
        schedule(execution -> execution.advanceProgram(executionId));
        currentExecution = executionId;
        try {
            Step step = frame.fiber().advance(host(frame));
            if (step instanceof Done) {
                frame.fiber().close(); state.programs.frames.remove(executionId); triggers.endExecution(executionId);
            }
            else if (step instanceof Await wait) {
                var token = UUID.randomUUID();
                state.programs.waiting = new BattlePrograms.Waiting(token, executionId, frame.actor(), wait.reason(), state.stage);
                releaseHolds(null, "PROGRAM_WAIT"); stage(Battle.Stage.WAITING);
            }
        } finally { currentExecution = 0; }
    }
    private Map<UUID, Battle.CardView> snapshots(Card card) {
        Map<UUID, Battle.CardView> views = new java.util.LinkedHashMap<>();
        if (card != null) for (UUID viewer : state.players.keySet()) views.put(viewer, Battle.cardView(state, card, viewer));
        return Map.copyOf(views);
    }
    private BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
                                        long group, Map<String, Object> values) {
        return fact(kind, card, from, to, cause, group, values, state.players.keySet(), snapshots(card));
    }
    private long source() {
        var frame = state.programs.frames.get(currentExecution); return frame == null ? 0 : frame.source();
    }
    private UUID actor(long source) { return source == 0 ? state.active : card(source).owner; }
    private BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
                                        long group, Map<String, Object> values, Set<UUID> audience, Map<UUID, Battle.CardView> views) {
        return fact(kind, card, from, to, cause, group, values, audience, views, source(), actor(source()));
    }
    private BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
                                        long group, Map<String, Object> values, Set<UUID> audience, Map<UUID, Battle.CardView> views,
                                        long source, UUID actor) {
        var frame = state.programs.frames.get(currentExecution);
        Set<UUID> details = card == null || kind.contains(":") ? audience : views.entrySet().stream()
                .filter(entry -> entry.getValue().visibleDefinition() != null).map(Map.Entry::getKey).collect(Collectors.toSet());
        var signal = new BattleSignal(kind, ++state.signalSequence, state.programs.root, state.programs.action,
                currentExecution, frame == null || frame.event() == null ? 0 : frame.event().sequence(), actor, source,
                views, from, to, cause, group, values, audience, details);
        triggers.remember(signal);
        return new BattleTriggers.Delivery(signal, triggers.capture(kind, audience));
    }
    private void publish(BattleTriggers.Delivery... deliveries) {
        List<BattlePrograms.Task> tasks = new ArrayList<>();
        for (var delivery : deliveries) for (var candidate : delivery.candidates()) {
            tasks.add(execution -> execution.runReaction(delivery.event(), candidate));
        }
        state.programs.reactions(currentExecution, tasks.toArray(BattlePrograms.Task[]::new));
    }
    private void runReaction(BattleSignal event, BattleTriggers.Candidate candidate) {
        var reg = triggers.eligible(candidate);
        if (reg == null) return;
        var card = card(reg.source());
        var metadata = new BattlePrograms.Frame(0, currentExecution, reg.program(), card.id, card.owner,
                reg.resource(), event.kind(), null, null, event, candidate.source(), reg.spec().handler(), reg.id(), null);
        Context context = context(metadata); var resource = content.programs().get(reg.resource());
        if (!runtime.condition(resource, reg.spec().active(), context, work)
                || !runtime.condition(resource, reg.spec().condition(), context, work)) return;
        triggers.consume(reg);
        var subject = event.card(card.owner);
        Map<String, String> values = Map.of("card", Long.toString(card.id), "event", event.kind(),
                "event_sequence", Long.toString(event.sequence()), "event_card", subject == null ? "0" : Long.toString(subject.id()));
        cardEvent(card, "trigger_started", values);
        schedule(execution -> execution.cardEvent(execution.card(reg.source()), "trigger_finished", values));
        startProgram(card.id, reg.resource(), event.kind(), null, null, event, candidate.source(), currentExecution, reg.spec().handler(), reg.id());
    }
    private List<BattleTriggers.Delivery> move(Card card, Battle.Zone destination, String cause, String... extraKinds) {
        Battle.Zone from = card.zone; var beforeViews = snapshots(card);
        List<String> kinds = new ArrayList<>(); kinds.add(BattleSignal.Kind.ZONE_CHANGED.key()); kinds.addAll(List.of(extraKinds));
        Map<String, List<BattleTriggers.Candidate>> before = new java.util.LinkedHashMap<>();
        for (String kind : kinds) before.put(kind, triggers.capture(kind, state.players.keySet()));
        card.zone = destination; triggers.leftZone(card.id, destination);
        var views = destination == Battle.Zone.VOID ? beforeViews : snapshots(card);
        List<BattleTriggers.Delivery> facts = new ArrayList<>();
        for (String kind : kinds) {
            var after = fact(kind, card, from, destination, cause, 0, Map.of(), state.players.keySet(), views);
            facts.add(new BattleTriggers.Delivery(after.event(), triggers.combine(kind, before.get(kind), after.candidates())));
        }
        return List.copyOf(facts);
    }
    void sacrifice(Card card) {
        var candidates = triggers.capture(BattleSignal.Kind.CARD_SACRIFICED.key(), state.players.keySet());
        publicEvent("sacrifice_accepted", Map.of("actor", card.owner.toString(), "card", Long.toString(card.id)));
        long heroId = state.players.get(card.owner).hero, sacrificedId = card.id;
        // Acceptance and burning are atomic; the sacrifice-area gesture has no intermediate effect window.
        burn(card.id, "SACRIFICE");
        var occurred = fact(BattleSignal.Kind.CARD_SACRIFICED.key(), card, Battle.Zone.HAND, Battle.Zone.ASH, "SACRIFICE", 0, Map.of());
        var signal = new BattleTriggers.Delivery(occurred.event(), candidates);
        state.programs.afterReactions(currentExecution, execution -> execution.hook(execution.card(heroId), Hook.SACRIFICE, sacrificedId),
                execution -> execution.publicEvent("sacrifice_finished", Map.of("hero", Long.toString(heroId))),
                execution -> execution.publish(signal));
    }
    void boardHooks(Hook hook) {
        // Snapshot membership and order; sources created during this event do not receive it retroactively.
        List<Card> sources = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA)
                .sorted(sourceOrder(false)).toList();
        schedule(sources.stream().map(card -> {
            long sourceId = card.id;
            return (BattlePrograms.Task) execution -> {
                Card current = execution.card(sourceId);
                if (current.zone == Battle.Zone.PLAY_AREA) execution.hook(current, hook, null);
            };
        }).toArray(BattlePrograms.Task[]::new));
    }
    Comparator<Card> sourceOrder(boolean death) {
        Comparator<Card> geometry = Comparator.comparingDouble((Card card) -> card.pose.x());
        geometry = geometry.thenComparingDouble(card -> death ? -card.pose.y() : card.pose.y());
        return Comparator.comparingInt((Card card) -> card.owner.equals(state.active) ? 0 : 1)
                .thenComparing(geometry).thenComparingLong(card -> card.id);
    }
    void play(Card card, BoardGeometry.Pose pose, Long target) {
        work.step();
        long playedId = card.id;
        schedule(execution -> execution.resolvePlay(execution.card(playedId), pose, target));
        changeResource(card.owner, Resource.ENERGY, null, Operation.ADD, -card.definition.cost());
    }
    private void resolvePlay(Card card, BoardGeometry.Pose pose, Long target) {
        var acceptedCandidates = triggers.capture(BattleSignal.Kind.CARD_PLAYED.key(), state.players.keySet());
        publicEvent("card_played", Map.of("card", Long.toString(card.id), "actor", card.owner.toString(),
                "target", target == null ? "0" : Long.toString(target)));
        long playedId = card.id;
        schedule(execution -> execution.hook(execution.card(playedId), Hook.PLAY, null, target),
                execution -> execution.publish(execution.fact(BattleSignal.Kind.PLAY_FINISHED.key(), execution.card(playedId), null, null, "PLAY", 0, Map.of())));
        if (card.type() == Type.HERO) {
            installHero(card, pose);
        } else {
            if (card.type() == Type.WEAPON) {
                Card previous = combat.weapon(card.owner);
                if (previous != null) { previous.durability = 0; depart(previous, previous.departure(), "WEAPON_REPLACED"); }
            }
            enterBoard(card, pose == null ? placement(card.owner) : pose, "card_entered_board");
        }
        var accepted = fact(BattleSignal.Kind.CARD_PLAYED.key(), card, Battle.Zone.HAND, Battle.Zone.PLAY_AREA, "PLAY", 0, Map.of());
        publish(new BattleTriggers.Delivery(accepted.event(), acceptedCandidates));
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
        Battle.Zone from = card.zone;
        card.pose = pose; card.enteredTurn = state.turn;
        var moved = move(card, Battle.Zone.PLAY_AREA, fact);
        cardEvent(card, fact, Map.of("card", Long.toString(card.id), "definition", card.definition.id()));
        long enteredId = card.id;
        schedule(execution -> {
            Card current = execution.card(enteredId);
            if (current.zone == Battle.Zone.PLAY_AREA) execution.hook(current, Hook.ENTER_BOARD, null);
        });
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
        publish(fact(BattleSignal.Kind.CARD_ENTERED_BOARD.key(), card, from, Battle.Zone.PLAY_AREA, fact, 0, Map.of()));
        settle();
    }
    void autoAttack(Card attacker, Card target) {
        work.step(); attacker.attackedTurn = state.turn;
        if (attacker.type() == Type.HERO) state.players.get(attacker.owner).heroAttackedTurn = state.turn;
        publicEvent("attack_started", Map.of("attacker", Long.toString(attacker.id), "target", Long.toString(target.id)));
        long attackerId = attacker.id, targetId = target.id;
        schedule(execution -> execution.resolveAttack(attackerId, targetId));
        publish(fact(BattleSignal.Kind.ATTACK_STARTED.key(), attacker, null, null, "ATTACK", 0,
                Map.of("target", new ProgramData.Reference(id, ProgramData.Kind.CARD, Long.toString(targetId))), state.players.keySet(), snapshots(attacker), attackerId, attacker.owner));
    }
    private void resolveAttack(long attackerId, long targetId) {
        Card attacker = card(attackerId), target = card(targetId);
        if (attacker.zone != Battle.Zone.PLAY_AREA || target.zone != Battle.Zone.PLAY_AREA || attacker.health <= 0 || target.health <= 0
                || !attacker.attackAllowed || combat.attack(attacker) <= 0) {
            finishAttack(attackerId, targetId, true); return;
        }
        Card equipped = attacker.type() == Type.HERO ? combat.weapon(attacker.owner) : null;
        List<Hit> hits = new ArrayList<>();
        hits.add(new Hit(target.id, combat.attack(attacker), attacker.id));
        if (combat.attackMode(attacker) == CardDefinition.AttackMode.MELEE
                && combat.attackMode(target) != CardDefinition.AttackMode.RANGED && combat.attack(target) > 0) {
            hits.add(new Hit(attacker.id, combat.attack(target), target.id));
        }
        schedule(execution -> execution.finishAttack(attackerId, targetId, false));
        applyDamage(hits, equipped);
        if (finished()) publicEvent("attack_finished", Map.of("attacker", Long.toString(attackerId), "target", Long.toString(targetId)));
    }
    private void finishAttack(long attackerId, long targetId, boolean skipped) {
        Card attacker = card(attackerId);
        publicEvent("attack_finished", Map.of("attacker", Long.toString(attackerId), "target", Long.toString(targetId)));
        publish(fact(BattleSignal.Kind.ATTACK_FINISHED.key(), attacker, null, null, "ATTACK", 0,
                Map.of("target", new ProgramData.Reference(id, ProgramData.Kind.CARD, Long.toString(targetId)), "skipped", skipped),
                state.players.keySet(), snapshots(attacker), attackerId, attacker.owner));
    }
    private void healthProvenance(Card card, long source, String cause) {
        healthProvenance(card, source, cause, 0);
    }
    private void healthProvenance(Card card, long source, String cause, long group) {
        card.healthSource = source; card.healthActor = actor(source); card.healthCause = cause; card.healthGroup = group;
    }
    private void recalculated(Card card, Map<String, Integer> before) {
        cardEvent(card, "card_recalculated", Map.of("card", Long.toString(card.id)));
        publish(fact(BattleSignal.Kind.PROPERTY_CHANGED.key(), card, null, null, "RECALCULATE", 0,
                Map.of("attack_before", before.get("attack"), "attack_after", card.attack,
                        "maximum_health_before", before.get("maximum_health"), "maximum_health_after", card.maximumHealth)));
        if (before.get("health") != card.health) {
            healthProvenance(card, source(), "PROPERTY");
            publish(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "PROPERTY", 0,
                    Map.of("before", before.get("health"), "after", card.health)));
        }
    }
    private Host host(BattlePrograms.Frame frame) {
        UUID actor = frame.actor(); long source = frame.source();
        return new Host() {
            @Override public Context readContext() { return context(frame); }
            @Override public Map<String, Object> readState() { return state.programs.instance(frame.program()).values(); }
            @Override public long stateRevision() { return state.programs.instance(frame.program()).revision(); }
            @Override public boolean writeState(long revision, Map<String, Object> patch, List<String> clear) {
                requireRunning();
                if (stateRevision() != revision) return false;
                state.programs.write(frame.program(), revision, patch, clear); return true;
            }
            @Override public int change(Resource resource, String token, Operation operation, int value) {
                requireRunning(); return changeResource(actor, resource, token, operation, value);
            }
            @Override public void draw(int count, java.util.function.Consumer<DrawResult> complete) { requireRunning(); drawCards(actor, count, complete); }
            @Override public long subscribe(Subscription subscription) {
                requireRunning(); runtime.validateSubscription(content.programs().get(frame.resource()), subscription, work);
                return triggers.register(source, frame.program(), frame.resource(), frame.id(), subscription);
            }
            @Override public boolean unsubscribe(long registration) { requireRunning(); return triggers.cancel(frame.program(), registration); }
            @Override public void endScope(String scope) { requireRunning(); triggers.endScope(frame.program(), scope); }
            @Override public void emitSignal(String name, Map<String, Object> data, boolean bothPlayers) {
                requireRunning(); CardDefinition.requireId(name);
                publish(fact(name, card(source), null, null, "CUSTOM", 0, data,
                        bothPlayers ? state.players.keySet() : Set.of(actor), snapshots(card(source))));
            }
            @Override public List<HealthResult> damage(List<Hit> targets) { requireRunning(); return applyDamage(targets, null); }
            @Override public HealthResult heal(long target, int amount) {
                requireRunning(); work.step(); nonnegative(amount);
                Card card = card(target); requireCharacter(card); int before = card.health;
                if (card.zone != Battle.Zone.PLAY_AREA || card.health <= 0) return new HealthResult(target, 0, before, before, Outcome.SKIPPED);
                card.health = (int) Math.min(card.maximumHealth, (long) before + amount);
                int after = card.health;
                publicEvent("health_restored", Map.of("card", Long.toString(target), "amount", Integer.toString(after - before)));
                if (after != before) {
                    healthProvenance(card, source, "HEAL");
                    publish(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "HEAL", 0, Map.of("before", before, "after", after)));
                }
                publish(fact(BattleSignal.Kind.HEALING_RESOLVED.key(), card, null, null, "HEAL", 0,
                        Map.of("amount", after - before, "requested", amount, "before", before, "after", after)));
                settle(); return new HealthResult(target, after - before, before, after);
            }
            @Override public boolean burn(long target) {
                requireRunning(); Card card = card(target);
                if (card.zone == Battle.Zone.ASH || card.zone == Battle.Zone.VOID) return false;
                BattleExecution.this.burn(target, "EFFECT"); return true;
            }
            @Override public boolean changeCard(long target, Property property, Operation operation, int value) {
                requireRunning(); Card card = card(target);
                if (card.zone == Battle.Zone.ASH || card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.DISCARD) return false;
                BattleExecution.this.changeCard(source, target, property, operation, value); return true;
            }
            @Override public boolean modifyCard(long target, Property property, Operation operation, int value, Duration duration) {
                requireRunning();
                if (card(target).zone != Battle.Zone.PLAY_AREA) return false;
                modifiers.add(source, target, property, operation, value, duration); settle(); return true;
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
        if (next != before) {
            privateEvent(actor, "resource_changed", Map.of("participant", actor.toString(), "resource", resource.name(),
                    "token", token == null ? "" : token, "before", Integer.toString(before), "after", Integer.toString(next)));
            publish(fact(BattleSignal.Kind.RESOURCE_CHANGED.key(), null, null, null, "RESOURCE", 0,
                    Map.of("participant", actor.toString(), "resource", resource.name().toLowerCase(java.util.Locale.ROOT),
                            "token", token == null ? "" : token, "before", before, "after", next), Set.of(actor), Map.of()));
        }
        if (resource == Resource.HAND_LIMIT) {
            List<Card> hand = zone(actor, Battle.Zone.HAND);
            for (int index = next; index < hand.size(); index++) { work.step(); depart(hand.get(index), Battle.Zone.VOID, "HAND_LIMIT"); }
        }
        settle(); return next;
    }
    void drawCards(UUID actor, int count, java.util.function.Consumer<DrawResult> complete) {
        nonnegative(count);
        drawNext(actor, count, List.of(), List.of(), complete);
    }
    private void drawNext(UUID actor, int count, List<Long> received, List<Long> overflow,
                          java.util.function.Consumer<DrawResult> complete) {
        if (count == 0) { complete.accept(new DrawResult(received, overflow)); return; }
        schedule(execution -> execution.drawAttempt(actor, count, received, overflow, complete));
    }
    private void drawAttempt(UUID actor, int count, List<Long> received, List<Long> overflow,
                             java.util.function.Consumer<DrawResult> complete) {
        work.step(); Player player = state.players.get(actor);
        List<Card> pile = zone(actor, Battle.Zone.DRAW);
        List<Long> nextReceived = new ArrayList<>(received), nextOverflow = new ArrayList<>(overflow);
        var attempted = fact(BattleSignal.Kind.DRAW_ATTEMPTED.key(), null, null, null, "DRAW", 0,
                Map.of("participant", actor.toString(), "empty", pile.isEmpty()));
        if (pile.isEmpty()) {
            schedule(execution -> execution.drawNext(actor, count - 1, received, overflow, complete));
            int fatigue = player.fatigue; player.fatigue = Math.addExact(fatigue, 1);
            publicEvent("fatigue", Map.of("participant", actor.toString(), "amount", Integer.toString(fatigue)));
            publish(attempted);
            applyDamage(List.of(new Hit(player.hero, fatigue)), null);
        } else {
            Card card = pile.getFirst();
            boolean full = zone(actor, Battle.Zone.HAND).size() >= player.handLimit;
            if (full) nextOverflow.add(card.id); else nextReceived.add(card.id);
            var resultReceived = List.copyOf(nextReceived); var resultOverflow = List.copyOf(nextOverflow);
            schedule(execution -> execution.drawNext(actor, count - 1, resultReceived, resultOverflow, complete));
            Battle.Zone destination = full ? Battle.Zone.VOID : Battle.Zone.HAND;
            var moved = full ? move(card, destination, "HAND_OVERFLOW", BattleSignal.Kind.CARD_DESTROYED.key()) : move(card, destination, "DRAW");
            publicEvent("card_drawn", Map.of("participant", actor.toString(), "card", Long.toString(card.id)));
            if (!full) cardEvent(card, "card_view_changed", Map.of("card", Long.toString(card.id)));
            List<BattleTriggers.Delivery> facts = new ArrayList<>(); facts.add(attempted);
            facts.add(moved.getFirst());
            facts.add(fact(BattleSignal.Kind.CARD_DRAWN.key(), card, Battle.Zone.DRAW, destination, full ? "HAND_OVERFLOW" : "DRAW", 0, Map.of()));
            if (full) {
                publicEvent("card_departed", Map.of("card", Long.toString(card.id), "from", "DRAW", "to", "VOID", "cause", "HAND_OVERFLOW"));
                facts.addAll(moved.subList(1, moved.size()));
            }
            publish(facts.toArray(BattleTriggers.Delivery[]::new)); settle();
        }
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
            int before = card.health; card.health = 0; healthProvenance(card, source(), "BURN");
            publish(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "BURN", 0, Map.of("before", before, "after", 0)));
            settle(card, cause);
        } else { moveBurned(card, cause); settle(); }
    }
    private void moveBurned(Card card, String cause) {
        Battle.Zone from = card.zone;
        if (card.holder != null) release(card, "CARD_LEFT_BOARD");
        var moved = move(card, Battle.Zone.ASH, cause, BattleSignal.Kind.CARD_BURNED.key());
        cardEvent(card, "card_burned", Map.of("card", Long.toString(card.id), "from", from.name(), "to", "ASH", "cause", cause));
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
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
        int after = property == Property.HEALTH ? card.health : next;
        cardEvent(card, "card_changed", Map.of("card", Long.toString(target), "property", property.name(),
                "before", Integer.toString(before), "after", Integer.toString(after)));
        publish(fact(BattleSignal.Kind.PROPERTY_CHANGED.key(), card, null, null, "CHANGE", 0,
                Map.of("property", property.name().toLowerCase(java.util.Locale.ROOT), "before", before, "after", after)));
        if (property == Property.HEALTH && after != before) {
            healthProvenance(card, source, "DIRECT");
            publish(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "DIRECT", 0, Map.of("before", before, "after", after)));
        }
        settle();
    }
    private List<HealthResult> applyDamage(List<Hit> hits, Card weaponWear) {
        work.step(); Set<Long> unique = new HashSet<>(); List<HealthResult> result = new ArrayList<>();
        // Validate the entire group and compute every bounded result before writing any health.
        for (Hit hit : hits) {
            work.step(); nonnegative(hit.amount());
            if (!unique.add(hit.target())) throw new IllegalArgumentException("Duplicate damage target");
            Card card = card(hit.target()); requireCharacter(card);
            boolean available = card.zone == Battle.Zone.PLAY_AREA && card.health > 0;
            result.add(available ? new HealthResult(card.id, hit.amount(), card.health, Math.subtractExact(card.health, hit.amount()))
                    : new HealthResult(card.id, 0, card.health, card.health, Outcome.SKIPPED));
        }
        long damageGroup = result.isEmpty() ? 0 : ++state.effectGroup;
        String group = Long.toString(damageGroup);
        // Every member is written before snapshots or rule handlers can observe this group.
        for (int index = 0; index < result.size(); index++) {
            HealthResult hit = result.get(index); if (hit.outcome() == Outcome.SKIPPED) continue;
            Card victim = card(hit.target()); victim.health = hit.after();
            long hitSource = hits.get(index).source() == 0 ? source() : hits.get(index).source();
            if (hit.before() != hit.after()) healthProvenance(victim, hitSource, "DAMAGE", damageGroup);
            publicEvent("damage_applied", Map.of("card", Long.toString(hit.target()), "amount", Integer.toString(hit.amount()),
                    "before", Integer.toString(hit.before()), "after", Integer.toString(hit.after()), "group", group));
        }
        if (weaponWear != null) {
            int before = weaponWear.durability; weaponWear.durability--;
            publicEvent("weapon_worn", Map.of("card", Long.toString(weaponWear.id), "durability", Integer.toString(weaponWear.durability)));
            publish(fact(BattleSignal.Kind.PROPERTY_CHANGED.key(), weaponWear, null, null, "ATTACK_COST", damageGroup,
                    Map.of("property", "durability", "before", before, "after", weaponWear.durability)));
        }
        List<BattleTriggers.Delivery> facts = new ArrayList<>();
        for (int index = 0; index < result.size(); index++) {
            HealthResult hit = result.get(index); if (hit.outcome() == Outcome.SKIPPED) continue;
            Card victim = card(hit.target()); long hitSource = hits.get(index).source() == 0 ? source() : hits.get(index).source();
            if (hit.before() != hit.after()) facts.add(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), victim, null, null, "DAMAGE", damageGroup,
                    Map.of("before", hit.before(), "after", hit.after()), state.players.keySet(), snapshots(victim), hitSource, actor(hitSource)));
            facts.add(fact(BattleSignal.Kind.DAMAGE_RESOLVED.key(), victim, null, null, "DAMAGE", damageGroup,
                    Map.of("amount", hit.amount(), "before", hit.before(), "after", hit.after()), state.players.keySet(), snapshots(victim), hitSource, actor(hitSource)));
        }
        publish(facts.toArray(BattleTriggers.Delivery[]::new));
        settle(); return List.copyOf(result);
    }
    void depart(Card card, Battle.Zone destination, String cause) {
        if (card.holder != null) release(card, "CARD_LEFT_BOARD");
        Battle.Zone from = card.zone;
        List<String> extra = new ArrayList<>();
        if (destination == Battle.Zone.ASH) extra.add(BattleSignal.Kind.CARD_BURNED.key());
        if (destination == Battle.Zone.VOID && (cause.equals("HAND_LIMIT") || cause.equals("HAND_OVERFLOW")
                || cause.equals("DESTROY") || card.definition.departure() == CardDefinition.Departure.VOID)) extra.add(BattleSignal.Kind.CARD_DESTROYED.key());
        var moved = move(card, destination, cause, extra.toArray(String[]::new));
        publicEvent("card_departed", Map.of("card", Long.toString(card.id), "from", from.name(), "to", destination.name(), "cause", cause));
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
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
        settleBatch(burned, burnCause);
    }
    private void settleBatch(Card burned, String burnCause) {
        modifiers.refresh();
        List<Card> deaths = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && card.type() == Type.CREATURE && card.health <= 0).sorted(sourceOrder(true)).toList();
        List<BattleTriggers.Delivery> signals = new ArrayList<>();
        long deathGroup = deaths.isEmpty() ? 0 : ++state.effectGroup;
        // Capture the entire group before the first departure, including listeners dying in this group.
        for (Card card : deaths) {
            boolean burning = card == burned;
            signals.add(fact(BattleSignal.Kind.CREATURE_DIED.key(), card, Battle.Zone.PLAY_AREA,
                    burning ? Battle.Zone.ASH : card.departure(), burning ? "BURN" : card.healthCause, deathGroup,
                    Map.of("cause_group", Long.toString(card.healthGroup)), state.players.keySet(), snapshots(card),
                    card.healthSource, card.healthActor == null ? state.active : card.healthActor));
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
        // Own final hooks finish before the observers captured for this group.
        if (!signals.isEmpty()) schedule(execution -> execution.publish(signals.toArray(BattleTriggers.Delivery[]::new)));
        schedule(java.util.stream.IntStream.range(0, deaths.size()).mapToObj(index -> {
            long deadId = deaths.get(index).id; BattleSignal event = signals.get(index).event();
            return (BattlePrograms.Task) execution -> {
                Card dead = execution.card(deadId); String program = dead.definition.programs().get(Hook.DEATH);
                if (program != null) execution.invoke(dead, program, Hook.DEATH.name(), null, null, event, event.card(dead.owner));
            };
        }).toArray(BattlePrograms.Task[]::new));
    }
    void finish(UUID winner, boolean draw, String reason) {
        if (finished()) return;
        state.winner = winner;
        state.draw = draw;
        state.stage = Battle.Stage.FINISHED;
        fact(BattleSignal.Kind.BATTLE_FINISHED.key(), null, null, null, reason, 0,
                Map.of("draw", draw, "winner", winner == null ? "" : winner.toString()));
        state.triggers.clear();
        state.programs.clear();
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
    private static void requireCharacter(Card card) {
        if (card.type() != Type.HERO && card.type() != Type.CREATURE) throw new IllegalArgumentException("Expected character");
    }
    private static void nonnegative(int value) { if (value < 0) throw new IllegalArgumentException("Expected nonnegative value"); }
}
