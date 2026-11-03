package com.ktkps.tobattle.core;

import java.util.*;

/** Owns pending decisions, opaque option projection and one-use authoritative responses. */
final class BattleChoices {
    @FunctionalInterface interface Completion {
        void complete(BattleExecution execution, List<ProgramData.Reference> selected, String status);
    }
    record Candidate(ProgramData.Reference reference, Battle.Zone zone, UUID controller, long form) {}
    record Pending(EffectRuntime.Choice spec, List<Candidate> candidates, Completion completion, String expiration,long source) {}

    static List<Candidate> capture(BattleExecution e, List<ProgramData.Reference> options) {
        List<Candidate> candidates = new ArrayList<>();
        for (var ref : options) {
            e.work.step();
            if (!ref.battle().equals(e.id)) throw new IllegalArgumentException("Foreign choice reference");
            if (ref.kind() == ProgramData.Kind.CARD) {
                var card = e.state.cards.get(Long.parseLong(ref.identity()));
                if (card == null || card.zone == Battle.Zone.VOID) throw new IllegalArgumentException("Missing choice card");
                candidates.add(new Candidate(ref, card.zone, card.controller, card.form));
            } else if (ref.kind() == ProgramData.Kind.DEFINITION) {
                e.content.card(ref.identity()); candidates.add(new Candidate(ref, null, null, 0));
            } else throw new IllegalArgumentException("Choice needs card or definition references");
        }
        return List.copyOf(candidates);
    }
    static void open(BattleExecution e, long execution,long source, EffectRuntime.Choice spec, Completion completion) {
        open(e, execution,source,spec,completion,"expired");
    }
    static void open(BattleExecution e, long execution,long source, EffectRuntime.Choice spec, Completion completion, String expiration) {
        if (!e.state.players.containsKey(spec.participant())) throw new IllegalArgumentException("Unknown choice participant");
        var candidates = capture(e, spec.options());
        var participant = spec.participant();
        // Revealing a previously hidden face cannot be undone by cancelling the decision.
        boolean disclosure = spec.reveal() && spec.options().stream().anyMatch(ref ->
                ref.kind() == ProgramData.Kind.DEFINITION || ref.kind() == ProgramData.Kind.CARD
                        && !e.state.cards.get(Long.parseLong(ref.identity())).faceVisibleTo(participant));
        if (disclosure && spec.cancelable()) spec = new EffectRuntime.Choice(spec.participant(), spec.prompt(), spec.options(),
                spec.minimum(), spec.maximum(), spec.ordered(), false, spec.reveal(), spec.timeoutTicks());
        var pending = new Pending(spec, candidates, completion, expiration,source);
        if (spec.options().size() < spec.minimum() || spec.options().isEmpty() || spec.maximum() == 0) {
            completion.complete(e, List.of(), "skipped"); return;
        }
        e.state.programs.waiting = new BattlePrograms.Waiting(UUID.randomUUID(), execution, spec.participant(), spec.prompt(), e.state.stage, pending);
        e.stage(Battle.Stage.WAITING);
    }
    static String validate(Pending pending, List<Integer> selected, boolean cancel) {
        if (cancel) return pending.spec().cancelable() && selected.isEmpty() ? null : "choice_cancel_forbidden";
        if (selected.size() < pending.spec().minimum() || selected.size() > pending.spec().maximum()
                || new HashSet<>(selected).size() != selected.size()) return "invalid_choice_count";
        for (int index : selected) if (index < 0 || index >= pending.candidates().size()) return "invalid_choice_option";
        return null;
    }
    static List<ProgramData.Reference> selected(BattleState state, Pending pending, List<Integer> indices) {
        var ordered = new ArrayList<>(indices);
        if (!pending.spec().ordered()) ordered.sort(Integer::compareTo);
        return ordered.stream().map(pending.candidates()::get).filter(candidate -> eligible(state, candidate)).map(Candidate::reference).toList();
    }
    static List<Long> cardTargets(BattleState state, List<Candidate> candidates) {
        return candidates.stream().filter(candidate -> eligible(state, candidate)).map(candidate -> Long.parseLong(candidate.reference().identity())).toList();
    }
    private static boolean eligible(BattleState state, Candidate candidate) {
        if (candidate.zone() == null) return true;
        var card = state.cards.get(Long.parseLong(candidate.reference().identity()));
        return card != null && card.zone == candidate.zone() && card.form == candidate.form() && card.controller.equals(candidate.controller());
    }
    static Battle.ChoiceView project(BattleState state, BattleContent content, UUID viewer) {
        var wait = state.programs.waiting;
        if (wait == null || wait.choice() == null || !wait.actor().equals(viewer)) return null;
        var pending = wait.choice(); var spec = pending.spec();
        List<Battle.ChoiceOption> options = new ArrayList<>();
        for (int index = 0; index < pending.candidates().size(); index++) {
            var candidate = pending.candidates().get(index); var ref = candidate.reference();
            if (ref.kind() == ProgramData.Kind.CARD) {
                var card = state.cards.get(Long.parseLong(ref.identity()));
                boolean face = spec.reveal() || card.faceVisibleTo(viewer);
                var shown=face?Battle.cardView(state,card,viewer,true):null;
                // Existing cards keep their model identity; only the choice-scoped face may be revealed.
                options.add(new Battle.ChoiceOption(index, card.zone == Battle.Zone.VOID ? 0 : card.id,
                        shown==null?null:shown.face(),
                        shown==null?null:shown.visibleStats()));
            } else {
                var definition = content.card(ref.identity());
                options.add(new Battle.ChoiceOption(index, 0,
                        spec.reveal() ? Battle.face(definition, definition.cost()) : null,
                        spec.reveal() ? new Battle.Stats(definition.type(), definition.attack(), definition.maxHealth(), definition.maxHealth(), definition.durability(),
                                true, false, 0, false, false,1,Battle.BuildingSlot.NONE,false,definition.tags()) : null));
            }
        }
        var source=state.cards.get(pending.source());
        long visibleSource=source!=null && (source.zone==Battle.Zone.PLAY_AREA || source.controller.equals(viewer) && source.zone!=Battle.Zone.VOID)?source.id:0;
        return new Battle.ChoiceView(wait.token(), spec.prompt(), spec.minimum(), spec.maximum(), spec.ordered(), spec.cancelable(), spec.timeoutTicks(), options,visibleSource);
    }
}
