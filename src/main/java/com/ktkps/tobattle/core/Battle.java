package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Authoritative single-threaded state. No Minecraft, transport or presentation dependencies. */
public final class Battle {
    public enum Zone { PLAY_AREA, SACRIFICE_AREA, HAND, DRAW, DISCARD, VOID, ASH }
    public enum Stage { START, ACTIVE, END_LOCK, ATTACKS, END_EFFECTS, CLEANUP, FINISHED }
    public enum Status { APPLIED, REFUSED, FAILED }
    public record Participant(UUID id, String hero, List<String> deck) {
        public Participant { Objects.requireNonNull(id); deck = List.copyOf(deck); }
    }
    public record Event(long sequence, String name, Map<String, String> values) {
        public Event { values = Map.copyOf(values); }
    }
    public record Transition(Status status, String reason, long revision, List<Event> events) {
        public Transition { events = List.copyOf(events); }
    }
    public record Stats(CardDefinition.Type type, int attack, int health, int maximumHealth, int durability) {}
    public record CardView(long id, UUID controller, Zone zone, String visibleDefinition, Stats visibleStats) {}
    public record View(UUID id, long revision, Stage stage, UUID activePlayer, long hero,
                       Map<String, Integer> resources, List<CardView> cards) {
        public View { resources = Map.copyOf(resources); cards = List.copyOf(cards); }
    }

    private static final class Card {
        final long id;
        final UUID owner;
        final String definition;
        final CardDefinition.Type type;
        int attack;
        int health;
        int maximumHealth;
        int durability;
        Zone zone;
        Card(long id, UUID owner, CardDefinition definition, Zone zone) {
            this.id = id; this.owner = owner; this.definition = definition.id(); this.type = definition.type();
            this.zone = zone; this.attack = definition.attack(); this.health = definition.maxHealth();
            this.maximumHealth = definition.maxHealth(); this.durability = definition.durability();
        }
        private Card(Card original) {
            id = original.id; owner = original.owner; definition = original.definition; type = original.type;
            zone = original.zone; attack = original.attack; health = original.health;
            maximumHealth = original.maximumHealth; durability = original.durability;
        }
        Card copy() { return new Card(this); }
    }

    private static final class Player {
        long hero;
        int energy = 1;
        int maximum = 1;
        int cap = 9;
        int creatureLimit = 4;
        final Map<String, Integer> tokens = new LinkedHashMap<>();
        Player copy() {
            Player result = new Player();
            result.hero = hero; result.energy = energy; result.maximum = maximum;
            result.cap = cap; result.creatureLimit = creatureLimit; result.tokens.putAll(tokens);
            return result;
        }
        Map<String, Integer> resources() {
            Map<String, Integer> result = new LinkedHashMap<>();
            result.put("energy", energy); result.put("maximum_energy", maximum);
            result.put("energy_cap", cap); result.put("creature_limit", creatureLimit);
            tokens.forEach((key, value) -> result.put("token:" + key, value));
            return result;
        }
    }

    private static final class State {
        final Map<UUID, Player> players = new LinkedHashMap<>();
        final Map<Long, Card> cards = new LinkedHashMap<>();
        Stage stage = Stage.START;
        UUID active;
        long nextCard;
        long revision;
        long sequence;
        State copy() {
            State result = new State();
            players.forEach((id, player) -> result.players.put(id, player.copy()));
            cards.forEach((id, card) -> result.cards.put(id, card.copy()));
            result.stage = stage; result.active = active; result.nextCard = nextCard;
            result.revision = revision; result.sequence = sequence;
            return result;
        }
    }

    private final UUID id = UUID.randomUUID();
    private final Thread owner = Thread.currentThread();
    private final BattleContent content;
    private final EffectRuntime effects;
    private State state = new State();

    public Battle(BattleContent content, EffectRuntime effects, Participant first, Participant second) {
        this.content = Objects.requireNonNull(content);
        this.effects = Objects.requireNonNull(effects);
        if (first.id.equals(second.id)) throw new IllegalArgumentException("Battle needs two distinct participants");
        addParticipant(first);
        addParticipant(second);
        state.active = first.id;
        // Initial six-card hands and resources are prepared. Full start-of-turn processing is stage 2.
        state.stage = Stage.ACTIVE;
    }

