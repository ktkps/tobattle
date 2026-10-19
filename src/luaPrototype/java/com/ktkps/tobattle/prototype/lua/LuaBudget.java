package com.ktkps.tobattle.prototype.lua;

import org.luaj.vm2.LuaError;

/** One root operation owns this budget, including fresh query VMs and nested reactions. */
final class LuaBudget {
    private final long limit;
    private long instructions;
    private long hostSteps;

    LuaBudget(long limit) {
        if (limit < 1) throw new IllegalArgumentException("Execution limit must be positive");
        this.limit = limit;
    }

    void instruction() {
        instructions++;
        check();
    }

    void hostStep() {
        hostSteps++;
        check();
    }

    private void check() {
        if (instructions + hostSteps > limit) throw new LuaError("Execution budget exhausted");
    }

    long instructions() { return instructions; }
    long hostSteps() { return hostSteps; }
}
