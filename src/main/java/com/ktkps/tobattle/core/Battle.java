package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Authoritative command boundary. No Minecraft, transport or presentation dependencies. */
public final class Battle {
    public enum Zone { PLAY_AREA, SACRIFICE_AREA, HAND, DRAW, DISCARD, VOID, ASH }
    public enum Stage { START, ACTIVE, END_LOCK, ATTACKS, END_EFFECTS, CLEANUP, WAITING, FINISHED, FAULTED }
    public enum Status { APPLIED, REFUSED, FAILED }
    public record Participant(UUID id, String hero, List<String> deck) {
        public Participant { Objects.requireNonNull(id); deck = List.copyOf(deck); }
    }
    public record Event(long sequence, String name, Map<String, String> values, Set<UUID> viewers, CardView card) {
        public Event { values = Map.copyOf(values); viewers = Set.copyOf(viewers); }
        public Event(long sequence, String name, Map<String, String> values, Set<UUID> viewers) { this(sequence, name, values, viewers, null); }
    }
    /** Server-internal facts; these must pass through visibility filtering before network delivery. */
    public record Transition(Status status, String reason, long revision, List<Event> events) {
        public Transition { events = List.copyOf(events); }
    }
    public record Stats(CardDefinition.Type type, int attack, int health, int maximumHealth, int durability,
                        boolean attackAllowed, boolean entryAttackAllowed, int targetPriority,
                        boolean attackReady, boolean attackSkipped) {}
    public record CardView(long id, UUID controller, Zone zone, String visibleDefinition, Stats visibleStats,
                           BoardGeometry.Pose pose, UUID holder, Face face, Long attackTarget) {}
    public record Face(String name, String description, int cost) {}
    public record ChoiceOption(int index, long card, Face face, Stats stats) {}
    public record ChoiceView(UUID token, String prompt, int minimum, int maximum, boolean ordered,
                             boolean cancelable, int timeoutTicks, List<ChoiceOption> options) {
        public ChoiceView { options = List.copyOf(options); }
    }
    public record View(UUID id, long revision, Stage stage, long turn, UUID activePlayer, long hero, boolean reversed,
                       UUID winner, boolean draw, Map<String, Integer> resources, List<CardView> cards, ChoiceView choice) {
        public View { resources = Map.copyOf(resources); cards = List.copyOf(cards); }
    }
    private final UUID id = UUID.randomUUID();
    private final Thread owner = Thread.currentThread();
    private final BattleContent content;
    private final EffectRuntime effects;
    private BattleState state = new BattleState();

    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second) {
        this(content, effects, first, second, UUID.randomUUID().getMostSignificantBits());
    }
    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second, long randomSeed) {
        this.content = Objects.requireNonNull(content); this.effects = Objects.requireNonNull(effects);
        if (first.id.equals(second.id)) throw new IllegalArgumentException("Battle needs two distinct participants");
        state.active = first.id; state.turn = 1; state.randomSeed = state.randomState = randomSeed;
        BattleExecution execution = execution(state, new ArrayList<>());
        addParticipant(execution, first, 100, 0);
        addParticipant(execution, second, -100, 180);
        state.initializing = false;
        List<BattlePrograms.Task> initial = new ArrayList<>();
        for (BattleState.Player player : state.players.values()) {
            long hero = player.hero;
            initial.add(e -> e.hook(e.state.cards.get(hero), CardDefinition.Hook.ENTER_BOARD, null));
        }
        for (BattleState.Player player : state.players.values()) {
            long hero = player.hero;
            initial.add(e -> e.hook(e.state.cards.get(hero), CardDefinition.Hook.BATTLE_START, null));
        }
        initial.add(e -> new TurnFlow(e).begin(true));
        execution.schedule(initial.toArray(BattlePrograms.Task[]::new));
        try { execution.drain(); }
        catch (RuntimeException failure) { state.programs.clear(); state.triggers.clear(); state.actions.clear(); throw failure; }
    }

    private void addParticipant(BattleExecution execution, Participant participant, double y, double angle) {
        CardDefinition hero = content.card(participant.hero);
        if (hero.type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected a hero definition");
        if (participant.deck.size() < 6) throw new IllegalArgumentException("Initial deck needs at least six cards");
        BattleState.Player player = new BattleState.Player();
        state.players.put(participant.id, player);
        player.hero = execution.cards.initial(participant.id, hero, Zone.PLAY_AREA, new BoardGeometry.Pose(0, y, angle)).id;
        int index = 0;
        for (String definition : participant.deck) {
            execution.cards.initial(participant.id, content.card(definition), index++ < 6 ? Zone.HAND : Zone.DRAW,
                    new BoardGeometry.Pose(0, y, angle));
        }
    }

    public Transition sacrifice(UUID actor, long cardId, long expectedRevision) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        if (error != null) return refusal(error);
        BattleState.Card card = state.cards.get(cardId);
        if (!ownHand(actor, card)) return refusal("card_not_in_own_hand");
        return accept(execution -> execution.sacrifice(execution.state.cards.get(cardId)));
    }

    /** All plays share this boundary; a chosen target is validated before payment. */
    public Transition play(UUID actor, long cardId, long expectedRevision) {
        return play(actor, cardId, expectedRevision, null);
    }
    public Transition play(UUID actor, long cardId, long expectedRevision, BoardGeometry.Pose pose) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        if (error != null) return refusal(error);
        error = BattleExecution.playError(state, actor, cardId, Set.of(Zone.HAND), false);
        if (error != null) return refusal(error);
        try {
            if (!BattleTargeting.playable(new BattleExecution(id, content, effects, state, new ArrayList<>(), new EffectRuntime.Work()), state.cards.get(cardId))) return refusal("play_condition_failed");
        } catch (RuntimeException failure) {
            System.getLogger(Battle.class.getName()).log(System.Logger.Level.WARNING, "Play check failed in battle " + id, failure);
            return refusal("play_check_failed");
        }
        return accept(execution -> execution.requestPlay(actor, cardId, Set.of(Zone.HAND), false, pose, ignored -> {}));
    }

    public Transition endTurn(UUID actor, long expectedRevision) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        return error == null ? accept(execution -> new TurnFlow(execution).end()) : refusal(error);
    }

    /** Changes only the voluntary automatic-attack choice for this turn, not effect-imposed attack rules. */
    public Transition toggleAttackSkip(UUID actor, long cardId, long expectedRevision) {
        checkThread();
        String error = activeCommand(actor, expectedRevision);
        if (error != null) return refusal(error);
        BattleState.Card card = state.cards.get(cardId);
        if (card == null || card.zone != Zone.PLAY_AREA || !card.controller.equals(actor)
                || card.type() != CardDefinition.Type.CREATURE && card.type() != CardDefinition.Type.HERO) {
            return refusal("not_an_allied_character");
        }
        if (card.holder != null) return refusal("card_already_held");
        BattleCombat combat = new BattleCombat(state);
        if (!combat.attackSkipped(card) && !combat.readyToAttack(card)) return refusal("attack_not_ready");
        return accept(execution -> execution.toggleAttackSkip(execution.state.cards.get(cardId)));
    }

    /** Both participants can arrange board cards in the active stage; ownership is not a movement lock. */
    public Transition grab(UUID actor, long cardId, long expectedRevision) {
        checkThread(); String error = boardCommand(actor, cardId, expectedRevision);
        if (error != null) return refusal(error);
        BattleState.Card card = state.cards.get(cardId);
        if (card.holder != null) return refusal("card_already_held");
        if (state.cards.values().stream().anyMatch(other -> actor.equals(other.holder))) return refusal("another_card_held");
        return accept(execution -> {
            execution.state.cards.get(cardId).holder = actor;
            execution.publicEvent("card_grabbed", Map.of("card", Long.toString(cardId), "actor", actor.toString()));
        });
    }
    public Transition release(UUID actor, long cardId, long expectedRevision) {
        checkThread(); String error = boardCommand(actor, cardId, expectedRevision);
        if (error != null) return refusal(error);
        if (!actor.equals(state.cards.get(cardId).holder)) return refusal("card_not_held_by_actor");
        return accept(execution -> execution.release(execution.state.cards.get(cardId), "RELEASE"));
    }
    /** Surrender is permitted regardless of whose turn it is. */
    public Transition surrender(UUID actor, long expectedRevision) {
        checkThread();
        if (expectedRevision != state.revision) return refusal("stale_command");
        return concede(actor, "SURRENDER");
    }
    /** Trusted connection-lifecycle input; it cannot change an already fixed outcome. */
    public Transition disconnected(UUID actor) {
        checkThread();
        return concede(actor, "DISCONNECT");
    }
    private Transition concede(UUID actor, String reason) {
        if (!state.players.containsKey(actor)) return refusal("not_a_participant");
        if (state.stage == Stage.FINISHED || state.stage == Stage.FAULTED) return refusal("battle_stopped");
        UUID winner = state.players.keySet().stream().filter(player -> !player.equals(actor)).findFirst().orElseThrow();
        return accept(execution -> execution.finish(winner, false, reason));
    }
    public Transition move(UUID actor, long cardId, BoardGeometry.Pose pose, long expectedRevision) {
        checkThread(); Objects.requireNonNull(pose);
        String error = boardCommand(actor, cardId, expectedRevision);
        if (error != null) return refusal(error);
        if (!actor.equals(state.cards.get(cardId).holder)) return refusal("card_not_held_by_actor");
        return accept(execution -> {
            execution.state.cards.get(cardId).pose = pose;
            execution.publicEvent("card_moved", Map.of("card", Long.toString(cardId), "actor", actor.toString(),
                    "x", Double.toString(pose.x()), "y", Double.toString(pose.y()), "angle", Double.toString(pose.angle())));
        });
    }

    /** Trusted rule-host operation; not a free command available to participants. */
    public Transition replaceHero(UUID participant, String definition) {
        checkThread();
        if (!state.players.containsKey(participant) || state.stage == Stage.WAITING || state.stage == Stage.FINISHED || state.stage == Stage.FAULTED) {
            return refusal("invalid_participant_or_stage");
        }
        if (content.card(definition).type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected hero");
        return accept(execution -> execution.replaceHero(participant, definition));
    }

    /** Server-only wait port. Client choices and timeout policies are supplied by the choice subsystem. */
    public record Pending(UUID token, UUID actor, String reason) {}
    public Pending pending() {
        checkThread(); var waiting = state.programs.waiting;
        return waiting == null ? null : new Pending(waiting.token(), waiting.actor(), waiting.reason());
    }
    public Transition resume(UUID actor, UUID token, long expectedRevision, Map<String, Object> response) {
        checkThread(); var waiting = state.programs.waiting;
        if (state.stage != Stage.WAITING || waiting == null || waiting.choice() != null) return refusal("no_pending_execution");
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (!waiting.actor().equals(actor) || !waiting.token().equals(token)) return refusal("invalid_wait_response");
        Map<String, Object> data;
        try { data = ProgramData.record(response); }
        catch (IllegalArgumentException invalid) { return refusal("invalid_response_data"); }
        return accept(execution -> {
            var pending = execution.state.programs.waiting;
            execution.state.programs.frames.get(pending.execution()).fiber().resume(data);
            execution.state.programs.waiting = null;
            execution.stage(pending.previousStage());
        });
    }
    public Transition choose(UUID actor, UUID token, long expectedRevision, List<Integer> indices, boolean cancel) {
        checkThread(); var waiting = state.programs.waiting;
        if (state.revision != expectedRevision) return refusal("stale_command");
        if (waiting == null || waiting.choice() == null || !waiting.actor().equals(actor) || !waiting.token().equals(token)) return refusal("invalid_choice_token");
        String error = BattleChoices.validate(waiting.choice(), indices, cancel);
        if (error != null) return refusal(error);
        var selected = BattleChoices.selected(state, waiting.choice(), indices);
        return completeChoice(selected, cancel ? "cancelled" : selected.isEmpty() ? "skipped" : "applied");
    }
    /** Trusted timer input; sessions supply elapsed ticks, never a client deadline. */
    public Transition expireChoice(UUID token) {
        checkThread(); var waiting = state.programs.waiting;
        if (waiting == null || waiting.choice() == null || !waiting.token().equals(token) || waiting.choice().spec().timeoutTicks() == 0) return refusal("no_expiring_choice");
        return completeChoice(List.of(), waiting.choice().expiration());
    }
    public int choiceTimeoutTicks() { checkThread(); var wait = state.programs.waiting; return wait == null || wait.choice() == null ? 0 : wait.choice().spec().timeoutTicks(); }
    private Transition completeChoice(List<ProgramData.Reference> selected, String status) {
        return accept(e -> {
            var waiting = e.state.programs.waiting; e.state.programs.waiting = null;
            e.stage(waiting.previousStage()); e.completeChoice(waiting, selected, status);
        });
    }
    public void close() {
        checkThread(); state.programs.clear(); state.triggers.clear(); state.actions.clear();
        if (state.stage != Stage.FINISHED) state.stage = Stage.FAULTED;
    }

    public long revision() { checkThread(); return state.revision; }

    public View view(UUID viewer) {
        checkThread();
        BattleState.Player player = state.players.get(viewer);
        if (player == null) throw new IllegalArgumentException("Not a participant");
        return new View(id, state.revision, state.stage, state.turn, state.active, player.hero, !state.players.keySet().iterator().next().equals(viewer),
                state.winner, state.draw, player.resources(), visibleCards(state, viewer), BattleChoices.project(state, content, viewer));
    }
    static List<CardView> visibleCards(BattleState state, UUID viewer) {
        List<CardView> result = new ArrayList<>();
        for (BattleState.Card card : BattleZones.ordered(state)) {
            if (card.zone == Zone.VOID) continue;
            result.add(cardView(state, card, viewer));
        }
        return List.copyOf(result);
    }
    static List<CardView> ruleCards(BattleState state, UUID viewer) {
        return BattleZones.ordered(state).stream().filter(card -> card.zone != Zone.VOID)
                .map(card -> cardView(state, card, viewer, card.faceVisibleTo(viewer) || card.controller.equals(viewer))).toList();
    }
    static Map<Long, Map<String, Object>> attributes(BattleState state, UUID viewer, boolean ownHidden) {
        Map<Long, Map<String, Object>> result = new java.util.LinkedHashMap<>();
        for (var card : state.cards.values()) if (card.zone != Zone.VOID && (card.faceVisibleTo(viewer) || ownHidden && card.controller.equals(viewer)))
            result.put(card.id, Map.of("properties", BattleModifiers.values(card), "data", card.definition.data()));
        return Map.copyOf(result);
    }
    static CardView cardView(BattleState state, BattleState.Card card, UUID viewer) {
        return cardView(state, card, viewer, card.faceVisibleTo(viewer));
    }
    static CardView cardView(BattleState state, BattleState.Card card, UUID viewer, boolean visible) {
        BattleCombat combat = new BattleCombat(state);
        return new CardView(card.id, card.controller, card.zone, visible ? card.definition.id() : null,
                visible ? new Stats(card.type(), card.attack, card.health, card.maximumHealth, card.durability,
                        card.attackAllowed, card.entryAttackAllowed, card.targetPriority,
                        (state.stage == Stage.ACTIVE || state.stage == Stage.ATTACKS) && combat.canAutoAttack(card), combat.attackSkipped(card)) : null,
                card.zone == Zone.PLAY_AREA ? card.pose : null, card.holder,
                visible ? new Face(card.definition.name(), card.definition.description(), card.cost) : null,
                visible && (state.stage == Stage.ACTIVE || state.stage == Stage.ATTACKS) && combat.canAutoAttack(card)
                        ? combat.target(card).id : null);
    }
    static long creatureCount(BattleState state, UUID owner) {
        return state.cards.values().stream().filter(card -> card.zone == Zone.PLAY_AREA
                && card.type() == CardDefinition.Type.CREATURE && card.controller.equals(owner)).count();
    }
    private String activeCommand(UUID actor, long revision) {
        if (revision != state.revision) return "stale_command";
        if (!state.players.containsKey(actor)) return "not_a_participant";
        if (state.stage != Stage.ACTIVE || !actor.equals(state.active)) return "not_active_player";
        return null;
    }
    private String boardCommand(UUID actor, long cardId, long revision) {
        if (revision != state.revision) return "stale_command";
        if (!state.players.containsKey(actor)) return "not_a_participant";
        if (state.stage != Stage.ACTIVE) return "movement_locked";
        BattleState.Card card = state.cards.get(cardId);
        return card == null || card.zone != Zone.PLAY_AREA ? "card_not_on_board" : null;
    }
    private static boolean ownHand(UUID actor, BattleState.Card card) {
        return card != null && card.zone == Zone.HAND && card.controller.equals(actor);
    }
    private BattleExecution execution(BattleState target, List<Event> events) {
        if (target.programs.work == null) {
            target.programs.work = new EffectRuntime.Work(); target.programs.root++;
        }
        return new BattleExecution(id, content, effects, target, events, target.programs.work);
    }
    private Transition accept(Consumer<BattleExecution> action) {
        BattleState draft = state.copy();
        List<Event> events = new ArrayList<>();
        if (draft.programs.waiting == null) {
            draft.programs.work = new EffectRuntime.Work(); draft.programs.root++;
        }
        BattleExecution execution = execution(draft, events);
        draft.programs.action++; draft.programs.boundary++;
        Status status = Status.APPLIED;
        String reason = "";
        try { action.accept(execution); execution.settle(); execution.drain(); }
        catch (RuntimeException failure) {
            // Accepted actions are never replayed or rolled back after a paid, committed effect step.
            status = Status.FAILED; reason = "execution_failed root=" + draft.programs.root + " action=" + draft.programs.action + ": " + failure.getMessage();
            if (reason.length() > 4096) reason = reason.substring(0, 4096);
            if (draft.stage != Stage.FINISHED) draft.stage = Stage.FAULTED;
            draft.programs.clear(); draft.triggers.clear(); draft.actions.clear();
            execution.releaseHolds(null, "EXECUTION_FAILED");
            execution.event("execution_failed", Map.of("reason", reason));
        }
        draft.revision++; state = draft;
        return new Transition(status, reason, state.revision, events);
    }
    private Transition refusal(String reason) { return new Transition(Status.REFUSED, reason, state.revision, List.of()); }
    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Battle accessed outside its server thread");
    }
}
