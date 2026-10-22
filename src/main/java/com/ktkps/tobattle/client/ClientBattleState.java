package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.Message;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;

/** Confirmed recipient-filtered state and stable card identities. No rendering, gestures or animation clock. */
public final class ClientBattleState {
    public static final class CardObject {
        private Battle.CardView confirmed, displayed;
        private CardObject() {}
        /** Null when this identity is no longer present in the current snapshot. */
        public Battle.CardView confirmed() { return confirmed; }
        public Battle.CardView displayed() { return displayed; }
    }
    private final Map<Long, CardObject> cards = new LinkedHashMap<>();
    private Battle.View view, displayedView;
    private final BattleHistory history = new BattleHistory();
    private final Map<Long, Integer> retained = new HashMap<>();
    private long changeSequence;
    private java.util.UUID viewer;
    public BattleHistory history() { return history; }
    public Battle.View displayedView() { return displayedView; }
    private BattleProtocol.Ack lastAck;
    private List<BattleChange> lastFacts = List.of();
    private long sequence;
    private boolean available;
    private Message publication;
    private BattleProtocol.SessionInfo sessionInfo;
    private long sessionAt;
    public BattleProtocol.SessionInfo sessionInfo() { return sessionInfo; }
    public float secondsRemaining() {
        return sessionInfo == null ? -1 : Math.max(0, sessionInfo.remainingTicks() / 20f
                - (sessionInfo.paused() ? 0 : (System.nanoTime() - sessionAt) / 1_000_000_000f));
    }
    public Battle.View view() { return view; }
    public boolean available() { return available; }
    public BattleProtocol.Ack lastAck() { return lastAck; }
    public List<BattleChange> lastFacts() { return lastFacts; }
    public Message publication() { return publication; }
    public Map<Long, CardObject> cards() { return Collections.unmodifiableMap(cards); }
    private CardObject object(long id) { return cards.computeIfAbsent(id, ignored -> new CardObject()); }

