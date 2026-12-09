package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.BattleState.Player;
import com.ktkps.tobattle.core.CardDefinition.Hook;
import com.ktkps.tobattle.core.CardDefinition.Type;
import com.ktkps.tobattle.core.EffectRuntime.*;
import static com.ktkps.tobattle.core.BattleChange.Kind.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Owns mutation, effect boundaries and immediate lifecycle consequences within one root command. */
final class BattleExecution {
    final BattleState state;
    final Work work;
    final BattleCombat combat;
    final BattleCards cards;
    final BattleSleep sleep;
    final BattleBuildings buildings;
    final BattleRandom random;
    final BattleActions actions;
    final UUID id;
    final BattleContent content;
    final EffectRuntime runtime;
    private final List<Battle.Event> events;
    final BattleTriggers triggers;
    final BattleModifiers modifiers;
    final BattleResourceModifiers resourceModifiers;
    private long currentExecution;

    BattleExecution(UUID id, BattleContent content, EffectRuntime runtime, BattleState state,
                    List<Battle.Event> events, Work work) {
        this.id = id; this.content = content; this.runtime = runtime; this.state = state;
        this.events = events; this.work = work; this.combat = new BattleCombat(state);
        this.triggers = new BattleTriggers(state, work); this.cards = new BattleCards(this); this.random = new BattleRandom(state, work); this.actions = new BattleActions(this);
        this.modifiers = new BattleModifiers(id, state, content, runtime, work,
                this::recalculated);
        this.sleep=new BattleSleep(this);
        this.buildings=new BattleBuildings(this);
        this.resourceModifiers=new BattleResourceModifiers(this);
    }
    boolean finished() { return state.stage == Battle.Stage.FINISHED || state.stage == Battle.Stage.FAULTED; }
    void failure(String reason) { events.add(new Battle.Event(++state.sequence, EXECUTION_FAILED, Map.of(), reason)); }
    void change(BattleChange.Kind kind, long card, String cause) { change(kind, card, source(), 0, null, cause); }
    void change(BattleChange.Kind kind, long card, long origin, long group, BattleChange.Health health, String cause) {
        var subject = state.cards.get(card);
        Set<UUID> audience = switch (kind) {
            case DAMAGE_APPLIED, HEALTH_RESTORED, CARD_CHANGED, CARD_RECALCULATED, CARD_UPDATED -> subject == null ? Set.of() : state.players.keySet().stream().filter(subject::faceVisibleTo).collect(Collectors.toSet());
            default -> state.players.keySet();
        };
        emit(kind, card, origin, group, health, null, null, null, cause, audience);
        if(subject!=null&&subject.type()==Type.ITEM&&health==null&&kind!=WEAPON_WORN)BattleEquipment.projectHero(this);
    }
    private void emit(BattleChange.Kind kind, long card, long origin, long group, BattleChange.Health health,
                      BattleChange.ResourceDelta resource, BattleChange.Turn turn, BattleChange.Outcome outcome,
                      String cause, Set<UUID> audience) {
        if (origin == 0 && state.programs.trace != null) origin = state.programs.trace.source();
        if ((kind == ACTION_STARTED || kind == ACTION_FINISHED) && state.programs.trace != null
                && state.programs.trace.kind() == BattleChange.ActionKind.EFFECT) {
            var originCard = state.cards.get(origin);
            audience = originCard == null ? Set.of() : state.players.keySet().stream().filter(originCard::faceVisibleTo).collect(Collectors.toSet());
        }
        events.add(state.journal.emit(state, content, kind, card, origin, group, health, resource, turn, outcome, cause, audience));
    }
    void inAction(BattleChange.ActionKind kind,long source,long target,Runnable body){inAction(kind,source,target,null,null,body);}
    void inAction(BattleChange.ActionKind kind, long source, long target, CardSide side,CardSide incoming,Runnable body) {
        var previous = state.programs.trace;
        state.programs.trace = state.journal.trace(state, kind, card(source).controller, source, target, 0);
        var trace=state.programs.trace;
        state.programs.trace=new BattleChange.Trace(trace.id(),trace.parent(),trace.root(),trace.kind(),trace.actor(),trace.source(),trace.target(),trace.execution(),side,incoming);
        try { change(ACTION_STARTED, 0, source, 0, null, ""); body.run(); }
        finally { state.programs.trace = previous; }
    }
    void actionFinished(String status) { change(ACTION_FINISHED, 0, state.programs.trace.source(), 0, null, status); }
    void projectCard(Card card, String cause) { change(CARD_MOVED, card.id, cause); }
    void stage(Battle.Stage stage) {
        if (!finished()) {
            Battle.Stage previous = state.stage; state.stage = stage;
            emit(STAGE_CHANGED, 0, 0, 0, null, null, new BattleChange.Turn(previous, stage, state.turn, state.active), null, "", state.players.keySet());
            if (stage == Battle.Stage.WAITING) change(CHOICE_OPENED, 0, "");
            else if (previous == Battle.Stage.WAITING) change(CHOICE_CLOSED, 0, "");
            if (previous != stage && previous != Battle.Stage.WAITING && stage != Battle.Stage.WAITING) {
                settle();
                if (!finished()) publish(fact(BattleSignal.Kind.STAGE_CHANGED.key(), null, null, null, "STAGE", 0,
                        Map.of("before", previous.name().toLowerCase(java.util.Locale.ROOT), "after", stage.name().toLowerCase(java.util.Locale.ROOT), "turn", Long.toString(state.turn))));
            }
        }
    }
    void turnFact(boolean start) {
        publish(fact((start ? BattleSignal.Kind.TURN_STARTED : BattleSignal.Kind.TURN_FINISHED).key(), null, null, null,
                "TURN", 0, Map.of("participant", state.active.toString(), "turn", Long.toString(state.turn))));
    }
    BoardGeometry.Pose placement(UUID owner) {
        Card hero = state.cards.get(state.players.get(owner).hero);
        // Provisional placement can overlap; increasing the creature limit must not exceed coordinate bounds.
        int slot = (int) (Battle.creatureCount(state, owner) % 4);
        return new BoardGeometry.Pose(-45 + 30 * slot, hero.pose.y() > 0 ? 20 : -20, hero.pose.angle());
    }
    void hook(Card source, Hook hook, Long sacrificed) {
        hook(source, hook, sacrificed, null);
    }
    private void hook(Card source, Hook hook, Long sacrificed, Long target) {
        if (finished() || !source.effectsEnabled) return;
        String program = source.definition.programs().get(hook);
        if (program == null) return;
        invoke(source, program, hook.name(), sacrificed, target, null, null);
    }
    void schedule(BattlePrograms.Task... tasks) { state.programs.schedule(currentExecution, tasks); }
    void drain() {
        while (!finished() && state.programs.waiting == null && !state.programs.tasks.isEmpty()) {
            work.step(); var next = state.programs.tasks.removeFirst(); state.programs.boundary++; state.programs.action++;
            long parent = currentExecution; currentExecution = next.parent();
            var previousTrace = state.programs.trace; state.programs.trace = next.trace();
            try { next.task().run(this); }
            catch (RuntimeException failure) {
                var frame = state.programs.frames.get(currentExecution);
                String context = "root=" + state.programs.root + " action=" + state.programs.action
                        + " boundary=" + state.programs.boundary + " execution=" + currentExecution;
                if (frame != null) context += " program=" + frame.resource() + " source=" + frame.source()
                        + " handler=" + frame.handler() + " registration=" + frame.registration();
                throw new IllegalStateException(context + ": " + failure.getMessage(), failure);
            } finally { currentExecution = parent; state.programs.trace = previousTrace; }
        }
    }
    Context context(BattlePrograms.Frame frame) {
        Player player = state.players.get(frame.actor());
        var instance = state.programs.instance(frame.program());
        return new Context(id, frame.actor(), state.active, player.hero, frame.source(), frame.sacrificed(), frame.target(),
                frame.trigger(), player.resources(), Battle.visibleCards(state, frame.actor()), frame.event(), frame.lastKnown(),
                new Invocation(state.programs.root, state.programs.action, frame.id(), frame.parent(), instance.id(), instance.revision(), instance.values(), frame.handler(), frame.registration(), frame.targets()),
                frame.parameters(), state.turn, state.rulesStage(), opponent(frame.actor()), Battle.attributes(state, frame.actor(), Access.VISIBLE), instance.values(),player.attributes);
    }
    long currentExecution() { return currentExecution; }
    void completeChoice(BattlePrograms.Waiting waiting, List<ProgramData.Reference> selected, String status) {
        long previous = currentExecution; currentExecution = waiting.execution();
        try { waiting.choice().completion().complete(this, selected, status); }
        finally { currentExecution = previous; }
    }
    Context transformContext(BattleTriggers.Registration reg, BattleTriggers.Candidate candidate, Map<String, Object> reserved, long changes) {
        UUID actor = reg.spec().cardBound() ? card(reg.source()).controller : reg.actor();
        var instance = state.programs.instance(reg.program());
        return new Context(id, actor, state.active, state.players.get(actor).hero, reg.source(), null, null, reg.spec().event(),
                state.players.get(actor).resources(), Battle.visibleCards(state, actor), null, candidate.source(),
                new Invocation(state.programs.root, state.programs.action, 0, currentExecution, reg.program(), Math.addExact(instance.revision(), changes), reserved, reg.spec().handler(), reg.id()),
                reg.parameters(), state.turn, state.rulesStage(), opponent(actor), Battle.attributes(state, actor, Access.VISIBLE), reserved,state.players.get(actor).attributes);
    }
    private boolean stopExecution(long id) {
        if (!state.programs.frames.containsKey(id)) return false;
        Set<Long> stopped = new HashSet<>(); stopped.add(id);
        for (boolean changed = true; changed;) {
            changed = false;
            for (var frame : state.programs.frames.values()) { work.step(); if (stopped.contains(frame.parent()) && stopped.add(frame.id())) changed = true; }
        }
        var waiting = state.programs.waiting;
        for (long execution : stopped) {
            state.programs.cancelled.add(execution);
            if (state.programs.cancelled.size() > 4096) state.programs.cancelled.remove(state.programs.cancelled.iterator().next());
            var frame = state.programs.frames.remove(execution);
            if (frame != null) {
                frame.fiber().close();
                if (frame.completion() != null && !stopped.contains(frame.parent())) state.programs.schedule(frame.parent(), e -> frame.completion().complete(e, Outcome.STOPPED, Map.of()));
            }
            triggers.endExecution(execution);
        }
        state.programs.tasks.removeIf(task -> stopped.contains(task.parent()));
        for (var pending : List.copyOf(state.actions.pending.values())) if (stopped.contains(pending.intent().execution())) {
            var intent = pending.intent(); actions.stop(intent.id());
            publish(actionFact(actions.play(intent.id()), 0), fact(BattleSignal.Kind.PLAY_FINISHED.key(), card(intent.source()), null, null, "PLAY", 0,
                    Map.of("intent", new ProgramData.Reference(this.id, ProgramData.Kind.INTENT, Long.toString(intent.id())), "status", "stopped",
                            "targets", intent.data().getOrDefault("targets", List.of())), state.players.keySet(), snapshots(card(intent.source())), intent.source(), intent.actor()));
        }
        if (waiting != null && stopped.contains(waiting.execution())) { state.programs.waiting = null; stage(waiting.previousStage()); }
        return true;
    }
    private void invoke(Card source, String program, String trigger, Long sacrificed, Long target,
                        BattleSignal event, Battle.CardView sourceAtTrigger) {
        invoke(source,program,trigger,sacrificed,target,event,sourceAtTrigger,null);
    }
    private void invoke(Card source, String program, String trigger, Long sacrificed, Long target,
                        BattleSignal event, Battle.CardView sourceAtTrigger, BattlePrograms.Completion completion) {
        long sourceId = source.id, parent = currentExecution, form = source.form;
        var instance = state.programs.instance(sourceId, form, content.programs().get(program), runtime, work);
        UUID actor = source.controller; var parameters = source.definition.data();
        schedule(execution -> {
            // Own hooks are checked at dispatch, including any intervening reactions.
            // The interpreter itself also runs detached actions and must not gate on source policy.
            if (!execution.card(sourceId).effectsEnabled) {
                if (completion != null) completion.complete(execution,Outcome.SKIPPED,Map.of());
                return;
            }
            execution.startProgram(sourceId, program, trigger, sacrificed, target, event, sourceAtTrigger, parent, "run", 0, instance.id(), form, actor, parameters, target == null ? List.of() : List.of(target), completion);
        });
    }
    private long startProgram(long sourceId, String program, String trigger, Long sacrificed, Long target,
                              BattleSignal event, Battle.CardView lastKnown, long parent, String handler, long registration,
                              long programInstance, long form, UUID actor, Map<String, Object> parameters) {
        return startProgram(sourceId, program, trigger, sacrificed, target, event, lastKnown, parent, handler, registration, programInstance, form, actor, parameters, target == null ? List.of() : List.of(target));
    }
    private long startProgram(long sourceId, String program, String trigger, Long sacrificed, Long target,
                              BattleSignal event, Battle.CardView lastKnown, long parent, String handler, long registration,
                              long programInstance, long form, UUID actor, Map<String, Object> parameters, List<Long> targets) {
        return startProgram(sourceId, program, trigger, sacrificed, target, event, lastKnown, parent, handler, registration, programInstance, form, actor, parameters, targets, null);
    }
    private long startProgram(long sourceId, String program, String trigger, Long sacrificed, Long target,
                              BattleSignal event, Battle.CardView lastKnown, long parent, String handler, long registration,
                              long programInstance, long form, UUID actor, Map<String, Object> parameters, List<Long> targets, BattlePrograms.Completion completion) {
        if (finished()) return 0;
        if (state.programs.frames.size() >= 32) throw new IllegalStateException("Live continuation limit exceeded");
        var resource = content.programs().get(program); long executionId = ++state.programs.nextExecution;
        var previousTrace = state.programs.trace;
        boolean ownTrace = registration != 0 || previousTrace == null || previousTrace.source() != sourceId;
        if (ownTrace) {
            state.programs.trace = state.journal.trace(state, BattleChange.ActionKind.EFFECT, actor, sourceId, target == null ? 0 : target, executionId);
            change(ACTION_STARTED, 0, sourceId, 0, null, "");
        }
        try {
            var metadata = new BattlePrograms.Frame(executionId, parent, programInstance, sourceId, actor,
                    program, trigger, sacrificed, target, event, lastKnown, handler, registration, form, parameters, null, targets, completion);
            Fiber fiber = runtime.start(resource, context(metadata), work);
            state.programs.frames.put(executionId, new BattlePrograms.Frame(executionId, parent, programInstance, sourceId,
                    actor, program, trigger, sacrificed, target, event, lastKnown, handler, registration, form, parameters, fiber, targets, completion));
            schedule(execution -> execution.advanceProgram(executionId));
            return executionId;
        } finally { state.programs.trace = previousTrace; }
    }
    void runProgram(long source, long form, String resource, String handler, UUID actor, Map<String, Object> parameters,
                    List<Long> targets, Long sacrificed, String trigger, BattlePrograms.Completion complete) {
        CardDefinition.requireId(resource);
        var program = content.programs().get(resource);
        if (program == null) throw new IllegalArgumentException("Unknown program: " + resource);
        parameters.keySet().forEach(CardDefinition::requireId);
        targets.forEach(this::card);
        if (targets.size() > 256) throw new IllegalArgumentException("Too many program targets");
        var instance = state.programs.instance(source, form, program, runtime, work);
        startProgram(source, resource, trigger, sacrificed, targets.isEmpty() ? null : targets.getFirst(), null, null,
                currentExecution, handler, 0, instance.id(), form, actor, ProgramData.record(parameters), List.copyOf(targets), complete);
    }
    private static Map<String, Object> programReceipt(Outcome outcome, Map<String, Object> result) {
        return Map.of("status", outcome.name().toLowerCase(java.util.Locale.ROOT), "result", result);
    }
    void invokeSacrifice(UUID participant, Long sacrificed, java.util.function.Consumer<Map<String, Object>> complete) {
        var player = state.players.get(participant);
        if (player == null) throw new IllegalArgumentException("Unknown sacrifice participant");
        var hero = card(player.hero); String resource = hero.definition.programs().get(Hook.SACRIFICE);
        if (hero.zone != Battle.Zone.PLAY_AREA || hero.health <= 0) { complete.accept(Map.of("status", "skipped")); return; }
        long heroId = hero.id;
        // Enter the effect after its before-reactions; the selected hero program is pinned for this invocation.
        long form = hero.form; var parameters = hero.definition.data();
        BattlePrograms.Completion completed = (done,outcome,result) -> {
            done.schedule(after -> complete.accept(programReceipt(outcome,result)));
            done.publish(done.fact(BattleSignal.Kind.SACRIFICE_EFFECT_FINISHED.key(),done.card(heroId),null,null,"SACRIFICE_EFFECT",0,
                    Map.of("physical",sacrificed != null,"status",outcome.name().toLowerCase(java.util.Locale.ROOT))));
        };
        schedule(next -> {
            // Rule reward and authored resource changes share the same transformation path.
            var reward=next.changeResourceAction(participant,0,"SACRIFICE",Resource.MAXIMUM_ENERGY,null,Operation.ADD,1,Map.of("origin","sacrifice"));
            next.schedule(after -> {
                if(resource==null || !after.card(heroId).effectsEnabled) completed.complete(after,Outcome.APPLIED,Map.of("reward",reward.outcome().name().toLowerCase(java.util.Locale.ROOT)));
                else after.runProgram(heroId,form,resource,"run",participant,parameters,List.of(),sacrificed,"SACRIFICE",completed);
            });
        });
        publish(fact(BattleSignal.Kind.SACRIFICE_EFFECT_STARTED.key(), hero, null, null, "SACRIFICE_EFFECT", 0, Map.of("physical", sacrificed != null)));
    }
    void turnStep(String step, boolean before) {
        publish(fact(BattleSignal.Kind.TURN_STEP.key(), null, null, null, "TURN", 0,
                Map.of("participant", state.active.toString(), "step", step, "edge", before ? "before" : "after")));
    }
    UUID opponent(UUID actor) { return state.players.keySet().stream().filter(player -> !player.equals(actor)).findFirst().orElseThrow(); }
    private void advanceProgram(long executionId) {
        var frame = state.programs.frames.get(executionId);
        if (frame == null || finished()) return;
        // Children scheduled by an operation run before its Lua continuation.
        schedule(execution -> execution.advanceProgram(executionId));
        currentExecution = executionId;
        try {
            Step step = frame.fiber().advance(host(frame));
            if (step instanceof Done done) {
                frame.fiber().close(); state.programs.frames.remove(executionId); triggers.endExecution(executionId);
                if (state.programs.trace != null && state.programs.trace.execution() == executionId) actionFinished("applied");
                if (frame.completion() != null) state.programs.schedule(frame.parent(), e -> frame.completion().complete(e, Outcome.APPLIED, done.result()));
            }
            else if (step instanceof Await wait) {
                if (wait.choice() != null) {
                    BattleChoices.open(this, executionId,frame.source(), wait.choice(), (e, selected, status) ->
                            e.state.programs.frames.get(executionId).fiber().resume(Map.of("selected", selected, "status", status)));
                    return;
                }
                var token = UUID.randomUUID();
                state.programs.waiting = new BattlePrograms.Waiting(token, executionId, frame.actor(), wait.reason(), state.stage);
                stage(Battle.Stage.WAITING);
            }
        } finally { currentExecution = 0; }
    }
    Map<UUID, Battle.CardView> snapshots(Card card) {
        Map<UUID, Battle.CardView> views = new java.util.LinkedHashMap<>();
        if (card != null) for (UUID viewer : state.players.keySet()) views.put(viewer, Battle.cardView(state, card, viewer));
        return Map.copyOf(views);
    }
    BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
                                        long group, Map<String, Object> values) {
        return fact(kind, card, from, to, cause, group, values, state.players.keySet(), snapshots(card));
    }
    long source() {
        var frame = state.programs.frames.get(currentExecution); return frame == null ? 0 : frame.source();
    }
    UUID actor(long source) {
        var frame = state.programs.frames.get(currentExecution);
        return frame != null && frame.source() == source ? frame.actor() : source == 0 ? state.active : card(source).controller;
    }
    BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
                                        long group, Map<String, Object> values, Set<UUID> audience, Map<UUID, Battle.CardView> views) {
        return fact(kind, card, from, to, cause, group, values, audience, views, source(), actor(source()));
    }
    BattleTriggers.Delivery fact(String kind, Card card, Battle.Zone from, Battle.Zone to, String cause,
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
    void publish(BattleTriggers.Delivery... deliveries) {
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
        UUID actor = reg.spec().cardBound() ? card.controller : reg.actor();
        var metadata = new BattlePrograms.Frame(0, currentExecution, reg.program(), card.id, actor,
                reg.resource(), event.kind(), null, null, event, candidate.source(), reg.spec().handler(), reg.id(), reg.form(), reg.parameters(), null);
        Context context = context(metadata); var resource = content.programs().get(reg.resource());
        if (!runtime.condition(resource, reg.spec().active(), context, work)
                || !runtime.condition(resource, reg.spec().condition(), context, work)) return;
        triggers.consume(reg);
        startProgram(card.id, reg.resource(), event.kind(), null, null, event, candidate.source(), currentExecution,
                reg.spec().handler(), reg.id(), reg.program(), reg.form(), actor, reg.parameters());
    }
    List<BattleTriggers.Delivery> move(Card card, Battle.Zone destination, String cause, String... extraKinds) {
        return move(card,destination,cause,null,extraKinds);
    }
    List<BattleTriggers.Delivery> move(Card card, Battle.Zone destination, String cause, Runnable onPlaced, String... extraKinds) {
        Battle.Zone from = card.zone; var beforeViews = snapshots(card);
        Battle.Zone admitted = cards.zones.admit(card.controller, destination, card.id);
        List<String> kinds = new ArrayList<>(); kinds.add(BattleSignal.Kind.ZONE_CHANGED.key()); kinds.addAll(List.of(extraKinds));
        if (admitted != destination) { destination = admitted; cause = "HAND_OVERFLOW"; if (!kinds.contains(BattleSignal.Kind.CARD_DESTROYED.key())) kinds.add(BattleSignal.Kind.CARD_DESTROYED.key()); }
        Map<String, List<BattleTriggers.Candidate>> before = new java.util.LinkedHashMap<>();
        for (String kind : kinds) before.put(kind, triggers.capture(kind, state.players.keySet()));
        if(destination!=Battle.Zone.PLAY_AREA)card.playedDisplayCost=null;
        cards.zones.place(card, destination);
        if (from != destination) modifiers.resetSource(card.id, false);
        if(onPlaced!=null){
            placing.put(card.id,null);
            try{onPlaced.run();}catch(RuntimeException failure){placing.remove(card.id);throw failure;}
        }
        projectCard(card, cause);
        var recalculatedBefore=placing.remove(card.id);
        if(recalculatedBefore!=null)recalculated(card,recalculatedBefore);
        triggers.leftZone(card.id, destination);
        var views = destination == Battle.Zone.VOID ? beforeViews : snapshots(card);
        List<BattleTriggers.Delivery> facts = new ArrayList<>();
        for (String kind : kinds) {
            var after = fact(kind, card, from, destination, cause, 0, Map.of(), state.players.keySet(), views);
            facts.add(new BattleTriggers.Delivery(after.event(), triggers.combine(kind, before.get(kind), after.candidates())));
        }
        return List.copyOf(facts);
    }
    void sacrifice(Card card) { inAction(BattleChange.ActionKind.SACRIFICE, card.id, 0, () -> sacrificeBody(card)); }
    private void sacrificeBody(Card card) {
        var candidates = triggers.capture(BattleSignal.Kind.CARD_SACRIFICED.key(), state.players.keySet());
        UUID participant = card.controller; long sacrificedId = card.id;
        // Acceptance and burning are atomic; the sacrifice-area gesture has no intermediate effect window.
        burn(card.id, "SACRIFICE");
        var occurred = fact(BattleSignal.Kind.CARD_SACRIFICED.key(), card, Battle.Zone.HAND, Battle.Zone.ASH, "SACRIFICE", 0, Map.of());
        var signal = new BattleTriggers.Delivery(occurred.event(), candidates);
        state.programs.afterReactions(currentExecution, execution -> execution.invokeSacrifice(participant, sacrificedId, ignored -> {}),
                execution -> execution.actionFinished("applied"),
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
                if (current.zone == Battle.Zone.PLAY_AREA) {
                    int count=current.type()==Type.STRUCTURE?current.buildingLevel:1;
                    execution.schedule(java.util.stream.IntStream.range(0,count).mapToObj(layer ->
                        (BattlePrograms.Task) next -> {var live=next.card(sourceId);if(live.zone==Battle.Zone.PLAY_AREA)next.hook(live,hook,null);}
                    ).toArray(BattlePrograms.Task[]::new));
                }
            };
        }).toArray(BattlePrograms.Task[]::new));
    }
    Comparator<Card> sourceOrder(boolean death) {
        Comparator<Card> geometry = Comparator.comparingDouble((Card card) -> card.pose.x());
        geometry = geometry.thenComparingDouble(card -> death ? -card.pose.y() : card.pose.y());
        return Comparator.comparingInt((Card card) -> card.controller.equals(state.active) ? 0 : 1)
                .thenComparing(geometry).thenComparingLong(card -> card.id);
    }
    static String playError(BattleState state, UUID actor, long id, Set<Battle.Zone> from, boolean free) {
        var card = state.cards.get(id);
        if (card == null || !card.controller.equals(actor) || !from.contains(card.zone)
                || card.zone == Battle.Zone.PLAY_AREA || card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.SACRIFICE_AREA) return "card_not_in_permitted_zone";
        if (!free && state.players.get(actor).energy < card.cost) return "insufficient_energy";
        if (card.type() == Type.CREATURE && Battle.creatureCount(state, actor) >= state.players.get(actor).creatureLimit) return "creature_limit";
        if(card.type()==Type.ITEM){var error=BattleEquipment.admission(state,actor,card.id);if(error!=null)return error;}
        return BattleBuildings.error(state,actor,card.definition,card.id,true,card.buildingLevel);
    }
    void requestPlay(UUID actor, long id, Set<Battle.Zone> from, boolean free, BoardGeometry.Pose pose, java.util.function.Consumer<CardResult> complete) {
        String error = playError(state, actor, id, from, free);
        if (error != null) { complete.accept(new CardResult(Outcome.REFUSED, id, error)); return; }
        var source = card(id);
        if (!BattleTargeting.playable(this, source)) { complete.accept(new CardResult(Outcome.REFUSED, id, "play_condition_failed")); return; }
        long form = source.form; Battle.Zone zone = source.zone;
        var choice = BattleTargeting.query(this, source);
        if (choice == null) { commitPlay(id, from, free, pose, List.of(), complete); return; }
        long parent = currentExecution;
        BattleChoices.open(this, parent,id, choice, (e, selected, status) -> {
            if (status.equals("cancelled")) { complete.accept(new CardResult(Outcome.SKIPPED, id, "cancelled")); return; }
            var current = e.card(id);
            if (current.form != form || current.zone != zone || !current.controller.equals(actor)) { complete.accept(new CardResult(Outcome.SKIPPED, id, "source_changed")); return; }
            var refreshed = BattleTargeting.query(e, current);
            var eligible = selected.stream().filter(ref -> refreshed != null && refreshed.options().contains(ref)).toList();
            e.commitPlay(id, from, free, pose, eligible, complete);
        }, "cancelled");
    }
    private void commitPlay(long id, Set<Battle.Zone> from, boolean free, BoardGeometry.Pose pose, List<ProgramData.Reference> selected, java.util.function.Consumer<CardResult> complete) {
        var card = card(id); String error = playError(state, card.controller, id, from, free);
        if (error != null) { complete.accept(new CardResult(Outcome.REFUSED, id, error)); return; }
        if (!BattleTargeting.playable(this, card)) { complete.accept(new CardResult(Outcome.REFUSED, id, "play_condition_failed")); return; }
        // The trusted Lua operation explicitly grants the payment quote; player commands cannot supply it.
        int price = free ? 0 : card.cost;
        var targets = BattleChoices.capture(this, selected);
        long form = card.form; UUID actor = card.controller; Battle.Zone origin = card.zone;
        schedule(e -> {
            var current = e.card(id);
            // Payment reactions may remove/transform/control the source or change board capacity.
            // The paid quote is final, but must never resurrect a terminal card or play another form.
            String changed = playError(e.state, actor, id, from, true);
            if (current.form != form || current.zone != origin || changed != null) {
                complete.accept(new CardResult(Outcome.STOPPED, id, changed == null ? "paid_source_changed" : changed)); return;
            }
            e.schedule(after -> complete.accept(new CardResult(Outcome.APPLIED, id, "")));
            e.resolvePlay(current, pose, targets, price, free);
        });
        schedule(e -> e.publish(e.fact(BattleSignal.Kind.CARD_PAID.key(), e.card(id), origin, origin, "PAYMENT", 0,
                Map.of("paid", price, "payment", free ? "free" : "normal"))));
        changeResource(card.controller, Resource.ENERGY, null, Operation.ADD, -price);
    }
    private void resolvePlay(Card card, BoardGeometry.Pose pose, List<BattleChoices.Candidate> targets, int price, boolean free) {
        card.playedDisplayCost=price;
        inAction(BattleChange.ActionKind.PLAY, card.id, 0, () -> resolvePlayBody(card, pose, targets, price, free));
    }
    private void resolvePlayBody(Card card, BoardGeometry.Pose pose, List<BattleChoices.Candidate> targets, int price, boolean free) {
        var eligible = BattleChoices.cardTargets(state, targets);
        Long target = targets.isEmpty() ? null : Long.parseLong(targets.getFirst().reference().identity());
        if (target != null && !eligible.contains(target)) target = null;
        Battle.Zone origin = card.zone;
        var acceptedCandidates = triggers.capture(BattleSignal.Kind.CARD_PLAYED.key(), state.players.keySet());
        var definition = card.definition; long form = card.form; UUID actor = card.controller; long playedId = card.id;
        long intent = actions.pending(actions.seed("play", target == null ? 0 : target, 0, playedId, actor, Map.of("origin", "play", "from", origin.name().toLowerCase(java.util.Locale.ROOT), "paid", price, "payment", free ? "free" : "normal",
                "targets", targets.stream().map(candidate -> candidate.reference()).toList())));
        schedule(execution -> execution.playBody(playedId, definition, form, actor, intent, targets));
        cards.playOnBoard(card, pose);
        if(pose!=null&&card.zone==Battle.Zone.PLAY_AREA&&card.type()==Type.ITEM)BattleEquipment.position(this,actor,card,card.pose);
        var accepted = fact(BattleSignal.Kind.CARD_PLAYED.key(), card, origin, Battle.Zone.PLAY_AREA, "PLAY", 0,
                Map.of("intent", new ProgramData.Reference(id, ProgramData.Kind.INTENT, Long.toString(intent))));
        publish(new BattleTriggers.Delivery(accepted.event(), acceptedCandidates));
    }
    private void playBody(long source, CardDefinition definition, long form, UUID actor, long pending, List<BattleChoices.Candidate> selection) {
        var result = actions.play(pending); settle();
        if (finished()) return;
        String resource = card(source).effectsEnabled ? definition.programs().get(Hook.PLAY) : null;
        long body = result.outcome() == Outcome.APPLIED && resource != null ? Math.incrementExact(state.programs.nextExecution) : 0;
        var targets = new ArrayList<>(BattleChoices.cardTargets(state, selection));
        var currentChoice = result.outcome() == Outcome.APPLIED && resource != null ? BattleTargeting.query(this, card(source), definition, form, actor) : null;
        if (currentChoice != null) targets.removeIf(target -> !currentChoice.options().contains(
                new ProgramData.Reference(id, ProgramData.Kind.CARD, Long.toString(target))));
        long primary = result.intent().target(), original = result.intent().originalTarget();
        if (primary != original) {
            targets.remove(original); targets.remove(primary);
            if (primary != 0 && card(primary).zone != Battle.Zone.VOID) targets.addFirst(primary);
        }
        schedule(next -> { next.actionFinished(result.outcome().name().toLowerCase(Locale.ROOT)); next.publish(next.actionFact(result, 0), next.fact(BattleSignal.Kind.PLAY_FINISHED.key(), next.card(source), null, null, "PLAY", 0,
                Map.of("intent", new ProgramData.Reference(next.id, ProgramData.Kind.INTENT, Long.toString(pending)),
                        "targets", targets.stream().map(target -> new ProgramData.Reference(next.id, ProgramData.Kind.CARD, Long.toString(target))).toList(),
                        "status", result.outcome() == Outcome.STOPPED || next.state.programs.cancelled.contains(body) ? "stopped" : "applied"))); });
        if (result.outcome() == Outcome.APPLIED && resource != null) {
            var instance = state.programs.instance(source, form, content.programs().get(resource), runtime, work);
            startProgram(source, resource, "PLAY", null, primary == 0 || !targets.contains(primary) ? null : primary, null, null,
                    currentExecution, "run", 0, instance.id(), form, actor, definition.data(), List.copyOf(targets));
        }

    }
    void replaceHero(UUID participant, String definition) { cards.create(definition, participant, Battle.Zone.PLAY_AREA, false); }
    void healthProvenance(Card card, long source, String cause) {
        healthProvenance(card, source, cause, 0);
    }
    void healthProvenance(Card card, long source, String cause, long group) {
        card.healthSource = source; card.healthActor = actor(source); card.healthCause = cause; card.healthGroup = group;
    }
    // Recalculation during placement belongs to the same atomic zone change. Publish the move first.
    private final Map<Long,Map<String,Object>> placing=new java.util.HashMap<>();
    private void recalculated(Card card, Map<String, Object> before) {
        if(placing.containsKey(card.id)){if(placing.get(card.id)==null)placing.put(card.id,before);return;}
        change(CARD_RECALCULATED, card.id, "RECALCULATE");
        var after = BattleModifiers.values(card);
        publish(fact(BattleSignal.Kind.PROPERTY_CHANGED.key(), card, null, null, "RECALCULATE", 0, Map.of("before", before, "after", after)));
        if (!before.get("health").equals(card.health)) {
            healthProvenance(card, source(), "PROPERTY");
            publish(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "PROPERTY", 0, Map.of("before", before.get("health"), "after", card.health)));
        }
    }
    private Host host(BattlePrograms.Frame frame) {
        UUID actor = frame.actor(); long source = frame.source();
        return new Host() {
            @Override public void attack(long attacker, Long target, boolean forced, java.util.function.Consumer<Map<String, Object>> complete) {
                requireRunning(); new BattleAttacks(BattleExecution.this).attack(attacker, target, forced, complete);
            }
            @Override public void invokeSacrifice(UUID participant, java.util.function.Consumer<Map<String, Object>> complete) {
                requireRunning(); BattleExecution.this.invokeSacrifice(participant, null, complete);
            }
            @Override public void callProgram(String program, String handler, Map<String, Object> parameters, List<Long> targets, java.util.function.Consumer<Map<String, Object>> complete) {
                requireRunning(); var data = new java.util.LinkedHashMap<>(frame.parameters()); data.putAll(parameters);
                runProgram(source, frame.form(), program, handler, actor, data, targets, null, "CALL", (next, outcome, result) -> complete.accept(programReceipt(outcome, result)));
            }
            @Override public void invokeEffect(long target, Hook hook, Map<String, Object> parameters, List<Long> targets, java.util.function.Consumer<Map<String, Object>> complete) {
                requireRunning();
                if (!Set.of(Hook.PLAY, Hook.ENTER_BOARD, Hook.TURN_START, Hook.TURN_END, Hook.DEATH).contains(hook)) throw new IllegalArgumentException("Hook is not an executable effect");
                var original = card(target); var resource = original.definition.programs().get(hook);
                if (resource == null || !original.effectsEnabled) { complete.accept(Map.of("status", "skipped")); return; }
                var data = new java.util.LinkedHashMap<>(original.definition.data()); data.putAll(parameters);
                runProgram(target, original.form, resource, "run", actor, data, targets, null, hook.name(), (next, outcome, result) -> complete.accept(programReceipt(outcome, result)));
            }
            @Override public ResourceResult pay(Resource resource, String token, int amount) {
                requireRunning(); nonnegative(amount); int current = resourceValue(actor, resource, token);
                if (current < amount) return new ResourceResult(current, Outcome.REFUSED);
                return new ResourceResult(changeResource(actor, resource, token, Operation.ADD, -amount), Outcome.APPLIED);
            }
            @Override public boolean reveal(long target) {
                requireRunning(); var card = card(target);
                if (card.zone != Battle.Zone.PLAY_AREA || card.revealed) return false;
                card.revealed = true; BattleExecution.this.change(CARD_REVEALED, card.id, "REVEAL");
                publish(fact(BattleSignal.Kind.CARD_REVEALED.key(), card, null, null, "REVEAL", 0, Map.of())); return true;
            }
            @Override public void playCard(long cardId, Set<Battle.Zone> from, boolean free, java.util.function.Consumer<CardResult> complete) {
                requireRunning(); requestPlay(actor, cardId, from, free, null, complete);
            }
            @Override public Context readContext() { return context(frame); }
            @Override public Map<String, Object> readState() { return state.programs.instance(frame.program()).values(); }
            @Override public long stateRevision() { return state.programs.instance(frame.program()).revision(); }
            @Override public boolean writeState(long revision, Map<String, Object> patch, List<String> clear) {
                requireRunning();
                if (stateRevision() != revision) return false;
                state.programs.write(frame.program(), revision, patch, clear, card(source).zone == Battle.Zone.PLAY_AREA); settle(); return true;
            }
            @Override public ResourceResult change(Resource resource, String token, Operation operation, int value, Map<String, Object> data) {
                requireRunning();
                return changeResourceAction(actor,source,frame.trigger(),resource,token,operation,value,data);
            }
            @Override public void draw(int count, UUID participant, Battle.Zone from, Long selected, java.util.function.Consumer<DrawResult> complete) { requireRunning(); drawCards(participant, count, from, selected, complete); }
            @Override public long subscribe(long target, Subscription subscription, long guard, Map<String, Object> parameters) {
                requireRunning(); runtime.validateSubscription(content.programs().get(frame.resource()), subscription, work);
                var recipient = card(target);
                if (subscription.cardBound() && !recipient.modifiersAllowed) return 0;
                if (recipient.zone == Battle.Zone.VOID && subscription.cardBound() || subscription.cardBound() && target == source && frame.form() != recipient.form) return 0;
                if (target != source && !subscription.cardBound()) throw new IllegalArgumentException("Attached behavior must be card-bound");
                var parentRegistration = state.triggers.registrations.get(frame.registration());
                if (guard == 0 && target == source && subscription.cardBound() && parentRegistration != null) guard = parentRegistration.guard();
                if (guard != 0) {
                    if (!modifiers.canGuard(guard,target,source,subscription.cardBound())) return 0;
                }
                long program = target == source ? frame.program() : state.programs.instance(target, recipient.form, content.programs().get(frame.resource()), runtime, work,
                        "grant/" + source + "/" + frame.program() + "/" + subscription.scope() + "/" + guard).id();
                var data = new java.util.LinkedHashMap<>(frame.parameters()); parameters.keySet().forEach(CardDefinition::requireId); data.putAll(parameters);
                return triggers.register(target, program, frame.resource(), frame.id(), subscription, target == source ? frame.form() : recipient.form,
                        subscription.cardBound() ? recipient.controller : actor, data, false, source, guard);
            }
            @Override public boolean unsubscribe(long registration) { requireRunning(); return triggers.cancel(frame.program(), source, registration); }
            @Override public void endScope(String scope) { requireRunning(); triggers.endScope(frame.program(), scope); }
            @Override public void emitSignal(String name, Map<String, Object> data, boolean bothPlayers) {
                requireRunning(); CardDefinition.requireId(name);
                publish(fact(name, card(source), null, null, "CUSTOM", 0, data,
                        bothPlayers ? state.players.keySet() : Set.of(actor), snapshots(card(source))));
            }
            @Override public List<HealthResult> damage(List<Hit> targets) { requireRunning(); return applyDamage(targets); }
            @Override public List<HealthResult> heal(long target, int amount, Map<String, Object> data) {
                requireRunning(); return applyHealth(List.of(new HealthAction("heal", target, amount, 0, data)));
            }
            @Override public List<HealthResult> health(List<HealthAction> actions) { requireRunning(); return applyHealth(actions); }
            @Override public boolean stopAction(long intent) { requireRunning(); return actions.stop(intent); }
            @Override public boolean stopExecution(long target) { requireRunning(); return BattleExecution.this.stopExecution(target); }
            @Override public boolean burn(long target) {
                requireRunning(); Card card = card(target);
                if (card.zone == Battle.Zone.ASH || card.zone == Battle.Zone.VOID || card.type() == Type.HERO && card.zone == Battle.Zone.PLAY_AREA) return false;
                BattleExecution.this.burn(target, "EFFECT"); return true;
            }
            @Override public ModifierResult changeCard(long target, Property property, Operation operation, Object value, boolean retain) {
                requireRunning();
                if (property.equals(Property.HEALTH)) return changeHealth(target, operation, value);
                var result = modifiers.add(source, target, property, operation, value, Term.permanent(), retain); settle(); return result;
            }
            @Override public ModifierResult sleep(long target){requireRunning();return sleep.apply(source,target);}
            @Override public ModifierResult modifyCard(long target, Property property, Operation operation, Object value, Term duration, boolean retain) {
                requireRunning(); var result = modifiers.add(source, target, property, operation, value, duration, retain); settle(); return result;
            }
            @Override public ModifierResult modifyResource(Resource resource,int amount,boolean followsController,boolean perLevel,Term duration) {
                requireRunning();var result=resourceModifiers.add(source,resource,amount,actor,followsController,perLevel,duration);settle();return result;
            }
            @Override public ModifierResult provideModifiers(String program, Map<String,Object> parameters, Access access, Term duration) {
                requireRunning(); var data = new java.util.LinkedHashMap<>(frame.parameters()); data.putAll(parameters);
                var result = modifiers.provide(source,frame.form(),actor,program,data,access,duration); settle(); return result;
            }
            @Override public boolean removeModifier(long modifier) {
                requireRunning(); boolean removed = resourceModifiers.remove(modifier) || modifiers.remove(modifier); if (removed) settle(); return removed;
            }
            @Override public List<Map<String, Object>> queryModifiers(long target, Access access) {
                requireRunning(); var card = card(target);
                if (!card.faceVisibleTo(actor) && access != Access.RULES && !(access == Access.OWN && card.controller.equals(actor))) return List.of();
                return modifiers.query(target);
            }
            @Override public long summon(String definition) {
                requireRunning(); if (content.card(definition).type() != Type.CREATURE) throw new IllegalArgumentException("Summon requires creature definition");
                var result = cards.create(definition, actor, Battle.Zone.PLAY_AREA, false); return result.outcome() == Outcome.APPLIED ? result.card() : 0;
            }
            @Override public CardResult createCard(String definition, UUID controller, Battle.Zone zone, boolean top, InitialCharacteristics initial) { requireRunning(); return cards.create(definition, controller, zone, top, initial); }
            @Override public CardResult copyCard(long target, UUID controller, Battle.Zone zone, boolean top) { requireRunning(); return cards.copy(target, controller, zone, top); }
            @Override public boolean copyAppearance(long target, long original, String namePrefix) {
                requireRunning(); var from=card(original); var to=card(target);
                if(!from.faceVisibleTo(actor) || to.zone==Battle.Zone.VOID)return false;
                var face=Battle.cardView(state,from,actor).face();
                String prefix=namePrefix+face.namePrefix();
                to.presentation=new Battle.Face(face.name(),to.definition.description(),to.cost,face.art(),List.of(),new Battle.PrintedNumbers(to.cost,0,0,0),to.cost,Map.of(),"",face.textValues(),prefix);
                projectCard(to,"APPEARANCE");return true;
            }
            @Override public CardResult moveCard(long target, Battle.Zone zone, boolean top) { requireRunning(); return cards.move(target, zone, top, "MOVE"); }
            @Override public CardResult restoreCard(long target, int current) { requireRunning(); return cards.restore(target, current); }
            @Override public CardResult configureEffects(long target, Boolean enabled, Boolean modifiersAllowed, boolean clearModifiers, boolean clearBehaviors) { requireRunning(); return cards.configureEffects(target, enabled, modifiersAllowed, clearModifiers, clearBehaviors); }
            @Override public CardResult returnCard(long target, boolean preserveEffects) { requireRunning(); return cards.returned(target, preserveEffects); }
            @Override public CardResult discardCard(long target) { requireRunning(); return discard(target); }
            @Override public CardResult destroyCard(long target) { requireRunning(); return destroy(target); }
            @Override public List<HealthResult> changeDirectHealth(List<HealthAction> changes) { requireRunning(); return changeHealthGroup(changes); }
            @Override public List<CardResult> destroyCards(List<Long> targets, boolean defaultDeparture) { requireRunning(); return destroyGroup(targets, defaultDeparture); }
            @Override public CardResult controlCard(long target, UUID controller) { requireRunning(); return cards.control(target, controller); }
            @Override public CardResult transformCard(long target, String definition) { requireRunning(); return cards.transform(target, definition); }
            @Override public boolean exchangePiles(UUID controller, Battle.Zone first, Battle.Zone second) { requireRunning(); return exchange(controller, first, second); }
            @Override public void shuffle(UUID controller, Battle.Zone zone) { requireRunning(); shufflePile(controller, zone); }
            @Override public List<CardInfo> queryCards(UUID controller, Set<Battle.Zone> zones, Access access) { requireRunning(); return query(actor, controller, zones, access); }
            @Override public List<CardDefinition> definitions() {
                requireRunning();
                if (content.cards().size() > 2048) throw new IllegalStateException("Definition query result limit exceeded");
                return content.cards().values().stream().peek(card -> work.step()).sorted(Comparator.comparing(CardDefinition::id)).toList();
            }
            @Override public List<ProgramData.Reference> random(List<ProgramData.Reference> choices, int count, boolean replacement) {
                requireRunning(); for (var ref : choices) {
                    work.step(); if (!ref.battle().equals(id)) throw new IllegalArgumentException("Foreign random reference");
                    if (ref.kind() == ProgramData.Kind.CARD) card(Long.parseLong(ref.identity()));
                    else if (ref.kind() == ProgramData.Kind.DEFINITION) content.card(ref.identity());
                    else throw new IllegalArgumentException("Random choices require cards or definitions");
                }
                return random.sample(choices, count, replacement);
            }
            @Override public List<Object> randomValues(List<Object> choices,int count,boolean replacement) { requireRunning(); return random.sampleValues(choices,count,replacement); }
            @Override public boolean finished() { return BattleExecution.this.finished(); }
        };
    }
    private void requireRunning() { if (finished()) throw new IllegalStateException("Battle execution has stopped"); }
    private int resourceValue(UUID actor, Resource resource, String token) {
        Player player = state.players.get(actor);
        if (player == null) throw new IllegalArgumentException("Unknown resource participant");
        return switch (resource) {
            case ENERGY -> player.energy; case MAXIMUM_ENERGY -> player.maximum; case ENERGY_CAP -> player.cap;
            case CREATURE_LIMIT -> player.creatureLimit; case HAND_LIMIT -> player.handLimit;case ITEM_LIMIT -> player.itemLimit;
            case TOKEN -> { CardDefinition.requireId(token); yield player.tokens.getOrDefault(token, 0); }
        };
    }
    private ResourceResult changeResourceAction(UUID actor,long source,String hook,Resource resource,String token,Operation operation,int value,Map<String,Object> data) {
        // Mandatory payment/refill keep their rule path; effects and sacrifice rewards expose an intent.
        resourceValue(actor,resource,token);
        if(operation!=Operation.ADD && operation!=Operation.SET)throw new IllegalArgumentException("Resource needs ADD/SET");
        var metadata=new java.util.LinkedHashMap<>(data);
        metadata.put("resource",resource.name().toLowerCase(java.util.Locale.ROOT));metadata.put("operation",operation.name().toLowerCase(java.util.Locale.ROOT));
        metadata.put("token",token==null?"":token);metadata.put("hook",hook);
        var transaction=actions.transaction();
        var plan=transaction.plan(actions.seed("resource",state.players.get(actor).hero,value,source,actor,metadata));transaction.results.add(plan);
        UUID recipient=card(plan.intent().target()).controller;
        int result=resourceValue(actor,resource,token);
        if(plan.outcome()==Outcome.APPLIED)resourceNext(recipient,resource,token,operation,plan.intent().amount());
        transaction.commit();
        if(plan.outcome()==Outcome.APPLIED)result=changeResource(recipient,resource,token,operation,plan.intent().amount());
        if(!finished()){publish(actionFact(plan,0));settle();}
        return new ResourceResult(result,plan.outcome());
    }
    private int resourceNext(UUID actor, Resource resource, String token, Operation operation, int value) {
        work.step(); if (operation != Operation.ADD && operation != Operation.SET) throw new IllegalArgumentException("Resource needs ADD/SET");
        int before = resourceValue(actor, resource, token);var player=state.players.get(actor);
        int base=resource==Resource.CREATURE_LIMIT?player.baseCreatureLimit:resource==Resource.HAND_LIMIT?player.baseHandLimit:resource==Resource.ITEM_LIMIT?player.baseItemLimit:before;
        int changed=operation==Operation.ADD?Math.addExact(base,value):value;nonnegative(changed);
        int next=Math.addExact(changed,before-base);
        if (resource == Resource.MAXIMUM_ENERGY) next = Math.min(next, player.cap);
        if (resource == Resource.ENERGY_CAP && next < player.maximum) throw new IllegalArgumentException("Cap below existing maximum is not supported yet");
        return next;
    }
    int changeResource(UUID actor, Resource resource, String token, Operation operation, int value) {
        int before = resourceValue(actor, resource, token), next = resourceNext(actor, resource, token, operation, value);
        var player = state.players.get(actor);
        switch (resource) {
            case ENERGY -> player.energy = next;
            case MAXIMUM_ENERGY -> player.maximum = next;
            case ENERGY_CAP -> player.cap = next;
            case CREATURE_LIMIT -> { player.baseCreatureLimit=Math.addExact(player.baseCreatureLimit,next-before); player.creatureLimit=next; }
            case HAND_LIMIT -> { player.baseHandLimit=Math.addExact(player.baseHandLimit,next-before); player.handLimit=next; }
            case ITEM_LIMIT -> {player.baseItemLimit=Math.addExact(player.baseItemLimit,next-before);player.itemLimit=next;}
            case TOKEN -> player.tokens.put(token, next);
        }
        resourceChanged(actor,resource,token,before,next);
        settle(); return next;
    }
    void resourceChanged(UUID actor,Resource resource,String token,int before,int next) {
        if(next==before)return;
        {
            emit(RESOURCE_CHANGED, 0, source(), 0, null, new BattleChange.ResourceDelta(actor, resource, token, before, next), null, null, "", state.players.keySet());
            publish(fact(BattleSignal.Kind.RESOURCE_CHANGED.key(), null, null, null, "RESOURCE", 0,
                    Map.of("participant", actor.toString(), "resource", resource.name().toLowerCase(java.util.Locale.ROOT),
                            "token", token == null ? "" : token, "before", before, "after", next), Set.of(actor), Map.of()));
        }
        if (resource == Resource.HAND_LIMIT) {
            List<Card> hand = zone(actor, Battle.Zone.HAND);
            for (int index = next; index < hand.size(); index++) { work.step(); depart(hand.get(index), Battle.Zone.VOID, "HAND_LIMIT"); }
        }
    }
    void drawCards(UUID actor, int count, java.util.function.Consumer<DrawResult> complete) {
        drawCards(actor, count, Battle.Zone.DRAW, null, complete);
    }
    private void drawCards(UUID actor, int count, Battle.Zone from, Long selected, java.util.function.Consumer<DrawResult> complete) {
        nonnegative(count);
        if (!state.players.containsKey(actor)) throw new IllegalArgumentException("Unknown participant");
        if (!Set.of(Battle.Zone.DRAW, Battle.Zone.DISCARD, Battle.Zone.ASH).contains(from)) throw new IllegalArgumentException("Invalid draw source");
        if (selected != null) { card(selected); if (count != 1) throw new IllegalArgumentException("Selected draw requires count 1"); }
        drawNext(actor, count, from, selected, List.of(), List.of(), complete);
    }
    private void drawNext(UUID actor, int count, Battle.Zone from, Long selected, List<Long> received, List<Long> overflow,
                          java.util.function.Consumer<DrawResult> complete) {
        if (count == 0) { complete.accept(new DrawResult(received, overflow)); return; }
        schedule(execution -> execution.drawAttempt(actor, count, from, selected, received, overflow, complete));
    }
    private void drawAttempt(UUID actor, int count, Battle.Zone from, Long selected, List<Long> received, List<Long> overflow,
                             java.util.function.Consumer<DrawResult> complete) {
        work.step(); Player player = state.players.get(actor);
        List<Card> pile = zone(actor, from);
        Card chosen = selected == null ? (pile.isEmpty() ? null : pile.getFirst()) : pile.stream().filter(card -> card.id == selected).findFirst().orElse(null);
        List<Long> nextReceived = new ArrayList<>(received), nextOverflow = new ArrayList<>(overflow);
        var attempted = fact(BattleSignal.Kind.DRAW_ATTEMPTED.key(), null, from, Battle.Zone.HAND, "DRAW", 0,
                Map.of("participant", actor.toString(), "empty", pile.isEmpty()));
        if (chosen == null) {
            schedule(execution -> execution.drawNext(actor, count - 1, from, null, received, overflow, complete));
            publish(attempted);
            if (from == Battle.Zone.DRAW && pile.isEmpty()) {
                int fatigue = player.fatigue; player.fatigue = Math.addExact(fatigue, 1);
                change(FATIGUE, state.players.get(actor).hero, 0, 0, new BattleChange.Health(0, 0, fatigue), "FATIGUE");
                applyDamage(List.of(new Hit(player.hero, fatigue, -1, Map.of("origin", "fatigue"))));
            }
        } else {
            Card card = chosen;
            // The common hand admission rule handles ordinary draws and all other sources.
            boolean full = cards.zones.admit(actor, Battle.Zone.HAND, card.id) == Battle.Zone.VOID;
            if (full) nextOverflow.add(card.id); else nextReceived.add(card.id);
            var resultReceived = List.copyOf(nextReceived); var resultOverflow = List.copyOf(nextOverflow);
            schedule(execution -> execution.drawNext(actor, count - 1, from, null, resultReceived, resultOverflow, complete));
            card.controller = actor;
            var moved = move(card, Battle.Zone.HAND, "DRAW");
            change(CARD_DRAWN, card.id, "DRAW");
            if (!full) change(CARD_UPDATED, card.id, "DRAW");
            List<BattleTriggers.Delivery> facts = new ArrayList<>(); facts.add(attempted); facts.add(moved.getFirst());
            facts.add(fact(BattleSignal.Kind.CARD_DRAWN.key(), card, from, card.zone, full ? "HAND_OVERFLOW" : "DRAW", 0, Map.of()));
            if (full) {
                change(CARD_DEPARTED, card.id, "HAND_OVERFLOW");
                facts.addAll(moved.subList(1, moved.size()));
            }
            publish(facts.toArray(BattleTriggers.Delivery[]::new)); settle();
        }
    }
    List<Card> zone(UUID actor, Battle.Zone zone) {
        return cards.zones.cards(actor, zone);
    }
    private CardResult discard(long target) {
        Card card = card(target);
        if (card.zone == Battle.Zone.VOID || card.zone == Battle.Zone.DISCARD || card.type() == Type.HERO && card.zone == Battle.Zone.PLAY_AREA)
            return new CardResult(Outcome.SKIPPED, target, "unavailable");
        var moved = move(card, Battle.Zone.DISCARD, "DISCARD", BattleSignal.Kind.CARD_DISCARDED.key());
        change(CARD_UPDATED, card.id, "DISCARD");
        publish(moved.toArray(BattleTriggers.Delivery[]::new)); settle();
        return new CardResult(Outcome.APPLIED, target, "");
    }
    CardResult destroy(long target) {
        return destroyGroup(List.of(target), false).getFirst();
    }
    private List<CardResult> destroyGroup(List<Long> targets, boolean defaultDeparture) {
        if (targets.size() > 256 || new java.util.HashSet<>(targets).size() != targets.size()) throw new IllegalArgumentException("Invalid destruction group");
        targets.forEach(this::card); // Resolve the entire input before changing any object.
        List<CardResult> results = new ArrayList<>();
        Map<Long, Battle.Zone> forced = new java.util.LinkedHashMap<>();
        List<BattleTriggers.Delivery> signals = new ArrayList<>();
        for (long target : targets) {
            work.step(); Card card = card(target);
            if (card.zone == Battle.Zone.VOID || card.type() == Type.HERO && card.zone == Battle.Zone.PLAY_AREA) {
                results.add(new CardResult(Outcome.SKIPPED, target, "unavailable")); continue;
            }
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.CREATURE) {
                int before = card.value(); card.kill(); healthProvenance(card, source(), "DESTROY");
                if (!defaultDeparture) forced.put(target, Battle.Zone.VOID);
                signals.add(fact(BattleSignal.Kind.HEALTH_CHANGED.key(), card, null, null, "DESTROY", 0, Map.of("before", before, "after", 0)));
            } else depart(card, defaultDeparture ? card.departure() : Battle.Zone.VOID, "DESTROY");
            results.add(new CardResult(Outcome.APPLIED, target, ""));
        }
        publish(signals.toArray(BattleTriggers.Delivery[]::new));
        if (!finished()) settleBatch(forced, "DESTROY");
        return List.copyOf(results);
    }
    private boolean exchange(UUID controller, Battle.Zone first, Battle.Zone second) {
        if (!state.players.containsKey(controller)) throw new IllegalArgumentException("Unknown participant");
        if (!Set.of(Battle.Zone.DRAW, Battle.Zone.DISCARD).containsAll(List.of(first, second))) throw new IllegalArgumentException("Only draw/discard piles can be exchanged");
        if (first == second) return false;
        var a = zone(controller, first); var b = zone(controller, second);
        List<BattleTriggers.Delivery> moved = new ArrayList<>();
        for (Card card : a) { work.step(); moved.addAll(move(card, second, "EXCHANGE")); }
        for (Card card : b) { work.step(); moved.addAll(move(card, first, "EXCHANGE")); }
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
        publish(fact(BattleSignal.Kind.PILES_EXCHANGED.key(), null, first, second, "EXCHANGE", 0,
                Map.of("participant", controller.toString()), Set.of(controller), Map.of()));
        settle(); return true;
    }
    private void shufflePile(UUID controller, Battle.Zone zone) {
        if (!state.players.containsKey(controller)) throw new IllegalArgumentException("Unknown participant");
        if (!Set.of(Battle.Zone.HAND, Battle.Zone.DRAW, Battle.Zone.DISCARD).contains(zone)) throw new IllegalArgumentException("Zone cannot be shuffled");
        var pile = random.shuffled(zone(controller, zone));
        cards.zones.reorder(pile);
        random.remember("shuffle", pile.stream().map(card -> new ProgramData.Reference(id, ProgramData.Kind.CARD, Long.toString(card.id))).toList());
        publish(fact(BattleSignal.Kind.ZONE_REORDERED.key(), null, zone, zone, "SHUFFLE", 0,
                Map.of("participant", controller.toString()), Set.of(controller), Map.of()));
    }
    private List<CardInfo> query(UUID actor, UUID controller, Set<Battle.Zone> zones, Access access) {
        if (controller != null && !state.players.containsKey(controller)) throw new IllegalArgumentException("Unknown participant");
        List<CardInfo> result = new ArrayList<>();
        for (Card card : BattleZones.ordered(state)) {
            work.step();
            if (!zones.contains(card.zone) || controller != null && !card.controller.equals(controller) && card.zone != Battle.Zone.ASH) continue;
            if (card.zone == Battle.Zone.VOID && access != Access.RULES) continue;
            boolean reveal = card.faceVisibleTo(actor) || access == Access.RULES || access == Access.OWN && card.controller.equals(actor);
            var view = Battle.cardView(state, card, actor, reveal);
            boolean face = view.visibleDefinition() != null;
            result.add(new CardInfo(view, face ? card.owner : null, face && card.created, face ? card.definition.data() : Map.of(), face ? BattleModifiers.values(card) : Map.of()));
            if (result.size() > 2048) throw new IllegalStateException("Card query result limit exceeded");
        }
        return List.copyOf(result);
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
            settle(card, cause, Battle.Zone.ASH);
        } else { moveBurned(card, cause); settle(); }
    }
    private void moveBurned(Card card, String cause) {
        Battle.Zone from = card.zone;
        var moved = move(card, Battle.Zone.ASH, cause, BattleSignal.Kind.CARD_BURNED.key());
        change(CARD_BURNED, card.id, cause);
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
    }
    private ModifierResult changeHealth(long target, Operation operation, Object value) {

        if (!(value instanceof Integer number) || operation != Operation.ADD && operation != Operation.SET) throw new IllegalArgumentException("Current health needs ADD/SET integer");
        return new ModifierResult(changeHealthGroup(List.of(new HealthAction(operation.name().toLowerCase(Locale.ROOT), target, number, 0, Map.of()))).getFirst().outcome(), 0);
    }
    private List<HealthResult> changeHealthGroup(List<HealthAction> changes){return new BattleHealth(this).direct(changes);}
    List<HealthResult> applyDamage(List<Hit> hits,Card weaponWear){return new BattleHealth(this).apply(hits.stream().map(h->new HealthAction("damage",h.target(),h.amount(),h.source(),h.data(),h.actor())).toList(),weaponWear);}
    List<HealthResult> applyDamage(List<Hit> hits){return new BattleHealth(this).apply(hits.stream().map(h->new HealthAction("damage",h.target(),h.amount(),h.source(),h.data(),h.actor())).toList());}
    private List<HealthResult> applyHealth(List<HealthAction> actions){return new BattleHealth(this).apply(actions);}
    BattleTriggers.Delivery actionFact(BattleActions.Resolution resolution, long group) {
        var intent = resolution.intent(); Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("intent", new ProgramData.Reference(id, ProgramData.Kind.INTENT, Long.toString(intent.id())));
        values.put("kind", intent.kind()); values.put("original_kind", intent.originalKind()); values.put("requested", intent.originalAmount()); values.put("resolved", intent.amount());
        values.put("status", resolution.outcome().name().toLowerCase(java.util.Locale.ROOT)); values.put("data", intent.data());
        if (intent.originalTarget() != 0) values.put("requested_target", new ProgramData.Reference(id, ProgramData.Kind.CARD, Long.toString(intent.originalTarget())));
        values.put("applied", intent.applied().stream().map(registration -> new ProgramData.Reference(id, ProgramData.Kind.REGISTRATION, Long.toString(registration))).toList());
        return fact(BattleSignal.Kind.ACTION_RESOLVED.key(), intent.target() == 0 ? null : card(intent.target()), null, null, intent.kind().toUpperCase(java.util.Locale.ROOT), group,
                values, state.players.keySet(), snapshots(intent.target() == 0 ? null : card(intent.target())), intent.source(), intent.actor());
    }
    void depart(Card card, Battle.Zone destination, String cause) {
        Battle.Zone from = card.zone;
        List<String> extra = new ArrayList<>();
        if (destination == Battle.Zone.ASH) extra.add(BattleSignal.Kind.CARD_BURNED.key());
        if (destination == Battle.Zone.VOID && (cause.equals("HAND_LIMIT") || cause.equals("HAND_OVERFLOW")
                || cause.equals("DESTROY") || card.type()==Type.STRUCTURE || card.departure == CardDefinition.Departure.VOID)) extra.add(BattleSignal.Kind.CARD_DESTROYED.key());
        var moved = move(card, destination, cause, extra.toArray(String[]::new));
        change(CARD_DEPARTED, card.id, cause);
        publish(moved.toArray(BattleTriggers.Delivery[]::new));
    }

    void settle() {
        settle(null, null, null);
    }
    private void settle(Card burned, String burnCause, Battle.Zone forcedDestination) {
        if (finished()) return;
        settleBatch(burned == null ? Map.of() : Map.of(burned.id, forcedDestination), burnCause);
    }
    private void settleBatch(Map<Long, Battle.Zone> forced, String burnCause) {
        modifiers.refresh();
        resourceModifiers.refresh();
        List<Card> deaths = state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA
                && card.type() == Type.CREATURE && !card.alive()).sorted(sourceOrder(true)).toList();
        List<BattleTriggers.Delivery> signals = new ArrayList<>();
        long deathGroup = deaths.isEmpty() ? 0 : ++state.effectGroup;
        // Capture the entire group before the first departure, including listeners dying in this group.
        for (Card card : deaths) {
            card.pendingDeath = deathGroup;
            boolean burning = forced.containsKey(card.id);
            signals.add(fact(BattleSignal.Kind.CREATURE_DIED.key(), card, Battle.Zone.PLAY_AREA,
                    burning ? forced.get(card.id) : card.departure(), burning ? burnCause : card.healthCause, deathGroup,
                    Map.of("cause_group", Long.toString(card.healthGroup)), state.players.keySet(), snapshots(card),
                    card.healthSource, card.healthActor == null ? state.active : card.healthActor));
        }
        // All lethal objects leave together; every slot is free before the first death hook.
        for (Card card : deaths) {
            if (forced.get(card.id) == Battle.Zone.ASH) moveBurned(card, burnCause);
            else if (forced.containsKey(card.id)) depart(card, forced.get(card.id), burnCause);
            else depart(card, card.departure(), "DEATH");
            change(CREATURE_DIED, card.id, card.healthSource, deathGroup, null, card.healthCause);
        }
        for (Card card : state.cards.values()) {
            if (card.zone == Battle.Zone.PLAY_AREA && card.type() == Type.ITEM && !card.alive()) {
                depart(card, card.departure(), "DURABILITY");
            }
        }
        for(var building:List.copyOf(state.cards.values())){
            if(building.zone==Battle.Zone.PLAY_AREA && building.type()==Type.STRUCTURE && building.health<=0)
                depart(building,Battle.Zone.VOID,"BUILDING_DESTROYED");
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
                if (program == null) execution.finishDeath(deadId,deathGroup);
                else execution.invoke(dead, program, Hook.DEATH.name(), null, null, event, event.card(dead.controller),
                        (done,outcome,result) -> done.finishDeath(deadId,deathGroup));
            };
        }).toArray(BattlePrograms.Task[]::new));
    }
    private void finishDeath(long cardId, long group) {
        var card = card(cardId);
        if (card.pendingDeath == group) card.pendingDeath = 0;
        settle();
    }
    void finish(UUID winner, boolean draw, String reason) {
        if (finished()) return;
        state.endingReason=reason;
        state.winner = winner;
        state.draw = draw;
        state.stage = Battle.Stage.FINISHED;
        state.cards.values().forEach(card -> card.pendingDeath = 0);
        fact(BattleSignal.Kind.BATTLE_FINISHED.key(), null, null, null, reason, 0,
                Map.of("draw", draw, "winner", winner == null ? "" : winner.toString()));
        state.triggers.clear();
        state.actions.clear();
        state.programs.clear();

        emit(BATTLE_FINISHED, 0, 0, 0, null, null, null, new BattleChange.Outcome(winner, draw, reason), reason, state.players.keySet());
    }
    void startTurnModifiers() { modifiers.boundary(Edge.TURN_START); settle(); }
    void expireTurnModifiers() {
        modifiers.boundary(Edge.TURN_END);
        settle();
    }
    Card card(long id) {
        Card card = state.cards.get(id);
        if (card == null) throw new IllegalArgumentException("Unknown battle card");
        return card;
    }
    private static void nonnegative(int value) { if (value < 0) throw new IllegalArgumentException("Expected nonnegative value"); }
}
