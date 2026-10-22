package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.Message;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Confirmed recipient-filtered state and stable card identities. No rendering, gestures or animation clock. */
public final class ClientBattleState {
    public static final class CardObject {
        private Battle.CardView confirmed;
        private CardObject() {}
        /** Null when this identity is no longer present in the current snapshot. */
        public Battle.CardView confirmed() { return confirmed; }
    }
    private final Map<Long, CardObject> cards = new LinkedHashMap<>();
    private Battle.View view;
    private BattleProtocol.Ack lastAck;
    private List<BattleProtocol.Fact> lastFacts = List.of();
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
    public List<BattleProtocol.Fact> lastFacts() { return lastFacts; }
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
                if (card.id() <= 0 || card.controller() == null || card.zone() == null
                        || (card.visibleDefinition() == null) != (card.visibleStats() == null)
                        || (card.face() == null) != (card.visibleStats() == null)
                        || (card.pose() != null) != (card.zone() == Battle.Zone.PLAY_AREA)
                        || incoming.put(card.id(), card) != null) throw new IllegalArgumentException("Invalid snapshot card");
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
        sequence = message.sequence(); publication = message; lastFacts = List.of();
        if (message.ack() != null) lastAck = message.ack();
        if (message.kind() == BattleProtocol.Kind.CLOSED) clearBattle();
        else if (message.kind() == BattleProtocol.Kind.UNAVAILABLE) unavailable();
        else if (message.kind() == BattleProtocol.Kind.STATE) {
            if (view == null || !view.id().equals(message.battle())) { cards.clear(); lastAck = message.ack(); }
            cards.values().forEach(object -> object.confirmed = null);
            incoming.values().forEach(card -> object(card.id()).confirmed = card);
            for (var fact : message.facts()) if (fact.card() != null) object(fact.card().id());
            view = message.snapshot(); available = true; lastFacts = message.facts();
            sessionInfo = message.session(); sessionAt = System.nanoTime();
        }
        return true;
    }
    void unavailable() { available = false; lastFacts = List.of(); }
    private void clearBattle() { view = null; cards.clear(); lastFacts = List.of(); available = false; sessionInfo = null; }
    void clear() { clearBattle(); lastAck = null; publication = null; sequence = 0; }
}