    boolean apply(Message message) {
        if (message.sequence() <= sequence) return false;
        if (message.kind() == BattleProtocol.Kind.STATE && view != null && view.id().equals(message.battle())
                && message.snapshot().revision() < view.revision()) throw new IllegalArgumentException("Snapshot revision regressed");
        Map<Long, Battle.CardView> incoming = new LinkedHashMap<>();
        if (message.kind() == BattleProtocol.Kind.STATE) {
            for (Battle.CardView card : message.snapshot().cards()) {
                validateCard(card);
                if (card == null || incoming.put(card.id(), card) != null) throw new IllegalArgumentException("Invalid snapshot card");
            }
            var choice = message.snapshot().choice();
            if (choice != null) {
                if (message.snapshot().stage() != Battle.Stage.WAITING || choice.token() == null || choice.options().size() > 256
                        || choice.minimum() < 0 || choice.maximum() < choice.minimum() || choice.maximum() > 256)
                    throw new IllegalArgumentException("Invalid pending choice");
                for (int i = 0; i < choice.options().size(); i++) {
                    var option = choice.options().get(i);
                    if (option.index() != i || option.card() < 0 || option.card() != 0 && !incoming.containsKey(option.card())
                            || (option.face() == null) != (option.stats() == null)) throw new IllegalArgumentException("Invalid choice option");
                }
            }
        }
        long orderedChange = 0;
        for (var change : message.facts()) {
            if (change.sequence() <= orderedChange) throw new IllegalArgumentException("Change sequence regressed");
            orderedChange = change.sequence();
            if (change.card() != null) { validateCard(change.card().before()); validateCard(change.card().after()); }
            validateCard(change.source());
        }
        sequence = message.sequence(); publication = message; lastFacts = List.of();
        if (message.ack() != null) lastAck = message.ack();
        if (message.kind() == BattleProtocol.Kind.CLOSED) clearBattle();
        else if (message.kind() == BattleProtocol.Kind.UNAVAILABLE) unavailable();
        else if (message.kind() == BattleProtocol.Kind.STATE) {
            if (view == null || !view.id().equals(message.battle())) {
                cards.clear(); retained.clear(); history.clear(); changeSequence = 0; displayedView = null; lastAck = message.ack();
            }
            cards.values().forEach(object -> object.confirmed = null);
            incoming.values().forEach(card -> object(card.id()).confirmed = card);
            var accepted = new java.util.ArrayList<BattleChange>();
            long previous = changeSequence;
            for (var fact : message.facts()) {
                if (fact.sequence() <= previous) continue;
                if (fact.card() != null) object(fact.card().id());
                if (fact.source() != null) object(fact.source().id());
                history.accept(fact); accepted.add(fact);
            }
            if (!accepted.isEmpty()) changeSequence = accepted.getLast().sequence();
            viewer = message.viewer(); view = message.snapshot(); available = true; lastFacts = List.copyOf(accepted);
            // Current visibility revocation is owned here, independently of the animation queue.
            for (var entry : incoming.entrySet()) {
                var object = object(entry.getKey());
                if (entry.getValue().face() == null && object.displayed != null) object.displayed = hidden(object.displayed);
            }
            sessionInfo = message.session(); sessionAt = System.nanoTime();
        }
        return true;
    }
    private static void validateCard(Battle.CardView card) {
        if (card == null) return;
        if (card.id() <= 0 || card.zoneOrder() < 0 || card.controller() == null || card.zone() == null
                || (card.visibleDefinition() == null) != (card.visibleStats() == null)
                || (card.face() == null) != (card.visibleStats() == null)
                || (card.pose() != null) != (card.zone() == Battle.Zone.PLAY_AREA)) throw new IllegalArgumentException("Invalid change card");
    }
    private static Battle.CardView hidden(Battle.CardView card) {
        return new Battle.CardView(card.id(), card.controller(), card.zone(), null, null, card.pose(), null, null, card.zoneOrder());
    }
    private Battle.CardView permitted(Battle.CardView card) {
        if (card == null) return null;
        var object = cards.get(card.id());
        return object != null && object.confirmed != null && object.confirmed.face() == null ? hidden(card) : card;
    }
    /** Display cursor reduction; consumers never construct substitute card views or search ahead. */
    public void beginDisplay(BattleChange change) {
        if (change.card() != null) {
            var delta = change.card(); var after = delta.after();
            object(delta.id()).displayed = permitted(after != null && after.zone() == Battle.Zone.VOID ? delta.before() : after);
        }
        if (displayedView == null || change.turn() == null && change.choice() == null && change.resource() == null
                && change.outcome() == null && change.kind() != BattleChange.Kind.HERO_REPLACED) return;
        var old = displayedView;
        var stage = old.stage(); var active = old.activePlayer(); long turn = old.turn(), hero = old.hero();
        var choice = old.choice(); var winner = old.winner(); boolean draw = old.draw();
        Map<String, Integer> own = old.resources(), enemy = old.opponentResources();
        if (change.turn() != null) { stage = change.turn().after(); active = change.turn().active(); turn = change.turn().number(); }
        if (change.choice() != null) choice = change.choice().after();
        if (change.outcome() != null) { stage = Battle.Stage.FINISHED; winner = change.outcome().winner(); draw = change.outcome().draw(); }
        if (change.kind() == BattleChange.Kind.HERO_REPLACED && change.card().after() != null && change.card().after().controller().equals(viewer)) hero = change.card().id();
        if (change.resource() != null) {
            var resource = change.resource();
            String key = switch (resource.resource()) {
                case ENERGY -> "energy"; case MAXIMUM_ENERGY -> "maximum_energy"; case ENERGY_CAP -> "energy_cap";
                case CREATURE_LIMIT -> "creature_limit"; case HAND_LIMIT -> "hand_limit"; case TOKEN -> "token:" + resource.token();
            };
            var values = new LinkedHashMap<>(resource.participant().equals(viewer) ? own : enemy); values.put(key, resource.after());
            if (resource.participant().equals(viewer)) own = Map.copyOf(values); else enemy = Map.copyOf(values);
        }
        displayedView = new Battle.View(old.id(), old.revision(), stage, turn, active, hero, old.reversed(), winner, draw, own, old.cards(), choice, enemy);
    }

    public void finishDisplay(BattleChange change) {
        if (change.card() != null) object(change.card().id()).displayed = permitted(change.card().after());
    }
    public void displayBaseline(Battle.View snapshot) {
        displayedView = snapshot; cards.values().forEach(card -> card.displayed = null);
        snapshot.cards().forEach(card -> object(card.id()).displayed = permitted(card));
    }
    /** The presentation queue pins identities until its batch fence, not until the end of battle. */
    public Runnable retain(List<BattleChange> changes, Battle.View snapshot) {
        Set<Long> ids = new HashSet<>(); snapshot.cards().forEach(card -> ids.add(card.id()));
        for (var change : changes) {
            if (change.card() != null) ids.add(change.card().id());
            if (change.source() != null) ids.add(change.source().id());
            if (change.action() != null) {
                ids.add(change.action().source());
                if (change.action().target() > 0) ids.add(change.action().target());
            }
        }
        ids.forEach(id -> retained.merge(id, 1, Integer::sum));
        return () -> ids.forEach(id -> retained.computeIfPresent(id, (key, count) -> count <= 1 ? null : count - 1));
    }
    public boolean retained(long id) { return retained.containsKey(id); }
    public void collect(Set<Long> visualOwners) {
        cards.entrySet().removeIf(entry -> entry.getValue().confirmed == null && !retained(entry.getKey()) && !visualOwners.contains(entry.getKey()));
    }
    void unavailable() { available = false; lastFacts = List.of(); }
    private void clearBattle() { view = displayedView = null; cards.clear(); retained.clear(); history.clear(); changeSequence = 0; lastFacts = List.of(); available = false; sessionInfo = null; }
    void clear() { clearBattle(); lastAck = null; publication = null; sequence = 0; }
}
