package com.ktkps.tobattle.core;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Root-command FIFO of captured reactions. Triggering does not depend on the source surviving resolution. */
final class BattleTriggers {
    record Listener(Battle.CardView source, Map<BattleSignal.Kind, String> programs) {}
    record Invocation(Battle.CardView source, String program, BattleSignal event) {}
    private final BattleState state;
    private final EffectRuntime.Work work;
    private final Comparator<BattleState.Card> order;
    private final BooleanSupplier finished;
    private final Consumer<Invocation> execute;
    private final ArrayDeque<Invocation> queue = new ArrayDeque<>();
    private int batches;
    private boolean draining;

    BattleTriggers(BattleState state, EffectRuntime.Work work, Comparator<BattleState.Card> order,
                   BooleanSupplier finished, Consumer<Invocation> execute) {
        this.state = state; this.work = work; this.order = order; this.finished = finished; this.execute = execute;
    }
    List<Listener> capture() {
        return state.cards.values().stream().filter(card -> card.zone == Battle.Zone.PLAY_AREA && !card.definition.listeners().isEmpty())
                .sorted(order).map(card -> {
                    work.step();
                    return new Listener(Battle.cardView(state, card, card.owner), card.definition.listeners());
                }).toList();
    }
    void emit(BattleSignal event, List<Listener> listeners) {
        for (Listener listener : listeners) {
            work.step(); String program = listener.programs().get(event.kind());
            if (program != null) queue.addLast(new Invocation(listener.source(), program, event));
        }
    }
    void batch(Runnable action) {
        batches++;
        boolean completed = false;
        try { action.run(); completed = true; }
        finally { batches--; if (!completed) queue.clear(); }
        drain();
    }
    private void drain() {
        if (batches != 0 || draining) return;
        draining = true;
        try {
            // The execution scheduler prepends children; install this batch in reverse to retain FIFO order.
            var pending = new java.util.ArrayList<Invocation>();
            while (!queue.isEmpty()) { work.step(); pending.add(queue.removeFirst()); }
            for (int index = pending.size() - 1; index >= 0 && !finished.getAsBoolean(); index--) execute.accept(pending.get(index));
        } catch (RuntimeException failure) { queue.clear(); throw failure; }
        finally { draining = false; if (finished.getAsBoolean()) queue.clear(); }
    }
    void clear() { queue.clear(); }
}
