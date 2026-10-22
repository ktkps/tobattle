package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Battle-owned program state and continuations. No interpreter implementation types cross this boundary. */
final class BattlePrograms {
    @FunctionalInterface interface Completion { void complete(BattleExecution execution, EffectRuntime.Outcome outcome, Map<String, Object> result); }
    @FunctionalInterface interface Task { void run(BattleExecution execution); }
    record Scheduled(long parent, long reactionBoundary, BattleChange.Trace trace, Task task) {}
    record Key(long source, long form, String program, String binding) {
        Key(long source, long form, String program) { this(source, form, program, ""); }
    }
    record Instance(long id, ProgramData.Schema schema, long revision, Map<String, Object> values, Map<String, Object> outside) {}
    record Frame(long id, long parent, long program, long source, UUID actor, String resource,
                 String trigger, Long sacrificed, Long target, BattleSignal event, Battle.CardView lastKnown,
                 String handler, long registration, long form, Map<String, Object> parameters, EffectRuntime.Fiber fiber, List<Long> targets, Completion completion) {
        Frame { targets = List.copyOf(targets); }
        Frame(long id, long parent, long program, long source, UUID actor, String resource, String trigger, Long sacrificed, Long target, BattleSignal event, Battle.CardView lastKnown, String handler, long registration, long form, Map<String, Object> parameters, EffectRuntime.Fiber fiber) {
            this(id, parent, program, source, actor, resource, trigger, sacrificed, target, event, lastKnown, handler, registration, form, parameters, fiber, target == null ? List.of() : List.of(target), null);
        }
    }
    record Waiting(UUID token, long execution, UUID actor, String reason, Battle.Stage previousStage, BattleChoices.Pending choice) {
        Waiting(UUID token, long execution, UUID actor, String reason, Battle.Stage previousStage) { this(token, execution, actor, reason, previousStage, null); }
    }
    final Map<Key, Instance> instances = new LinkedHashMap<>();
    final Map<Long, Frame> frames = new LinkedHashMap<>();
    final java.util.Set<Long> cancelled = new java.util.LinkedHashSet<>();
    final List<Scheduled> tasks = new ArrayList<>();
    BattleChange.Trace trace;
    Waiting waiting;
    EffectRuntime.Work work;
    long nextInstance, nextExecution, root, action, boundary;
    BattlePrograms copy() {
        BattlePrograms copy = new BattlePrograms();
        copy.cancelled.addAll(cancelled); copy.instances.putAll(instances); copy.frames.putAll(frames); copy.tasks.addAll(tasks);
        copy.waiting = waiting; copy.work = work; copy.nextInstance = nextInstance;
        copy.nextExecution = nextExecution; copy.root = root; copy.action = action;
        copy.boundary = boundary; copy.trace = trace;
        return copy;
    }
    void schedule(long parent, Task... next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending task limit exceeded");
        tasks.addAll(0, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, -1, trace, task)).toList());
    }
    void reactions(long parent, Task[] next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending reaction limit exceeded");
        int after = 0;
        for (int index = 0; index < tasks.size(); index++) if (tasks.get(index).reactionBoundary() == boundary) after = index + 1;
        tasks.addAll(after, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, boundary, trace, task)).toList());
    }
    void afterReactions(long parent, Task... next) {
        if (tasks.size() + next.length > 4096) throw new IllegalStateException("Pending task limit exceeded");
        int after = 0;
        for (int index = 0; index < tasks.size(); index++) if (tasks.get(index).reactionBoundary() == boundary) after = index + 1;
        tasks.addAll(after, java.util.Arrays.stream(next).map(task -> new Scheduled(parent, -1, trace, task)).toList());
    }
    Instance instance(long source, long form, BattleContent.Program program, EffectRuntime runtime, EffectRuntime.Work work) {
        return instance(source, form, program, runtime, work, "");
    }
    Instance instance(long source, long form, BattleContent.Program program, EffectRuntime runtime, EffectRuntime.Work work, String binding) {
        Key key = new Key(source, form, program.id(), binding);
        Instance instance = instances.get(key);
        if (instance == null) {
            if (instances.size() >= 1024) throw new IllegalStateException("Program instance limit exceeded");
            var schema = runtime.schema(program, work);
            instance = new Instance(++nextInstance, schema, 0, schema.initial(), schema.initial());
            budget(weight(instance));
            instances.put(key, instance);
        }
        return instance;
    }
    Map<String, Object> read(long source, long form, BattleContent.Program resource, EffectRuntime runtime, EffectRuntime.Work work) {
        var existing = instances.get(new Key(source, form, resource.id()));
        return existing == null ? runtime.schema(resource, work).initial() : existing.values();
    }
    Instance instance(long id) {
        return instances.values().stream().filter(instance -> instance.id() == id).findFirst().orElseThrow();
    }
    void write(long id, long revision, Map<String, Object> patch, List<String> clear, boolean onBoard) {
        var entry = instances.entrySet().stream().filter(item -> item.getValue().id() == id).findFirst().orElseThrow();
        Instance old = entry.getValue();
        if (old.revision() != revision) throw new IllegalArgumentException("Stale program state revision");
        var values = old.schema().update(old.values(), patch, clear);
        var outside = onBoard ? old.outside() : values;
        budget(ProgramData.weight(values) + ProgramData.weight(outside) - weight(old));
        entry.setValue(new Instance(id, old.schema(), Math.incrementExact(revision), values, outside));
    }
    record Reserved(Map<String, Object> values, boolean onBoard, long changes) {}
    void commit(Map<Long, Reserved> reserved) {
        int delta = 0;
        for (var entry : reserved.entrySet()) {
            var old = instance(entry.getKey()); var next = entry.getValue();
            Math.addExact(old.revision(), next.changes());
            delta = Math.addExact(delta, ProgramData.weight(next.values()) + ProgramData.weight(next.onBoard() ? old.outside() : next.values()) - weight(old));
        }
        budget(delta);
        instances.replaceAll((key, old) -> {
            var next = reserved.get(old.id());
            return next == null ? old : new Instance(old.id(), old.schema(), old.revision() + next.changes(), next.values(), next.onBoard() ? old.outside() : next.values());
        });
    }
    void returned(long source, long form) {
        instances.replaceAll((key, old) -> {
            if (key.source() != source || key.form() != form) return old;
            Map<String, Object> next = new LinkedHashMap<>(old.outside());
            old.schema().fields().forEach((name, field) -> {
                if (field.retainOnReturn()) { if (old.values().containsKey(name)) next.put(name, old.values().get(name)); else next.remove(name); }
            });
            var values = ProgramData.record(next); budget(2 * ProgramData.weight(values) - weight(old)); return new Instance(old.id(), old.schema(), Math.incrementExact(old.revision()), values, values);
        });
    }
    Map<Long, Long> copyInstances(long source, long form, long target, boolean onBoard) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (var entry : List.copyOf(instances.entrySet())) {
            if (entry.getKey().source() != source || entry.getKey().form() != form) continue;
            if (instances.size() >= 1024) throw new IllegalStateException("Program instance limit exceeded");
            var old = entry.getValue(); long id = ++nextInstance;
            var outside = onBoard ? old.outside() : old.values(); budget(ProgramData.weight(old.values()) + ProgramData.weight(outside));
            instances.put(new Key(target, 0, entry.getKey().program(), entry.getKey().binding()), new Instance(id, old.schema(), old.revision(), old.values(), outside));
            ids.put(old.id(), id);
        }
        return Map.copyOf(ids);
    }
    void remapCopied(java.util.Set<Long> programs, java.util.function.UnaryOperator<ProgramData.Reference> references) {
        instances.replaceAll((key, old) -> {
            if (!programs.contains(old.id())) return old;
            @SuppressWarnings("unchecked") var values = (Map<String, Object>) ProgramData.remap(old.values(), references);
            @SuppressWarnings("unchecked") var outside = (Map<String, Object>) ProgramData.remap(old.outside(), references);
            budget(ProgramData.weight(values) + ProgramData.weight(outside) - weight(old));
            return new Instance(old.id(), old.schema(), old.revision(), values, outside);
        });
    }
    private static int weight(Instance instance) { return ProgramData.weight(instance.values()) + ProgramData.weight(instance.outside()); }
    private void budget(int extra) {
        int weight = instances.values().stream().mapToInt(BattlePrograms::weight).sum();
        if ((long) weight + extra > 1_048_576) throw new IllegalStateException("Battle program state size exceeded");
    }
    void clear() {
        // close() only releases interpreter objects; it never runs author code.
        for (Frame frame : frames.values()) frame.fiber().close();
        frames.clear(); tasks.clear(); instances.clear(); cancelled.clear(); waiting = null;
    }
}
