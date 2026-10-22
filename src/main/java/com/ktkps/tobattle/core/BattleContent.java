package com.ktkps.tobattle.core;

import java.util.Map;

/** A battle pins one content snapshot; a resource reload only affects subsequent battles. */
public record BattleContent(Map<String, CardDefinition> cards, Map<String, Program> programs) {
    public record Program(String id, String source) {
        public Program {
            CardDefinition.requireId(id);
            if (source == null || source.length() > 65_536) throw new IllegalArgumentException("Invalid Lua resource size");
        }
    }

    public BattleContent {
        cards = Map.copyOf(cards);
        programs = Map.copyOf(programs);
        Map<String, ProgramData.Field> properties = new java.util.HashMap<>();
        for (var definition : cards.values()) definition.properties().fields().forEach((name, field) -> {
            var previous = properties.putIfAbsent(name, field);
            if (previous != null && previous.type() != field.type()) throw new IllegalArgumentException("Conflicting property declaration: " + name);
        });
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

    public CardDefinition card(String id) {
        CardDefinition definition = cards.get(id);
        if (definition == null) throw new IllegalArgumentException("Unknown card: " + id);
        return definition;
    }
}
