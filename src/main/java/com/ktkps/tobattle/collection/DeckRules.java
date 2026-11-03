package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.CardDefinition;
import java.util.*;

/** Server deck construction rules. Rarity is supplied by server content, never by the UI. */
public final class DeckRules {
    public static final int MIN_CARDS = 20, MAX_CARDS = 100;
    public record Card(boolean legendary,boolean collectible) {
        public Card(boolean legendary){this(legendary,true);}
    }
    public enum Problem { TOO_SMALL, TOO_LARGE, UNKNOWN_CARD, NON_COLLECTIBLE, TOO_MANY_COPIES, TOO_MANY_LEGENDARIES }
    public record Violation(Problem problem, String definition) {}
    public record Result(List<Violation> violations) {
        public Result { violations = List.copyOf(violations); }
        public boolean valid() { return violations.isEmpty(); }
    }
    private final Map<String, Card> cards;
    public DeckRules(Map<String, Card> cards) {
        cards.keySet().forEach(CardDefinition::requireId);
        this.cards = Map.copyOf(cards);
    }
    public Result validate(List<String> definitions) {
        List<Violation> errors = new ArrayList<>();
        if (definitions.size() < MIN_CARDS) errors.add(new Violation(Problem.TOO_SMALL, ""));
        if (definitions.size() > MAX_CARDS) errors.add(new Violation(Problem.TOO_LARGE, ""));
        Map<String, Integer> counts = new LinkedHashMap<>();
        definitions.forEach(id -> counts.merge(id, 1, Integer::sum));
        counts.forEach((id, count) -> {
            Card card = cards.get(id);
            if (card == null) errors.add(new Violation(Problem.UNKNOWN_CARD, id));
            else if (!card.collectible()) errors.add(new Violation(Problem.NON_COLLECTIBLE,id));
            else if (card.legendary() && count > 1) errors.add(new Violation(Problem.TOO_MANY_LEGENDARIES, id));
            else if (count > 4) errors.add(new Violation(Problem.TOO_MANY_COPIES, id));
        });
        return new Result(errors);
    }
}
