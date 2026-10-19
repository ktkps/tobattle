package com.ktkps.tobattle.core;

import java.util.Map;
import java.util.Objects;

/** Immutable content; an instance never edits its definition. */
public record CardDefinition(String id, Type type, int cost, int attack, int maxHealth,
                             int durability, Departure departure, Map<Hook, String> programs) {
    public enum Type { SPELL, CREATURE, HERO, WEAPON }
    public enum Departure { DEFAULT, ASH, VOID }
    public enum Hook { PLAY, SACRIFICE }

    public CardDefinition {
        requireId(id);
        Objects.requireNonNull(type);
        Objects.requireNonNull(departure);
        programs = Map.copyOf(programs);
        programs.values().forEach(CardDefinition::requireId);
        if (cost < 0 || attack < 0 || maxHealth < 0 || durability < 0) throw new IllegalArgumentException("Negative card parameter");
        if ((type == Type.HERO || type == Type.CREATURE) && maxHealth == 0) throw new IllegalArgumentException("Living card needs health");
        if (type == Type.HERO && attack != 0) throw new IllegalArgumentException("Hero has no intrinsic attack");
    }

    public static void requireId(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.contains("..")) {
            throw new IllegalArgumentException("Invalid content ID: " + id);
        }
    }
}
