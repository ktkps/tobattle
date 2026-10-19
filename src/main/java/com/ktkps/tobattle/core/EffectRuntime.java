package com.ktkps.tobattle.core;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Interpreter port. Only the authoritative host can mutate battle state. */
@FunctionalInterface
public interface EffectRuntime {
    record Context(UUID battle, UUID actor, UUID activePlayer, long hero, long source, Long sacrificedCard, Long target,
                   String trigger, Map<String, Integer> resources, List<Battle.CardView> objects,
                   BattleSignal event, Battle.CardView sourceAtTrigger) {
        public Context { resources = Map.copyOf(resources); objects = List.copyOf(objects); }
    }
    enum Resource { ENERGY, MAXIMUM_ENERGY, ENERGY_CAP, CREATURE_LIMIT, HAND_LIMIT, TOKEN }
    enum Operation { ADD, SET }
    enum Property { ATTACK, HEALTH, MAXIMUM_HEALTH, DURABILITY, ATTACK_ALLOWED, ENTRY_ATTACK_ALLOWED, TARGET_PRIORITY }
    enum Duration { PERMANENT, TURN_END }
    record Continuous(String key, long target, Property property, Operation operation, int value) {}
    record Hit(long target, int amount) {}
    record HealthResult(long target, int amount, int before, int after) {}
    record DrawResult(List<Long> received, List<Long> overflow) {
        public DrawResult { received = List.copyOf(received); overflow = List.copyOf(overflow); }
    }
    /** Shared by the whole root command, including nested death hooks. */
    final class Work {
        private int steps;
        private int depth;
        private int luaDepth;
        public void step() { if (++steps > 100_000) throw new IllegalStateException("Root execution budget exhausted"); }
        public void enter() { step(); if (++depth > 32) throw new IllegalStateException("Effect nesting exhausted"); }
        public void leave() { depth--; }
        public void enterLua() { step(); if (++luaDepth > 128) throw new IllegalStateException("Lua call depth exhausted"); }
        public void leaveLua() { luaDepth--; }
    }
    interface Host {
        int change(Resource resource, String token, Operation operation, int value);
        DrawResult draw(int count);
        List<HealthResult> damage(List<Hit> targets);
        HealthResult heal(long target, int amount);
        void burn(long target);
        void changeCard(long target, Property property, Operation operation, int value);
        void modifyCard(long target, Property property, Operation operation, int value, Duration duration);
        long summon(String definition);
        boolean finished();
    }
    void execute(BattleContent.Program program, Context context, Host host, Work work);
    /** Read-only pre-play query. No host operations and no effect continuation can be executed here. */
    default List<Long> targets(BattleContent.Program program, Context context, Work work) {
        throw new UnsupportedOperationException("This interpreter does not support target queries");
    }
    default List<Continuous> continuous(BattleContent.Program program, Context context, Work work) {
        throw new UnsupportedOperationException("This interpreter does not support continuous queries");
    }
}
