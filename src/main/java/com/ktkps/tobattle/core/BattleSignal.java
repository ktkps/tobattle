package com.ktkps.tobattle.core;

import java.util.Objects;

/** Immutable rule event, independent from network/presentation facts. Both initial kinds reveal their subject. */
public record BattleSignal(Kind kind, long sequence, Battle.CardView card, Battle.Zone from, Battle.Zone to, String cause) {
    public enum Kind { CARD_SACRIFICED, CREATURE_DIED }
    public BattleSignal {
        Objects.requireNonNull(kind); Objects.requireNonNull(card); Objects.requireNonNull(from);
        Objects.requireNonNull(to); Objects.requireNonNull(cause);
        if (sequence <= 0 || card.visibleDefinition() == null) throw new IllegalArgumentException("Expected public event subject");
    }
}
