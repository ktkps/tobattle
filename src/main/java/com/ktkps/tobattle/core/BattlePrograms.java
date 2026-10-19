package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Battle-owned program state and continuations. No interpreter implementation types cross this boundary. */
final class BattlePrograms {
    @FunctionalInterface interface Task { void run(BattleExecution execution); }
    record Scheduled(long parent, long reactionBoundary, Task task) {}
    record Key(long source, String program) {}
    record Instance(long id, ProgramData.Schema schema, long revision, Map<String, Object> values) {}
    record Frame(long id, long parent, long program, long source, UUID actor, String resource,
                 String trigger, Long sacrificed, Long target, BattleSignal event, Battle.CardView lastKnown,
                 String handler, long registration, EffectRuntime.Fiber fiber) {}
    record Waiting(UUID token, long execution, UUID actor, String reason, Battle.Stage previousStage) {}
    final Map<Key, Instance> instances = new LinkedHashMap<>();
    final Map<Long, Frame> frames = new LinkedHashMap<>();
    final List<Scheduled> tasks = new ArrayList<>();
    Waiting waiting;
    EffectRuntime.Work work;
    long nextInstance, nextExecution, root, action, boundary;
    BattlePrograms copy() {
        BattlePrograms copy = new BattlePrograms();
        copy.instances.putAll(instances); copy.frames.putAll(frames); copy.tasks.addAll(tasks);
        copy.waiting = waiting; copy.work = work; copy.nextInstance = nextInstance;
        copy.nextExecution = nextExecution; copy.root = root; copy.action = action;
        copy.boundary = boundary;
        return copy;
    }
    void schedule(long parent, Task... next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending task limit exceeded");
        tasks.addAll(0, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, -1, task)).toList());
    }
    void reactions(long parent, Task[] next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending reaction limit exceeded");
        int after = 0;
        for (int index = 0; index < tasks.size(); index++) if (tasks.get(index).reactionBoundary() == boundary) after = index + 1;
        tasks.addAll(after, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, boundary, task)).toList());
    }
    void afterReactions(long parent, Task... next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending task limit exceeded");
        int after = 0;
        for (int index = 0; index < tasks.size(); index++) if (tasks.get(index).reactionBoundary() == boundary) after = index + 1;
        tasks.addAll(after, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, -1, task)).toList());
    }
    Instance instance(long source, BattleContent.Program program, EffectRuntime runtime, EffectRuntime.Work work) {
        Key key = new Key(source, program.id());
        Instance instance = instances.get(key);
        if (instance == null) {
            if (instances.size() >= 1024) throw new IllegalStateException("Program instance limit exceeded");
            var schema = runtime.schema(program, work);
            instance = new Instance(++nextInstance, schema, 0, schema.initial());
            budget(ProgramData.weight(instance.values()));
            instances.put(key, instance);
        }
        return instance;
    }
    Instance instance(long id) {
        return instances.values().stream().filter(instance -> instance.id() == id).findFirst().orElseThrow();
    }
    void write(long id, long revision, Map<String, Object> patch, List<String> clear) {
        var entry = instances.entrySet().stream().filter(item -> item.getValue().id() == id).findFirst().orElseThrow();
        Instance old = entry.getValue();
        if (old.revision() != revision) throw new IllegalArgumentException("Stale program state revision");
        var values = old.schema().update(old.values(), patch, clear);
        budget(ProgramData.weight(values) - ProgramData.weight(old.values()));
        entry.setValue(new Instance(id, old.schema(), Math.incrementExact(revision), values));
    }
    private void budget(int extra) {
        int weight = instances.values().stream().mapToInt(instance -> ProgramData.weight(instance.values())).sum();
        if ((long) weight + extra > 1_048_576) throw new IllegalStateException("Battle program state size exceeded");
    }
    void clear() {
        // close() only releases interpreter objects; it never runs author code.
        for (Frame frame : frames.values()) frame.fiber().close();
        frames.clear(); tasks.clear(); instances.clear(); waiting = null;
    }
}
