package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.CardDefinition;
import java.util.*;

/** Server deck construction rules. Rarity is supplied by server content, never by the UI. */
public final class DeckRules {
    public static final int MIN_CARDS = 20, MAX_CARDS = 100;
    public record Card(boolean legendary,boolean collectible,boolean startingHero) {
        public Card(boolean legendary,boolean collectible){this(legendary,collectible,false);}
        public Card(boolean legendary){this(legendary,true,false);}
    }
    public enum Problem { TOO_SMALL, TOO_LARGE, MISSING_STARTING_HERO, TOO_MANY_STARTING_HEROES, UNKNOWN_CARD, NON_COLLECTIBLE, TOO_MANY_COPIES, TOO_MANY_LEGENDARIES }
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
    public String startingHero(List<String> definitions){
        var result=validate(definitions);if(!result.valid())throw new IllegalArgumentException("Invalid deck: "+result.violations());
        return definitions.stream().filter(id->cards.get(id).startingHero()).findFirst().orElseThrow();
    }
    public int stackLimit(String definition){
        var card=cards.get(definition);
        return card==null||card.legendary()?1:4;
    }
    public Result validate(List<String> definitions) {
        List<Violation> errors = new ArrayList<>();
        long heroes=definitions.stream().filter(id->cards.containsKey(id)&&cards.get(id).startingHero()).count();
        if(heroes==0)errors.add(new Violation(Problem.MISSING_STARTING_HERO,""));
        if(heroes>1)errors.add(new Violation(Problem.TOO_MANY_STARTING_HEROES,""));
        if (definitions.size() < MIN_CARDS) errors.add(new Violation(Problem.TOO_SMALL, ""));
        if (definitions.size() > MAX_CARDS) errors.add(new Violation(Problem.TOO_LARGE, ""));
        Map<String, Integer> counts = new LinkedHashMap<>();
        definitions.forEach(id -> counts.merge(id, 1, Integer::sum));
        counts.forEach((id, count) -> {
            Card card = cards.get(id);
            if (card == null) errors.add(new Violation(Problem.UNKNOWN_CARD, id));
            else if (!card.collectible()) errors.add(new Violation(Problem.NON_COLLECTIBLE,id));
            else if(card.startingHero()&&count>1){}
            else if (card.legendary() && count > 1) errors.add(new Violation(Problem.TOO_MANY_LEGENDARIES, id));
            else if (count > 4) errors.add(new Violation(Problem.TOO_MANY_COPIES, id));
        });
        return new Result(errors);
    }
}
