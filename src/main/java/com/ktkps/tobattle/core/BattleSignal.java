package com.ktkps.tobattle.core;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable rule fact. Per-viewer snapshots never borrow the later visibility of a card. */
public record BattleSignal(String kind, long sequence, long root, long action, long execution, long parentEvent,
                           UUID actor, long source, Map<UUID, Battle.CardView> cards, Battle.Zone from, Battle.Zone to,
                           String cause, long group, Map<String, Object> values, Set<UUID> audience, Set<UUID> details) {
    public enum Kind {
        ACTION_RESOLVED, TURN_STEP, CARD_REVEALED, SACRIFICE_EFFECT_STARTED, SACRIFICE_EFFECT_FINISHED,
        CARD_CREATED, ZONE_CHANGED, CARD_ENTERED_BOARD, CARD_PAID, CARD_PLAYED, PLAY_FINISHED, CARD_SACRIFICED,
        CARD_DRAWN, DRAW_ATTEMPTED, CARD_BURNED, CARD_DESTROYED, CREATURE_DIED,
        BUILDING_UPGRADED, CARD_COPIED, CARD_RETURNED, CARD_DISCARDED, CARD_TRANSFORMED, CONTROLLER_CHANGED, PILES_EXCHANGED, ZONE_REORDERED,
        ATTACK_STARTED, ATTACK_FINISHED, DAMAGE_RESOLVED, HEALING_RESOLVED, HEALTH_CHANGED,
        PROPERTY_CHANGED, RESOURCE_CHANGED, STAGE_CHANGED, TURN_STARTED, TURN_FINISHED, BATTLE_FINISHED;
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }
    public BattleSignal {
        requireKind(kind); Objects.requireNonNull(cause);
        if (sequence <= 0) throw new IllegalArgumentException("Expected fact identity");
        cards = Map.copyOf(cards); values = ProgramData.record(values);
        audience = Set.copyOf(audience); details = Set.copyOf(details);
    }
    public Battle.CardView card(UUID viewer) { return cards.get(viewer); }
    public Map<String, Object> data(UUID viewer) { return details.contains(viewer) ? values : Map.of(); }
    public static void requireKind(String name) {
        if (name != null && name.contains(":")) { CardDefinition.requireId(name); return; }
        if (name == null || java.util.Arrays.stream(Kind.values()).noneMatch(kind -> kind.key().equals(name))) {
            throw new IllegalArgumentException("Unknown rule event: " + name);
        }
    }
}
