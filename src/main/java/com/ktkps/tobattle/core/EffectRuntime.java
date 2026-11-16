package com.ktkps.tobattle.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.function.Consumer;

/** Interpreter port. Only the authoritative host can mutate battle state. */
public interface EffectRuntime {
    /** Author API version; independent of JSON layout, installed pack and network versions. */
    int API_VERSION = 4;
    record Invocation(long root, long action, long execution, long parent, long program, long stateRevision,
                      Map<String, Object> state, String handler, long registration, List<Long> targets) {
        public Invocation(long root, long action, long execution, long parent, long program, long stateRevision, Map<String, Object> state, String handler, long registration) { this(root, action, execution, parent, program, stateRevision, state, handler, registration, List.of()); }
        public Invocation { state = ProgramData.record(state); targets = List.copyOf(targets); }
    }
    record Context(UUID battle, UUID actor, UUID activePlayer, long hero, long source, Long sacrificedCard, Long target,
                   String trigger, Map<String, Integer> resources, List<Battle.CardView> objects,
                   BattleSignal event, Battle.CardView sourceAtTrigger, Invocation invocation, Map<String, Object> parameters,
                   long turn, Battle.Stage stage, UUID opponent, Map<Long, Map<String, Object>> attributes, Map<String, Object> programState, Map<String,Double> participantAttributes) {
        public Context { resources = Map.copyOf(resources); objects = List.copyOf(objects); parameters = ProgramData.record(parameters); attributes = Map.copyOf(attributes); programState = ProgramData.record(programState); participantAttributes=Map.copyOf(participantAttributes); }
    }
    enum Resource { ENERGY, MAXIMUM_ENERGY, ENERGY_CAP, CREATURE_LIMIT, HAND_LIMIT, TOKEN, ITEM_LIMIT }
    enum Operation { ADD, SET, GRANT, DENY, DIVIDE_CEILING }
    record Property(String name) {
        public static final Property ARMOR=new Property("ARMOR"), ATTACK = new Property("ATTACK"), HEALTH = new Property("HEALTH"), MAXIMUM_HEALTH = new Property("MAXIMUM_HEALTH"), MINIMUM_HEALTH = new Property("MINIMUM_HEALTH"),
                DURABILITY = new Property("DURABILITY"), ATTACK_ALLOWED = new Property("ATTACK_ALLOWED"), ENTRY_ATTACK_ALLOWED = new Property("ENTRY_ATTACK_ALLOWED"),
                TARGET_PRIORITY = new Property("TARGET_PRIORITY"), COST = new Property("COST"), ATTACK_COUNT = new Property("ATTACK_COUNT"), CLEANUP_ALLOWED = new Property("CLEANUP_ALLOWED"),
                RECEIVES_RETALIATION = new Property("RECEIVES_RETALIATION"), RETALIATION_ALLOWED=new Property("RETALIATION_ALLOWED"), SACRIFICE_ALLOWED=new Property("SACRIFICE_ALLOWED"), DEPARTURE = new Property("DEPARTURE");
        public Property { if(name.startsWith("tag/"))CardDefinition.requireId(name.substring(4));else if (name.contains(":")) CardDefinition.requireId(name); else if (!Set.of("ARMOR", "ATTACK", "HEALTH", "MAXIMUM_HEALTH", "MINIMUM_HEALTH", "DURABILITY", "ATTACK_ALLOWED", "ENTRY_ATTACK_ALLOWED", "TARGET_PRIORITY", "COST", "RECEIVES_RETALIATION", "RETALIATION_ALLOWED", "SACRIFICE_ALLOWED", "DEPARTURE", "ATTACK_COUNT", "CLEANUP_ALLOWED").contains(name)) throw new IllegalArgumentException("Unknown property: " + name); }
        public static Property parse(String name) { return name.contains(":") ? new Property(name) : switch (name.toLowerCase(java.util.Locale.ROOT)) {
            case "attack_count" -> ATTACK_COUNT; case "cleanup_allowed" -> CLEANUP_ALLOWED;case "retaliation_allowed" -> RETALIATION_ALLOWED; case "sacrifice_allowed" -> SACRIFICE_ALLOWED;
            case "armor" -> ARMOR;case "attack" -> ATTACK; case "health" -> HEALTH; case "maximum_health" -> MAXIMUM_HEALTH; case "minimum_health" -> MINIMUM_HEALTH; case "durability" -> DURABILITY;
            case "attack_allowed" -> ATTACK_ALLOWED; case "entry_attack_allowed" -> ENTRY_ATTACK_ALLOWED; case "target_priority" -> TARGET_PRIORITY; case "cost" -> COST; case "receives_retaliation" -> RECEIVES_RETALIATION; case "departure" -> DEPARTURE;
            default -> throw new IllegalArgumentException("Unknown property: " + name);
        }; }
        public boolean tag(){return name.startsWith("tag/");}
        public boolean custom() { return name.contains(":") && !tag(); }
        public String key() { return name.toLowerCase(java.util.Locale.ROOT); }
    }
    enum Duration { PERMANENT, TURN_END, BOUNDARY, SOURCE, CONTROLLER_TURN_END }
    enum Edge { TURN_START, TURN_END }
    record Term(Duration kind, Edge edge, UUID participant, int count, Set<Battle.Zone> sourceZones) {
        public Term {
            java.util.Objects.requireNonNull(kind); sourceZones = Set.copyOf(sourceZones);
            if (kind == Duration.BOUNDARY && (edge == null || participant == null || count < 1 || count > 1024)) throw new IllegalArgumentException("Invalid boundary duration");
            if (kind == Duration.SOURCE && sourceZones.isEmpty()) throw new IllegalArgumentException("Source duration needs zones");
        }
        public static Term permanent() { return new Term(Duration.PERMANENT, null, null, 0, Set.of()); }
    }
    record ResourceResult(int value, Outcome outcome) {}
    record ModifierResult(Outcome outcome, long modifier) {}
    enum Outcome { APPLIED, SKIPPED, REFUSED, WAITING, STOPPED, FAILED }
    enum Lifetime { SOURCE, PROGRAM, EXECUTION }
    List<String> TRANSFORM_PHASES = List.of("action_outgoing", "action_replace", "action_incoming");
    static void requireSubscriptionEvent(String event) { if (!TRANSFORM_PHASES.contains(event)) BattleSignal.requireKind(event); }
    record Subscription(String key, String event, String handler, String condition, String active,
                        Set<Battle.Zone> zones, boolean once, boolean lastKnown, Lifetime lifetime, String scope, boolean cardBound, boolean retainOnReturn, int priority) {
        public Subscription {
            for (String name : List.of(key, handler, scope)) if (name == null || name.isBlank() || name.length() > 128) throw new IllegalArgumentException("Invalid subscription name");
            if (condition == null || active == null || condition.length() > 128 || active.length() > 128 || lifetime == null) throw new IllegalArgumentException("Invalid subscription condition");
            if (priority < -1000000 || priority > 1000000) throw new IllegalArgumentException("Invalid transform priority");
            requireSubscriptionEvent(event); zones = Set.copyOf(zones);
            if (event.equals(BattleSignal.Kind.BATTLE_FINISHED.key())) throw new IllegalArgumentException("Terminal facts cannot start battle programs");
            if (zones.isEmpty()) throw new IllegalArgumentException("Subscription needs active zones");
        }
    }
    record Continuous(String key, long target, Property property, Operation operation, Object value, Set<Battle.Zone> sourceZones) {
        public Continuous { sourceZones = Set.copyOf(sourceZones); }
    }
    record Intent(long id, long root, long action, long execution, UUID actor, long source,
                  String kind, long target, int amount, String originalKind, long originalTarget, int originalAmount,
                  Map<String, Object> data, Map<String, Object> originalData, List<Long> applied) {
        public Intent { data = ProgramData.record(data); originalData = ProgramData.record(originalData); applied = List.copyOf(applied); }
        public DamageType damageType(){return DamageType.from(data);}
    }
    record Transform(boolean applies, String kind, Long target, Integer amount, boolean stop,
                     Map<String, Object> reserve, List<String> clear, Map<String, Object> data, int absorbed) {
        public Transform { if(absorbed<0)throw new IllegalArgumentException("Negative absorbed damage"); data = ProgramData.record(data); reserve = ProgramData.record(reserve); clear = List.copyOf(clear); }
    }
    record Hit(long target, int amount, long source, Map<String, Object> data, UUID actor) {
        public Hit { data = ProgramData.record(data); }
        public Hit(long target, int amount, long source, Map<String, Object> data) { this(target, amount, source, data, null); }
        public Hit(long target, int amount) { this(target, amount, 0, Map.of()); }
        public Hit(long target, int amount, long source) { this(target, amount, source, Map.of()); }
    }
    record HealthAction(String kind, long target, int amount, long source, Map<String, Object> data, UUID actor) {
        public HealthAction { data = ProgramData.record(data); }
        public HealthAction(String kind, long target, int amount, long source, Map<String, Object> data) { this(kind, target, amount, source, data, null); }
    }
    record HealthResult(long target,int amount,int before,int after,Outcome outcome,String kind,long requestedTarget,int requested) {}
    record DrawResult(List<Long> received, List<Long> overflow) {
        public DrawResult { received = List.copyOf(received); overflow = List.copyOf(overflow); }
    }
    enum Access { VISIBLE, OWN, RULES }
    record CardInfo(Battle.CardView view, UUID owner, boolean created, Map<String, Object> data, Map<String, Object> properties) {
        public CardInfo { data = ProgramData.record(data); properties = ProgramData.record(properties); }
    }
    /** Per-instance printed characteristics, validated before creation is published. */
    record InitialCharacteristics(Integer attack, Integer maximumHealth, Integer durability, Integer cost) {
        public static final InitialCharacteristics DEFAULT = new InitialCharacteristics(null,null,null,null);
        public InitialCharacteristics {
            for (var value : java.util.Arrays.asList(attack,maximumHealth,durability,cost))
                if (value != null && value < 0) throw new IllegalArgumentException("Negative initial characteristic");
        }
        public void validate(CardDefinition definition) {
            if (attack != null && definition.type() != CardDefinition.Type.CREATURE && definition.type() != CardDefinition.Type.ITEM)
                throw new IllegalArgumentException("Initial attack requires a creature or weapon");
            if (maximumHealth != null && definition.type() != CardDefinition.Type.CREATURE && definition.type() != CardDefinition.Type.HERO && definition.type() != CardDefinition.Type.STRUCTURE)
                throw new IllegalArgumentException("Initial health requires a living card");
            if (durability != null && definition.type() != CardDefinition.Type.ITEM) throw new IllegalArgumentException("Initial durability requires a weapon");
        }
        public int attack(CardDefinition definition) { return attack == null ? definition.attack() : attack; }
        public int maximumHealth(CardDefinition definition) { return maximumHealth == null ? definition.maxHealth() : maximumHealth; }
        public int durability(CardDefinition definition) { return durability == null ? definition.durability() : durability; }
        public int cost(CardDefinition definition) { return cost == null ? definition.cost() : cost; }
    }
    record CardResult(Outcome outcome, long card, String reason) {}
    record Choice(UUID participant, String prompt, List<ProgramData.Reference> options, int minimum, int maximum,
                  boolean ordered, boolean cancelable, boolean reveal, int timeoutTicks) {
        public Choice {
            java.util.Objects.requireNonNull(participant); options = List.copyOf(options);
            if (prompt == null || prompt.isBlank() || prompt.length() > 128 || options.size() > 256
                    || minimum < 0 || maximum < minimum || maximum > 256 || timeoutTicks < 0 || timeoutTicks > 72000
                    || new java.util.HashSet<>(options).size() != options.size()) throw new IllegalArgumentException("Invalid choice declaration");
        }
    }
    /** Shared by the whole root command, including nested death hooks. */
    final class Work {
        private int steps;
        private int luaDepth;
        public void step() { if (++steps > 100_000) throw new IllegalStateException("Root execution budget exhausted"); }
        public void enterLua() { step(); if (++luaDepth > 128) throw new IllegalStateException("Lua call depth exhausted"); }
        public void leaveLua() { luaDepth--; }
    }
    interface Host {
        void attack(long attacker, Long target, boolean forced, Consumer<Map<String, Object>> complete);
        void invokeSacrifice(UUID participant, Consumer<Map<String, Object>> complete);
        void callProgram(String program, String handler, Map<String, Object> parameters, List<Long> targets, Consumer<Map<String, Object>> complete);
        void invokeEffect(long source, CardDefinition.Hook hook, Map<String, Object> parameters, List<Long> targets, Consumer<Map<String, Object>> complete);
        ResourceResult pay(Resource resource, String token, int amount);
        boolean reveal(long card);
        void playCard(long card, Set<Battle.Zone> from, boolean free, Consumer<CardResult> complete);
        ResourceResult change(Resource resource, String token, Operation operation, int value, Map<String, Object> data);
        void draw(int count, UUID participant, Battle.Zone from, Long selected, Consumer<DrawResult> complete);
        List<HealthResult> damage(List<Hit> targets);
        List<HealthResult> heal(long target, int amount, Map<String, Object> data);
        List<HealthResult> health(List<HealthAction> actions);
        List<HealthResult> changeDirectHealth(List<HealthAction> changes);
        boolean stopAction(long intent);
        boolean stopExecution(long execution);
        boolean burn(long target);
        ModifierResult changeCard(long target, Property property, Operation operation, Object value, boolean retainOnReturn);
        ModifierResult sleep(long target);
        ModifierResult modifyCard(long target, Property property, Operation operation, Object value, Term duration, boolean retainOnReturn);
        default ModifierResult modifyResource(Resource resource,int amount,boolean followsController,boolean perLevel,Term duration) { throw new UnsupportedOperationException("Capacity grants unavailable"); }
        ModifierResult provideModifiers(String program, Map<String,Object> parameters, Access access, Term duration);
        boolean removeModifier(long modifier);
        List<Map<String, Object>> queryModifiers(long target, Access access);
        long summon(String definition);
        CardResult createCard(String definition, UUID controller, Battle.Zone zone, boolean top, InitialCharacteristics initial);
        CardResult copyCard(long target, UUID controller, Battle.Zone zone, boolean top);
        default boolean copyAppearance(long target, long original, String namePrefix) { throw new UnsupportedOperationException("Appearance copying unavailable"); }
        CardResult moveCard(long target, Battle.Zone zone, boolean top);
        default CardResult restoreCard(long target, int current) {
            throw new UnsupportedOperationException("Pending death restoration unavailable");
        }
        default CardResult configureEffects(long target, Boolean enabled, Boolean modifiersAllowed, boolean clearModifiers, boolean clearBehaviors) {
            throw new UnsupportedOperationException("Effect policy unavailable");
        }
        CardResult returnCard(long target, boolean preserveEffects);
        CardResult discardCard(long target);
        CardResult destroyCard(long target);
        List<CardResult> destroyCards(List<Long> targets, boolean defaultDeparture);
        CardResult controlCard(long target, UUID controller);
        CardResult transformCard(long target, String definition);
        boolean exchangePiles(UUID controller, Battle.Zone first, Battle.Zone second);
        void shuffle(UUID controller, Battle.Zone zone);
        List<CardInfo> queryCards(UUID controller, Set<Battle.Zone> zones, Access access);
        List<CardDefinition> definitions();
        List<ProgramData.Reference> random(List<ProgramData.Reference> choices, int count, boolean replacement);
        default List<Object> randomValues(List<Object> choices,int count,boolean replacement) { throw new UnsupportedOperationException("Random values unavailable"); }
        boolean finished();
        Context readContext();
        Map<String, Object> readState();
        long stateRevision();
        boolean writeState(long revision, Map<String, Object> patch, List<String> clear);
        long subscribe(long target, Subscription subscription, long guard, Map<String, Object> parameters);
        boolean unsubscribe(long registration);
        void endScope(String scope);
        void emitSignal(String name, Map<String, Object> data, boolean bothPlayers);
    }
    /** Opaque interpreter handle. The core owns its lifetime and every call to advance it. */
    interface Fiber extends AutoCloseable {
        Step advance(Host host);
        void resume(Map<String, Object> response);
        @Override void close();
    }
    sealed interface Step permits Done, More, Await {}
    record Done(Map<String, Object> result) implements Step {
        public Done() { this(Map.of()); }
        public Done { result = ProgramData.record(result); }
    }
    record More() implements Step {}
    record Await(String reason, Choice choice) implements Step {
        public Await(String reason) { this(reason, null); }
        public Await { if (reason == null || reason.isBlank() || reason.length() > 128) throw new IllegalArgumentException("Invalid wait reason"); }
    }
    default boolean playable(BattleContent.Program program, Context context, Work work) { throw new UnsupportedOperationException("Pure play check unavailable"); }
    ProgramData.Schema schema(BattleContent.Program program, Work work);
    Fiber start(BattleContent.Program program, Context context, Work work);
    void validateSubscription(BattleContent.Program program, Subscription subscription, Work work);
    boolean condition(BattleContent.Program program, String condition, Context context, Work work);
    Transform transform(BattleContent.Program program, Subscription subscription, Context context, Intent intent, Work work);
    /** Read-only pre-play query. No host operations and no effect continuation can be executed here. */
    default Choice targets(BattleContent.Program program, Context context, Work work) {
        throw new UnsupportedOperationException("This interpreter does not support target queries");
    }
    default List<Continuous> continuous(BattleContent.Program program, Context context, Work work, boolean sourceBound) {
        throw new UnsupportedOperationException("This interpreter does not support continuous queries");
    }
}
