package com.ktkps.tobattle.client.animation;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** A bounded dependency graph on one monotonic clock. Cancellation never runs completion callbacks. */
final class AnimationPlan {
    interface Effect {
        default void enter() {}
        default double duration(double planned) {return planned;}
        default void sample(double progress) {}
        default void finish() {}
        default void cancel() {}
    }
    static final class Node {
        final long id;
        final Set<Long> objects;
        final double seconds, notBefore;
        private List<Node> dependencies;
        private Effect effect;
        private boolean started, finished;
        private double start, end, duration;
        Node(long id, Set<Long> objects, double seconds, List<Node> dependencies, Effect effect, double notBefore) {
            this.id = id; this.objects = Set.copyOf(objects); this.seconds = seconds;
            this.dependencies = List.copyOf(dependencies); this.effect = effect; this.notBefore = notBefore;
        }
    }
    private final List<Node> pending = new ArrayList<>();
    private long nextId;

    Node add(Set<Long> objects, double seconds, List<Node> dependencies, Effect effect) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid animation duration");
        if (pending.size() >= 16384) throw new IllegalStateException("Animation graph capacity exceeded");
        var node = new Node(++nextId, objects, seconds, dependencies, effect, System.nanoTime() / 1e9);
        pending.add(node); return node;
    }
    boolean busy() { return !pending.isEmpty(); }
    boolean active(long object) { return pending.stream().anyMatch(node -> node.started && !node.finished && node.objects.contains(object)); }

    void advance(double now) {
        // Nodes are appended topologically. Parallel nodes share predecessors; each samples its own duration.
        for (Iterator<Node> iterator = pending.iterator(); iterator.hasNext();) {
            Node node = iterator.next();
            if (!node.started) {
                if (node.dependencies.stream().anyMatch(dependency -> !dependency.finished)) continue;
                node.start = node.notBefore;
                for (Node dependency : node.dependencies) node.start = Math.max(node.start, dependency.end);
                node.dependencies = List.of(); node.started = true;
                node.effect.enter();
                node.duration=node.effect.duration(node.seconds);
                if(!Double.isFinite(node.duration)||node.duration<0)throw new IllegalStateException("Invalid effect duration");
                node.end = node.start + node.duration;
            }
            double progress = node.duration == 0 ? 1 : Math.clamp((now - node.start) / node.duration, 0, 1);
            node.effect.sample(progress);
            if (progress < 1) continue;
            node.effect.finish(); node.finished = true; node.effect = null;
            iterator.remove();
        }
    }
    void cancel() {
        // Drop graph references before callbacks: even a failing cancellation cannot retain the old plan.
        var discarded = List.copyOf(pending); pending.clear();
        RuntimeException failure = null;
        for (Node node : discarded) {
            try { if (node.started && node.effect != null) node.effect.cancel(); }
            catch (RuntimeException current) { if (failure == null) failure = current; else failure.addSuppressed(current); }
            finally { node.effect = null; node.dependencies = List.of(); }
        }
        if (failure != null) throw failure;
    }
}
