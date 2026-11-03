package com.ktkps.tobattle.core;

import java.util.Map;

/** A battle pins one content snapshot; a resource reload only affects subsequent battles. */
public final class BattleContent {
    private final Map<String,CardDefinition> cards;
    private final Map<String,Program> programs;
    private final String baseHero;
    private final Map<String,ProgramData.Field> propertyFields;
    public record Program(String id, String source) {
        public Program {
            CardDefinition.requireId(id);
            if (source == null || source.length() > 65_536) throw new IllegalArgumentException("Invalid Lua resource size");
        }
    }

    public BattleContent(Map<String,CardDefinition> cards,Map<String,Program> programs) {
        cards = Map.copyOf(cards);
        programs = Map.copyOf(programs);
        this.cards=cards;this.programs=programs;this.baseHero=findBaseHero(cards);
        Map<String, ProgramData.Field> properties = new java.util.HashMap<>();
        for (var definition : cards.values()) definition.properties().fields().forEach((name, field) -> {
            var previous = properties.put(name, field);
            if (previous != null && previous.type() != field.type()) throw new IllegalArgumentException("Conflicting property declaration: " + name);
        });
        this.propertyFields=Map.copyOf(properties);
        for (var card : cards.entrySet()) {
            if (!card.getKey().equals(card.getValue().id())) throw new IllegalArgumentException("Card ID mismatch");
            // Validate display-only declarations at content load, before any battle can expose the face.
            Battle.face(card.getValue(),card.getValue().cost());
            for (String program : card.getValue().programs().values()) {
                if (!programs.containsKey(program)) throw new IllegalArgumentException("Missing program: " + program);
            }
            for (var listener : card.getValue().listeners().values()) {
                String program = listener.program();
                if (!programs.containsKey(program)) throw new IllegalArgumentException("Missing listener program: " + program);
            }
        }
    }

    public Map<String,CardDefinition> cards(){return cards;}
    public Map<String,Program> programs(){return programs;}
    public String baseHero(){return baseHero;}
    /** Validated once per content generation, shared by every execution in every battle. */
    public Map<String,ProgramData.Field> propertyFields(){return propertyFields;}
    @Override public boolean equals(Object value){return value instanceof BattleContent other&&cards.equals(other.cards)&&programs.equals(other.programs);}
    @Override public int hashCode(){return java.util.Objects.hash(cards,programs);}
    @Override public String toString(){return "BattleContent[cards="+cards+", programs="+programs+"]";}

    public CardDefinition card(String id) {
        CardDefinition definition = cards.get(id);
        if (definition == null) throw new IllegalArgumentException("Unknown card: " + id);
        return definition;
    }

    /** Explicit content role; playable replacement heroes never become starting heroes by ID order. */
    private static String findBaseHero(Map<String,CardDefinition> cards) {
        String result = null;
        for (var card : cards.values()) {
            if (!Boolean.TRUE.equals(card.data().get("tobattle:base_hero"))) continue;
            if (card.type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Base hero must be a hero: " + card.id());
            if (result != null) throw new IllegalArgumentException("Multiple base heroes: " + result + ", " + card.id());
            result = card.id();
        }
        return result;
    }
}
