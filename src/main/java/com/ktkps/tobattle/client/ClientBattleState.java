package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.Message;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One object per card across confirmed state, presentation and provisional gestures. */
public final class ClientBattleState {
    public static final class CardObject {
        private Battle.CardView confirmed;
        Battle.CardView shown;
        Battle.CardView lastShown;
        double x, y, width, height, angle, alpha = 1, lunge, strike;
        boolean positioned;
        long flashUntil;
        CardObject attackTo;
        private CardObject(Battle.CardView card) { alpha = 0; }
        public Battle.CardView confirmed() { return confirmed; }
        public Battle.CardView shown() { return shown; }
        public Battle.CardView appearance() { return shown != null ? shown : lastShown; }
        void present(Battle.CardView card) { shown = card; if (card != null) lastShown = card; }
    }
    private final Map<Long, CardObject> cards = new LinkedHashMap<>();
    private final BattleAnimator animator = new BattleAnimator(this);
    final TableGesture gesture = new TableGesture();
    final java.util.List<Integer> choiceSelection = new java.util.ArrayList<>();
    private Battle.View view;
    private BattleProtocol.Ack lastAck;
    private List<BattleProtocol.Fact> lastFacts = List.of();
    private long sequence;
    private boolean available, presentationSync;
    private Message publication;
    public Battle.View view() { return view; }
    public boolean available() { return available; }
    public BattleProtocol.Ack lastAck() { return lastAck; }
    public List<BattleProtocol.Fact> lastFacts() { return lastFacts; }
    public Message publication() { return publication; }
    public BattleAnimator animator() { return animator; }
    public Map<Long, CardObject> cards() { return Collections.unmodifiableMap(cards); }
    CardObject object(Battle.CardView card) { return cards.computeIfAbsent(card.id(), ignored -> new CardObject(card)); }
    void presentationOrder(List<Battle.CardView> ordered) {
        // Reorder references to the same objects; reconciliation never replaces a card identity.
        Map<Long, CardObject> next = new LinkedHashMap<>();
        for (var card : ordered) next.put(card.id(), object(card));
        cards.forEach(next::putIfAbsent); cards.clear(); cards.putAll(next);
    }
    boolean takePresentationSync() { boolean needed = presentationSync; presentationSync = false; return needed; }
    void presentationLost() { gesture.cancelled = true; presentationSync = true; }

    boolean apply(Message message) {
        if (message.sequence() <= sequence) return false;
        if (message.kind() == BattleProtocol.Kind.STATE && view != null && view.id().equals(message.battle())
                && message.snapshot().revision() < view.revision()) throw new IllegalArgumentException("Snapshot revision regressed");
        Map<Long, Battle.CardView> incoming = new LinkedHashMap<>();
        if (message.kind() == BattleProtocol.Kind.STATE) {
            for (Battle.CardView card : message.snapshot().cards()) {
                if (card.id() <= 0 || card.controller() == null || card.zone() == null
                        || (card.visibleDefinition() == null) != (card.visibleStats() == null)
                        || (card.face() == null) != (card.visibleStats() == null)
                        || (card.pose() != null) != (card.zone() == Battle.Zone.PLAY_AREA)
                        || card.holder() != null && card.pose() == null
                        || incoming.put(card.id(), card) != null) throw new IllegalArgumentException("Invalid snapshot card");
            }
            var choice = message.snapshot().choice();
            if (choice != null) {
                if (message.snapshot().stage() != Battle.Stage.WAITING || choice.token() == null || choice.options().size() > 256
                        || choice.minimum() < 0 || choice.maximum() < choice.minimum() || choice.maximum() > 256) throw new IllegalArgumentException("Invalid pending choice");
                for (int i = 0; i < choice.options().size(); i++) {
                    var option = choice.options().get(i);
                    if (option.index() != i || option.card() < 0 || option.card() != 0 && !incoming.containsKey(option.card())
                            || (option.face() == null) != (option.stats() == null)) throw new IllegalArgumentException("Invalid choice option");
                }
            }
        }
        sequence = message.sequence(); publication = message; lastFacts = List.of();
        if (message.ack() != null) lastAck = message.ack();
        if (message.kind() == BattleProtocol.Kind.CLOSED) clearBattle();
        else if (message.kind() == BattleProtocol.Kind.UNAVAILABLE) unavailable();
        else if (message.kind() == BattleProtocol.Kind.STATE) {
            boolean different = view == null || !view.id().equals(message.battle());
            boolean reset = different || !available || message.ack() != null && message.ack().result() == BattleProtocol.Result.SYNCED;
            if (different) { cards.clear(); gesture.clear(); lastAck = message.ack(); }
            cards.values().forEach(object -> object.confirmed = null);
            incoming.values().forEach(card -> object(card).confirmed = card);
            for (BattleProtocol.Fact fact : message.facts()) if (fact.card() != null) object(fact.card());
            var previousChoice = view == null || view.choice() == null ? null : view.choice().token();
            var nextChoice = message.snapshot().choice() == null ? null : message.snapshot().choice().token();
            if (different || !java.util.Objects.equals(previousChoice, nextChoice)) choiceSelection.clear();
            view = message.snapshot(); available = true; lastFacts = message.facts();
            if (view.stage() == Battle.Stage.WAITING) gesture.clear();
            animator.accept(message, reset);
        }
        return true;
    }
    void unavailable() { available = false; lastFacts = List.of(); gesture.cancelled = true; }
    void collectRetired() { cards.values().removeIf(object -> object.confirmed == null && object.shown == null && object.alpha < .01); }
    private void clearBattle() { view = null; cards.clear(); gesture.clear(); choiceSelection.clear(); animator.clear(); lastFacts = List.of(); available = false; }
    void clear() { clearBattle(); lastAck = null; publication = null; sequence = 0; presentationSync = false; }
}
