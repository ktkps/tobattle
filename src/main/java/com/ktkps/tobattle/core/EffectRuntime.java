package com.ktkps.tobattle.core;

import java.util.Map;
import java.util.UUID;

/** Trusted host port. Resource changes always go through the current kernel transaction. */
@FunctionalInterface
public interface EffectRuntime {
    record Context(UUID battle, UUID actor, long hero, long sacrificedCard, Map<String, Integer> resources) {
        public Context { resources = Map.copyOf(resources); }
    }

    enum Resource { ENERGY, MAXIMUM_ENERGY, ENERGY_CAP, CREATURE_LIMIT, TOKEN }
    enum Operation { ADD, SET }

    interface Resources {
        int change(Resource resource, String token, Operation operation, int value);
    }

    void execute(BattleContent.Program program, Context context, Resources resources);
}