    private void addParticipant(Participant participant) {
        CardDefinition hero = content.card(participant.hero);
        if (hero.type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected a hero definition");
        if (participant.deck.size() < 6) throw new IllegalArgumentException("Initial deck needs at least six cards");
        Player player = new Player();
        player.hero = create(state, participant.id, hero.id(), Zone.PLAY_AREA).id;
        state.players.put(participant.id, player);
        int index = 0;
        for (String definition : participant.deck) {
            if (content.card(definition).type() == CardDefinition.Type.HERO) throw new IllegalArgumentException("Hero cannot be in draw pile");
            create(state, participant.id, definition, index++ < 6 ? Zone.HAND : Zone.DRAW);
        }
    }

    /** Player command. A drag is provisional until this command succeeds. */
    public Transition sacrifice(UUID actor, long cardId, long expectedRevision) {
        checkThread();
        if (expectedRevision != state.revision) return refusal("stale_command");
        if (!state.players.containsKey(actor)) return refusal("not_a_participant");
        if (state.stage != Stage.ACTIVE || !actor.equals(state.active)) return refusal("not_active_player");
        Card card = state.cards.get(cardId);
        if (card == null || card.zone != Zone.HAND || !card.owner.equals(actor)) return refusal("card_not_in_own_hand");

        State draft = state.copy();
        List<Event> events = new ArrayList<>();
        Card sacrificed = draft.cards.get(cardId);
        event(draft, events, "sacrifice_accepted", Map.of("actor", actor.toString(), "card", Long.toString(cardId)));
        sacrificed.zone = Zone.SACRIFICE_AREA;
        burn(draft, sacrificed, "SACRIFICE", events);
        Player player = draft.players.get(actor);
        Card hero = draft.cards.get(player.hero);
        String program = content.card(hero.definition).programs().get(CardDefinition.Hook.SACRIFICE);
        try {
            if (program != null) {
                effects.execute(content.programs().get(program),
                        new EffectRuntime.Context(id, actor, hero.id, cardId, player.resources()),
                        (resource, token, operation, value) -> changeResource(draft, actor, resource, token, operation, value, events));
            }
        } catch (RuntimeException failure) {
            // No observers have seen this transaction. Never report a technical failure as a legal refusal.
            return new Transition(Status.FAILED, "effect_failed: " + failure.getMessage(), state.revision, List.of());
        }
        event(draft, events, "sacrifice_finished", Map.of("actor", actor.toString(), "hero", Long.toString(hero.id)));
        return commit(draft, events);
    }

    /** Trusted rule-host operation, not a player request exposed through the command protocol. */
    public Transition replaceHero(UUID participant, String definition) {
        checkThread();
        if (!state.players.containsKey(participant) || state.stage == Stage.FINISHED) return refusal("invalid_participant_or_stage");
        if (content.card(definition).type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Expected hero");
        State draft = state.copy();
        Player player = draft.players.get(participant);
        long previous = player.hero;
        draft.cards.get(previous).zone = Zone.VOID;
        draft.cards.get(previous).health = 0;
        player.hero = create(draft, participant, definition, Zone.PLAY_AREA).id;
        List<Event> events = new ArrayList<>();
        event(draft, events, "hero_replaced", Map.of("participant", participant.toString(),
                "previous", Long.toString(previous), "current", Long.toString(player.hero)));
        return commit(draft, events);
    }

    private int changeResource(State draft, UUID actor, EffectRuntime.Resource resource, String token,
                               EffectRuntime.Operation operation, int value, List<Event> events) {
        Player player = draft.players.get(actor);
        int before = switch (resource) {
            case ENERGY -> player.energy;
            case MAXIMUM_ENERGY -> player.maximum;
            case ENERGY_CAP -> player.cap;
            case CREATURE_LIMIT -> player.creatureLimit;
            case TOKEN -> {
                CardDefinition.requireId(token);
                yield player.tokens.getOrDefault(token, 0);
            }
        };
        int next = operation == EffectRuntime.Operation.ADD ? Math.addExact(before, value) : value;
        if (next < 0) throw new IllegalArgumentException("Resource cannot be negative");
        if (resource == EffectRuntime.Resource.MAXIMUM_ENERGY) next = Math.min(next, player.cap);
        // Reducing the cap below the existing maximum needs a separate agreed resource rule.
        if (resource == EffectRuntime.Resource.ENERGY_CAP && next < player.maximum) throw new IllegalArgumentException("Cap below existing maximum is not supported yet");
        switch (resource) {
            case ENERGY -> player.energy = next;
            case MAXIMUM_ENERGY -> player.maximum = next;
            case ENERGY_CAP -> player.cap = next;
            case CREATURE_LIMIT -> player.creatureLimit = next;
            case TOKEN -> player.tokens.put(token, next);
        }
        if (before != next) event(draft, events, "resource_changed", Map.of("participant", actor.toString(),
                "resource", resource.name(), "token", token == null ? "" : token,
                "before", Integer.toString(before), "after", Integer.toString(next)));
        return next;
    }

    public View view(UUID viewer) {
        checkThread();
        Player player = state.players.get(viewer);
        if (player == null) throw new IllegalArgumentException("Not a participant");
        List<CardView> cards = new ArrayList<>();
        for (Card card : state.cards.values()) {
            if (card.zone == Zone.VOID) continue;
            boolean visible = card.zone == Zone.PLAY_AREA || card.zone == Zone.DISCARD || card.zone == Zone.ASH
                    || card.zone == Zone.HAND && card.owner.equals(viewer);
            cards.add(new CardView(card.id, card.owner, card.zone, visible ? card.definition : null,
                    visible ? new Stats(card.type, card.attack, card.health, card.maximumHealth, card.durability) : null));
        }
        return new View(id, state.revision, state.stage, state.active, player.hero, player.resources(), cards);
    }

    private Card create(State target, UUID player, String definition, Zone zone) {
        Card card = new Card(++target.nextCard, player, content.card(definition), zone);
        target.cards.put(card.id, card);
        return card;
    }

    private Transition commit(State draft, List<Event> events) {
        draft.revision++;
        state = draft;
        return new Transition(Status.APPLIED, "", state.revision, events);
    }

    private Transition refusal(String reason) { return new Transition(Status.REFUSED, reason, state.revision, List.of()); }
    private static void burn(State draft, Card card, String cause, List<Event> events) {
        Zone from = card.zone;
        card.zone = Zone.ASH;
        event(draft, events, "card_burned", Map.of("card", Long.toString(card.id), "from", from.name(), "to", "ASH", "cause", cause));
    }
    private static void event(State target, List<Event> events, String name, Map<String, String> values) {
        events.add(new Event(++target.sequence, name, values));
    }
    private void checkThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Battle accessed outside its server thread");
    }
}
