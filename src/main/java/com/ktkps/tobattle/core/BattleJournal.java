package com.ktkps.tobattle.core;

import java.util.*;
import static com.ktkps.tobattle.core.BattleChange.*;

/** Captures immutable per-recipient before/after views at mutation boundaries. Lives in the transaction draft. */
final class BattleJournal {
    long nextAction;
    final Map<UUID, Map<Long, Battle.CardView>> known = new LinkedHashMap<>();
    final Map<UUID, Battle.ChoiceView> choices = new LinkedHashMap<>();
    BattleJournal copy() {
        var copy = new BattleJournal(); copy.nextAction = nextAction;
        known.forEach((viewer, cards) -> copy.known.put(viewer, new LinkedHashMap<>(cards))); copy.choices.putAll(choices); return copy;
    }
    void baseline(BattleState state, BattleContent content) {
        for (UUID viewer : state.players.keySet()) {
            var cards = known.computeIfAbsent(viewer, ignored -> new LinkedHashMap<>());
            state.cards.values().forEach(card -> cards.put(card.id, Battle.cardView(state, card, viewer)));
            var choice = BattleChoices.project(state, content, viewer);
            if (choice == null) choices.remove(viewer); else choices.put(viewer, choice);
        }
    }
    Trace trace(BattleState state, ActionKind kind, UUID actor, long source, long target, long execution) {
        var parent = state.programs.trace;
        return new Trace(++nextAction, parent == null ? 0 : parent.id(), state.programs.root, kind, actor, source, target, execution);
    }
    private static Health publicHealth(Health health,Battle.CardView source){
        if(health==null||health.visual()==null||source!=null&&source.face()!=null)return health;
        return new Health(health.before(),health.after(),health.amount(),health.damageType());
    }
    Battle.Event emit(BattleState state, BattleContent content, Kind kind, long cardId, long sourceId, long group, Health health,
                      ResourceDelta resource, Turn turn, Outcome outcome, String cause, Set<UUID> audience) {
        long sequence = ++state.sequence;
        Map<UUID, BattleChange> views = new LinkedHashMap<>();
        for (UUID viewer : state.players.keySet()) {
            ChoiceDelta choice = null;
            if (kind == Kind.CHOICE_OPENED || kind == Kind.CHOICE_CLOSED) {
                var prior = choices.get(viewer); var next = BattleChoices.project(state, content, viewer);
                if (prior == null && next == null) continue;
                choice = new ChoiceDelta(prior, next);
                if (next == null) choices.remove(viewer); else choices.put(viewer, next);
            }
            var cards = known.computeIfAbsent(viewer, ignored -> new LinkedHashMap<>());
            var before = cards.get(cardId); var card = state.cards.get(cardId);
            var after = card == null ? null : Battle.cardView(state, card, viewer);
            var origin = state.cards.get(sourceId);
            var source = origin == null ? null : Battle.cardView(state, origin, viewer);
            boolean visibility = before != null && after != null && (before.face() == null) != (after.face() == null)
                    && (kind == Kind.CARD_UPDATED || kind == Kind.CARD_RECALCULATED);
            if (audience.contains(viewer) || visibility) views.put(viewer, new BattleChange(sequence, state.programs.root, state.programs.trace,
                    group, visibility ? Kind.CARD_VISIBILITY_CHANGED : kind, cardId == 0 ? null : new CardDelta(before, after), source,
                    visibility ? null : publicHealth(health,source), resource, choice, turn, outcome, cause));
            // A private notification cannot advance another recipient's historical baseline.
            if (after != null && (audience.contains(viewer) || visibility)) cards.put(cardId, after);
        }
        var observed=state.cards.get(cardId);var trace=state.programs.trace;
        var played=kind==Kind.ACTION_STARTED&&trace!=null&&trace.kind()==ActionKind.PLAY?state.cards.get(trace.source()):null;
        var fact=new Battle.Observation(observed==null?0:observed.id,observed==null?null:observed.owner,observed==null?null:observed.controller,observed==null?"":observed.definition.id(),observed==null?null:observed.zone,observed!=null&&observed.created,played==null?null:trace.actor(),played==null?"":played.definition.id(),played!=null&&(played.created||!played.owner.equals(trace.actor())));
        return new Battle.Event(sequence, kind, views, cause,fact);
    }
}
