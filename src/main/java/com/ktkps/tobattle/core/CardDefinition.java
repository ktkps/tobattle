package com.ktkps.tobattle.core;

import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Immutable content; an instance never edits its definition. */
public record CardDefinition(String id, Type type, int cost, int attack, int maxHealth, int durability,
                             Departure departure, Set<String> tags, String name, String description,
                             Map<Hook, String> programs, Map<String, Listener> listeners, Map<String, Object> data, ProgramData.Schema properties, boolean concealed, boolean cleanup,EffectRuntime.Access continuousAccess, boolean collectible) {
    /** Classification tags; attack and retaliation changes come from authored effects. */
    public static final String VIGOR_TAG="tobattle:vigor";
    public static final String SLEEPING_TAG="tobattle:sleeping";
    public static final String STARTING_HERO_TAG="tobattle:starting";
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
    public int initialArmor(){return (Integer)data.getOrDefault("tobattle:initial_armor",0);}
    public boolean sacrificeAllowed(){return (Boolean)data.getOrDefault("tobattle:sacrifice_allowed",true);}
    public boolean boosterEligible(){return collectible && !Boolean.FALSE.equals(data.get("tobattle:booster_eligible"));}
    public enum Type { SPELL, CREATURE, HERO, ITEM, STRUCTURE }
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
        for(String key:List.of("tobattle:sacrifice_allowed","tobattle:booster_eligible"))
            if(data.containsKey(key)&&!(data.get(key) instanceof Boolean))throw new IllegalArgumentException(key+" must be boolean");
        if(data.containsKey("tobattle:ai_target")&&!Set.of("any","harm","heal","benefit","ally","enemy").contains(data.get("tobattle:ai_target")))throw new IllegalArgumentException("Unknown advisory target intent");
        if(data.containsKey("tobattle:initial_armor") && (!(data.get("tobattle:initial_armor") instanceof Integer amount)||amount<0||type!=Type.CREATURE&&type!=Type.HERO))
            throw new IllegalArgumentException("Initial armor requires nonnegative integer on a character");
        if(data.containsKey("tobattle:subtype")){
            if(!(data.get("tobattle:subtype") instanceof String subtype))throw new IllegalArgumentException("Subtype must be an ID");
            requireId(subtype);var typed=new java.util.HashSet<>(tags);typed.add(subtype);tags=Set.copyOf(typed);
        }
        if(tags.contains(STARTING_HERO_TAG)&&type!=Type.HERO)throw new IllegalArgumentException("Starting subtype requires hero type");
        if(tags.size()>64)throw new IllegalArgumentException("Too many card tags including subtype");
        if(cost<0||attack<0||maxHealth<0||durability<0)throw new IllegalArgumentException("Negative card parameter");
        if((type==Type.CREATURE||type==Type.HERO||type==Type.STRUCTURE)&&maxHealth==0)throw new IllegalArgumentException("Living card needs health");
        if(type==Type.ITEM&&(durability==0||maxHealth!=0))throw new IllegalArgumentException("Item needs durability and no health");
        if(type!=Type.ITEM&&durability!=0)throw new IllegalArgumentException("Durability belongs to items");
        if(type==Type.HERO&&attack!=0||type==Type.STRUCTURE&&attack!=0)throw new IllegalArgumentException("Hero and structure have no intrinsic attack");
        if(type==Type.STRUCTURE){
            if(departure!=Departure.DEFAULT && departure!=Departure.VOID)throw new IllegalArgumentException("Buildings depart to void");
            if(programs.containsKey(Hook.PLAY) || programs.containsKey(Hook.ENTER_BOARD) || programs.containsKey(Hook.DEATH))
                throw new IllegalArgumentException("Buildings have no play/entry/death programs");
        }
    }

    public int descriptionBase(Map<?,?> binding){
        if(binding.containsKey("value")==binding.containsKey("data"))throw new IllegalArgumentException("Description binding needs exactly one value or data reference");
        Object raw=binding.get("value");
        if(binding.get("data") instanceof String key){requireId(key);raw=data.get(key);}
        if(!(raw instanceof Integer number))throw new IllegalArgumentException("Description value must reference an integer");
        if(binding.containsKey("kind")&&!(binding.get("kind") instanceof String))throw new IllegalArgumentException("Description kind must be a string");
        if(binding.get("kind") instanceof String kind&&!Set.of("damage","heal","number").contains(kind))throw new IllegalArgumentException("Invalid description value kind");
        if(binding.containsKey("kind")&&!binding.get("kind").equals("number")&&!binding.containsKey("data"))throw new IllegalArgumentException("Dynamic descriptions must reference effect data");
        return number;
    }
    public String subtype(){return data.get("tobattle:subtype") instanceof String id?id:"";}
    public String typeLabel(){return subtype().isEmpty()?"@tobattle.type."+type.name().toLowerCase(java.util.Locale.ROOT):"@"+subtype().replace(':','.').replace('/','.');}
    public static void requireId(String id) {
        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.contains("..")) {
            throw new IllegalArgumentException("Invalid content ID: " + id);
        }
    }
}
