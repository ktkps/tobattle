package com.ktkps.tobattle.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Interpreter port. Only the authoritative host can mutate battle state. */
public interface EffectRuntime {
    record Invocation(long root, long action, long execution, long parent, long program, long stateRevision,
                      Map<String, Object> state) {
        public Invocation { state = ProgramData.record(state); }
    }
    record Context(UUID battle, UUID actor, UUID activePlayer, long hero, long source, Long sacrificedCard, Long target,
                   String trigger, Map<String, Integer> resources, List<Battle.CardView> objects,
                   BattleSignal event, Battle.CardView sourceAtTrigger, Invocation invocation, Map<String, Object> parameters) {
        public Context { resources = Map.copyOf(resources); objects = List.copyOf(objects); parameters = ProgramData.record(parameters); }
        public Context(UUID battle, UUID actor, UUID activePlayer, long hero, long source, Long sacrificedCard, Long target,
                       String trigger, Map<String, Integer> resources, List<Battle.CardView> objects,
                       BattleSignal event, Battle.CardView sourceAtTrigger) {
            this(battle, actor, activePlayer, hero, source, sacrificedCard, target, trigger, resources, objects, event, sourceAtTrigger, null, Map.of());
        }
    }
    enum Resource { ENERGY, MAXIMUM_ENERGY, ENERGY_CAP, CREATURE_LIMIT, HAND_LIMIT, TOKEN }
    enum Operation { ADD, SET }
    enum Property { ATTACK, HEALTH, MAXIMUM_HEALTH, DURABILITY, ATTACK_ALLOWED, ENTRY_ATTACK_ALLOWED, TARGET_PRIORITY }
    enum Duration { PERMANENT, TURN_END }
    enum Outcome { APPLIED, SKIPPED, REFUSED, WAITING, STOPPED, FAILED }
    record Continuous(String key, long target, Property property, Operation operation, int value) {}
    record Hit(long target, int amount) {}
    record HealthResult(long target, int amount, int before, int after, Outcome outcome) {
        public HealthResult(long target, int amount, int before, int after) { this(target, amount, before, after, Outcome.APPLIED); }
    }
    record DrawResult(List<Long> received, List<Long> overflow) {
        public DrawResult { received = List.copyOf(received); overflow = List.copyOf(overflow); }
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
        int change(Resource resource, String token, Operation operation, int value);
        DrawResult draw(int count);
        List<HealthResult> damage(List<Hit> targets);
        HealthResult heal(long target, int amount);
        boolean burn(long target);
        boolean changeCard(long target, Property property, Operation operation, int value);
        boolean modifyCard(long target, Property property, Operation operation, int value, Duration duration);
        long summon(String definition);
        boolean finished();
        Context readContext();
        Map<String, Object> readState();
        long stateRevision();
        boolean writeState(long revision, Map<String, Object> patch, List<String> clear);
    }
    /** Opaque interpreter handle. The core owns its lifetime and every call to advance it. */
    interface Fiber extends AutoCloseable {
        Step advance(Host host);
        void resume(Map<String, Object> response);
        @Override void close();
    }
    sealed interface Step permits Done, More, Await {}
    record Done() implements Step {}
    record More() implements Step {}
    record Await(String reason) implements Step {
        public Await { if (reason == null || reason.isBlank() || reason.length() > 128) throw new IllegalArgumentException("Invalid wait reason"); }
    }
    ProgramData.Schema schema(BattleContent.Program program, Work work);
    Fiber start(BattleContent.Program program, Context context, Work work);
    /** Read-only pre-play query. No host operations and no effect continuation can be executed here. */
    default List<Long> targets(BattleContent.Program program, Context context, Work work) {
        throw new UnsupportedOperationException("This interpreter does not support target queries");
    }
    default List<Continuous> continuous(BattleContent.Program program, Context context, Work work) {
        throw new UnsupportedOperationException("This interpreter does not support continuous queries");
    }
}
