package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.Message;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Confirmed client state only. Card handles survive reconciliation and zone changes. */
public final class ClientBattleState {
    public static final class CardObject {
        private Battle.CardView confirmed;
        private CardObject(Battle.CardView confirmed) { this.confirmed = confirmed; }
        public Battle.CardView confirmed() { return confirmed; }
    }
    private final Map<Long, CardObject> cards = new LinkedHashMap<>();
    private Battle.View view;
    private BattleProtocol.Ack lastAck;
    private List<BattleProtocol.Fact> lastFacts = List.of();
    private long sequence;
    private boolean available;
    private Message publication;
    public Battle.View view() { return view; }
    public boolean available() { return available; }
    public BattleProtocol.Ack lastAck() { return lastAck; }
    public List<BattleProtocol.Fact> lastFacts() { return lastFacts; }
    public Message publication() { return publication; }
    public Map<Long, CardObject> cards() { return Collections.unmodifiableMap(cards); }

    boolean apply(Message message) {
        if (message.sequence() <= sequence) return false;
        if (message.kind() == BattleProtocol.Kind.STATE && view != null && view.id().equals(message.battle())
                && message.snapshot().revision() < view.revision()) throw new IllegalArgumentException("Snapshot revision regressed");
        Map<Long, Battle.CardView> incoming = new LinkedHashMap<>();
        if (message.kind() == BattleProtocol.Kind.STATE) {
            for (Battle.CardView card : message.snapshot().cards()) {
                if (card.id() <= 0 || card.controller() == null || card.zone() == null
                        || (card.visibleDefinition() == null) != (card.visibleStats() == null)
                        || (card.pose() != null) != (card.zone() == Battle.Zone.PLAY_AREA)
                        || card.holder() != null && card.pose() == null
                        || incoming.put(card.id(), card) != null) throw new IllegalArgumentException("Invalid snapshot card");
            }
        }
        sequence = message.sequence();
        publication = message;
        lastFacts = List.of();
        if (message.ack() != null) lastAck = message.ack();
        if (message.kind() == BattleProtocol.Kind.CLOSED) {
            if (view == null || message.battle().equals(view.id()) || message.battle().equals(BattleProtocol.NO_BATTLE)) clearBattle();
        } else if (message.kind() == BattleProtocol.Kind.UNAVAILABLE) {
            available = false; lastFacts = List.of();
        } else if (message.kind() == BattleProtocol.Kind.STATE) {
            if (view == null || !view.id().equals(message.battle())) {
                cards.clear(); lastAck = message.ack();
            }
            Battle.View snapshot = message.snapshot();
            cards.keySet().retainAll(incoming.keySet());
            incoming.forEach((id, card) -> {
                CardObject object = cards.computeIfAbsent(id, ignored -> new CardObject(card));
                // Hidden faces replace previous knowledge; the same object is retained.
                object.confirmed = card;
            });
            view = snapshot; available = true; lastFacts = message.facts();
        }
        return true;
    }
    void unavailable() { available = false; lastFacts = List.of(); }
    private void clearBattle() { view = null; cards.clear(); lastFacts = List.of(); available = false; }
    void clear() { clearBattle(); lastAck = null; publication = null; sequence = 0; }
}
