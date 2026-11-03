package com.ktkps.tobattle.core;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable content; an instance never edits its definition. */
public record CardDefinition(String id, Type type, int cost, int attack, int maxHealth,
                             int durability, Departure departure, Set<String> tags, String name, String description,
                             Map<Hook, String> programs, Map<String, Listener> listeners, Map<String, Object> data, ProgramData.Schema properties, boolean concealed, boolean cleanup,EffectRuntime.Access continuousAccess, boolean collectible) {
    /** Built-in attack classification; retaliation changes still come from authored effects. */
    public static final String RANGED_ATTACK_TAG="tobattle:ranged";
    public record Listener(String program, String handler, String condition, String active, Set<Battle.Zone> zones,
                           boolean once, boolean lastKnown, int priority, boolean perLevel) {
        public Listener(String program,String handler,String condition,String active,Set<Battle.Zone> zones,boolean once,boolean lastKnown,int priority) { this(program,handler,condition,active,zones,once,lastKnown,priority,true); }
        public Listener { requireId(program); zones = Set.copyOf(zones); }
        public EffectRuntime.Subscription subscription(String event) {
            return new EffectRuntime.Subscription("definition/" + event, event, handler, condition, active, zones,
                    once, lastKnown, EffectRuntime.Lifetime.PROGRAM, "definition", true, true, priority);
        }
    }
    public enum Type { SPELL, CREATURE, HERO, WEAPON, BUILDING }
    public enum Departure { DEFAULT, ASH, VOID }
    public enum Hook { BATTLE_START, ENTER_BOARD, PLAY, SACRIFICE, TURN_START, TURN_END, DEATH, PLAY_TARGETS, PLAY_CHECK, ATTACK_COST, CONTINUOUS }

    public CardDefinition {
        requireId(id);
        Objects.requireNonNull(type);
        Objects.requireNonNull(departure);
        Objects.requireNonNull(continuousAccess);
        tags=Set.copyOf(tags);if(tags.size()>64)throw new IllegalArgumentException("Too many card tags");tags.forEach(CardDefinition::requireId);
        Objects.requireNonNull(name); Objects.requireNonNull(description);
        if (name.length() > 128 || description.length() > 2048) throw new IllegalArgumentException("Card text too long");
        programs = Map.copyOf(programs);
        programs.values().forEach(CardDefinition::requireId);
        listeners = Map.copyOf(listeners);
        listeners.forEach((kind, listener) -> listener.subscription(kind));
        Objects.requireNonNull(properties); properties.fields().keySet().forEach(CardDefinition::requireId);
        data = ProgramData.record(data);
        data.keySet().forEach(CardDefinition::requireId);
        if (cost < 0 || attack < 0 || maxHealth < 0 || durability < 0) throw new IllegalArgumentException("Negative card parameter");
        if ((type == Type.HERO || type == Type.CREATURE || type == Type.BUILDING) && maxHealth == 0) throw new IllegalArgumentException("Living card needs health");
        if(type==Type.BUILDING){
            if(attack!=0 || durability!=0)throw new IllegalArgumentException("Building has health, no attack or durability");
            if(departure!=Departure.DEFAULT && departure!=Departure.VOID)throw new IllegalArgumentException("Buildings depart to void");
            if(programs.containsKey(Hook.PLAY) || programs.containsKey(Hook.ENTER_BOARD) || programs.containsKey(Hook.DEATH))
                throw new IllegalArgumentException("Buildings have no play/entry/death programs");
        }
        if (type == Type.HERO && attack != 0) throw new IllegalArgumentException("Hero has no intrinsic attack");
    }

    public static void requireId(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.contains("..")) {
            throw new IllegalArgumentException("Invalid content ID: " + id);
        }
    }
}
