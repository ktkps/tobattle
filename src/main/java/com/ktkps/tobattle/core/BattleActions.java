package com.ktkps.tobattle.core;

import java.util.*;
import static com.ktkps.tobattle.core.EffectRuntime.*;

/** Intent planning and reservations. No health, resources or author state are written while a group is planned. */
final class BattleActions {
    record Pending(Intent intent, boolean stopped) {}
    record Resolution(Intent intent, Outcome outcome, int absorbed) { Resolution(Intent intent,Outcome outcome){this(intent,outcome,0);} }
    static final class State {
        long sequence;
        final Map<Long, Pending> pending = new LinkedHashMap<>();
        final List<Resolution> history = new ArrayList<>();
        int historyWeight;
        State copy() { var copy = new State(); copy.sequence = sequence; copy.pending.putAll(pending); copy.history.addAll(history); copy.historyWeight = historyWeight; return copy; }
        void clear() { pending.clear(); history.clear(); historyWeight = 0; }
        private static int weight(Resolution result) { return ProgramData.weight(result.intent().data()) + ProgramData.weight(result.intent().originalData()); }
        void remember(Resolution result) {
            history.add(result); historyWeight += weight(result);
            while (history.size() > 256 || historyWeight > 2_097_152) historyWeight -= weight(history.removeFirst());
        }
    }
    private final BattleExecution execution;
    private final BattleState state;
    BattleActions(BattleExecution execution) { this.execution = execution; state = execution.state; }
    Intent seed(String kind, long target, int amount, long source, UUID actor, Map<String, Object> data) {
        execution.work.step(); Map<String, Object> values = new LinkedHashMap<>(data);
        values.putIfAbsent("origin", "effect");
        if(kind.equals("damage")){values.putIfAbsent(DamageType.KEY,DamageType.MAGICAL.key());DamageType.from(values);}
        if (source != 0) {
            var card = execution.card(source); values.put("source_type", card.type().name().toLowerCase(Locale.ROOT)); values.put("source_definition", card.definition.id());
        }
        return new Intent(++state.actions.sequence, state.programs.root, state.programs.action, execution.currentExecution(), actor, source,
                kind, target, amount, kind, target, amount, values, values, List.of());
    }
    long pending(Intent intent) {
        if (state.actions.pending.size() >= 128) throw new IllegalStateException("Pending intent budget exceeded");
        state.actions.pending.put(intent.id(), new Pending(intent, false)); return intent.id();
    }
    boolean stop(long id) {
        var pending = state.actions.pending.get(id);
        if (pending == null || pending.stopped()) return false;
        state.actions.pending.put(id, new Pending(pending.intent(), true)); return true;
    }
    Resolution play(long id) {
        var pending = state.actions.pending.remove(id);
        if (pending == null) throw new IllegalArgumentException("Unknown pending play");
        var transaction = new Transaction();
        var result = pending.stopped() ? new Resolution(pending.intent(), Outcome.STOPPED) : transaction.plan(pending.intent());
        transaction.results.add(result); transaction.commit(); return result;
    }
    final class Transaction {
        private final Map<Long, BattlePrograms.Reserved> reserved = new LinkedHashMap<>();
        private final Set<Long> once = new LinkedHashSet<>();
        final List<Resolution> results = new ArrayList<>();
        Resolution plan(Intent initial) {
            execution.work.step();
            if (!available(initial)) return new Resolution(initial, Outcome.SKIPPED);
            var checkpoint = new LinkedHashMap<>(reserved); var consumed = new LinkedHashSet<>(once);
            var candidates = new LinkedHashMap<String, List<BattleTriggers.Candidate>>();
            for (String phase : TRANSFORM_PHASES) {
                candidates.put(phase, execution.triggers.capture(phase, state.players.keySet()).stream().sorted(Comparator
                        .comparingInt((BattleTriggers.Candidate candidate) -> execution.triggers.registration(candidate.registration()).spec().priority()).reversed()
                        .thenComparingLong(candidate -> execution.triggers.registration(candidate.registration()).activeSince())
                        .thenComparingLong(BattleTriggers.Candidate::registration)).toList());
            }
            Intent current = initial; Set<Long> used = new LinkedHashSet<>(); boolean stopped = false, outgoingNeeded = true; int absorbed=0;
            for (int step = 0; ; step++) {
                if (step > 256) throw new IllegalStateException("Intent replacement cycle budget exceeded");
                if (outgoingNeeded) {
                    var outgoing = phase(current, "action_outgoing", candidates.get("action_outgoing"), used, false);
                    current = outgoing.intent(); stopped = outgoing.outcome() == Outcome.STOPPED;
                    if (stopped) break;
                }
                var replacement = phase(current, "action_replace", candidates.get("action_replace"), used, true);
                boolean replaced = replacement.intent() != current;
                String previousKind = current.kind(); var previousData = current.data(); current = replacement.intent(); stopped = replacement.outcome() == Outcome.STOPPED;
                if (stopped) break;
                if (!available(current)) {
                    reserved.clear(); reserved.putAll(checkpoint); once.clear(); once.addAll(consumed); return new Resolution(current, Outcome.SKIPPED);
                }
                if (replaced) { outgoingNeeded = !current.kind().equals(previousKind) || !current.data().equals(previousData); continue; }
                var incoming = phase(current, "action_incoming", candidates.get("action_incoming"), used, false);
                current = incoming.intent(); absorbed=incoming.absorbed(); stopped = incoming.outcome() == Outcome.STOPPED; break;
            }
            return new Resolution(current, stopped ? Outcome.STOPPED : Outcome.APPLIED, absorbed);
        }
        private Resolution phase(Intent initial, String phase, List<BattleTriggers.Candidate> candidates, Set<Long> used, boolean first) {
            Intent current = initial;int absorbed=0;
            for (var candidate : candidates) {
                execution.work.step(); long id = candidate.registration();
                if (used.contains(id) || once.contains(id)) continue;
                var reg = execution.triggers.eligible(candidate); if (reg == null) continue;
                var program = state.programs.instance(reg.program());
                var held = reserved.get(reg.program()); var values = held == null ? program.values() : held.values();
                var context = execution.transformContext(reg, candidate, values, held == null ? 0 : held.changes());
                Transform result;
                try { result = execution.runtime.transform(execution.content.programs().get(reg.resource()), reg.spec(), context, current, execution.work); }
                catch (RuntimeException failure) { throw new IllegalStateException("Intent=" + current.id() + " phase=" + phase + " registration=" + id + " program=" + reg.resource() + ": " + failure.getMessage(), failure); }
                if (!result.applies()) continue;
                if (used.size() >= 256) throw new IllegalStateException("Intent transformation budget exceeded");
                String kind = result.kind() == null ? current.kind() : result.kind();
                long target = result.target() == null ? current.target() : result.target();
                int amount = result.amount() == null ? current.amount() : result.amount();
                if (!phase.equals("action_replace") && (!kind.equals(current.kind()) || target != current.target())) throw new IllegalArgumentException("Type changes and redirection require action_replace");
                boolean health = Set.of("damage", "heal", "repair").contains(initial.originalKind());
                if (health && !Set.of("damage", "heal", "repair").contains(kind) || !health && !kind.equals(initial.originalKind())) throw new IllegalArgumentException("Incompatible action replacement");
                if (initial.originalKind().equals("play") && amount != 0) throw new IllegalArgumentException("Play intent has no numeric quantity");
                if (!phase.equals("action_replace") && !result.data().isEmpty()) throw new IllegalArgumentException("Category changes require action_replace");
                Map<String, Object> metadata = new LinkedHashMap<>(current.data());
                result.data().forEach((name, value) -> { CardDefinition.requireId(name); metadata.put(name, value); });
                if(target!=current.target()&&!result.data().containsKey("tobattle:side")&&(Objects.equals(metadata.get("origin"),"attack")||Objects.equals(metadata.get("origin"),"retaliation"))){
                    var source=state.cards.get(current.source());var receiver=state.cards.get(target);
                    if(source!=null&&source.pose!=null&&receiver!=null&&receiver.pose!=null)metadata.put("tobattle:side",BoardGeometry.incoming(source.pose,receiver.pose).key());
                }
                if (amount < 0 && !kind.equals("resource")) throw new IllegalArgumentException("Negative action amount");
                if (target != 0) execution.card(target);
                if(result.absorbed()>0){
                    if(!phase.equals("action_incoming")||!current.kind().equals("damage")||result.absorbed()>current.amount()-amount)
                        throw new IllegalArgumentException("Absorption must consume incoming damage");
                    absorbed=Math.addExact(absorbed,result.absorbed());
                }
                if (!result.reserve().isEmpty() || !result.clear().isEmpty()) {
                    var next = program.schema().update(values, result.reserve(), result.clear());
                    reserved.put(reg.program(), new BattlePrograms.Reserved(next, execution.card(reg.source()).zone == Battle.Zone.PLAY_AREA, held == null ? 1 : Math.incrementExact(held.changes())));
                }
                used.add(id); if (reg.spec().once()) once.add(id);
                current = new Intent(current.id(), current.root(), current.action(), current.execution(), current.actor(), current.source(), kind, target, amount,
                        current.originalKind(), current.originalTarget(), current.originalAmount(), metadata, current.originalData(), List.copyOf(used));
                if (result.stop()) return new Resolution(current, Outcome.STOPPED,absorbed);
                if (first) break;
            }
            return new Resolution(current, Outcome.APPLIED,absorbed);
        }
        void commit() {
            state.programs.commit(reserved);
            for (long id : once) { var registration = execution.triggers.registration(id); if (registration != null) execution.triggers.consume(registration); }
            for (var result : results) {
                state.actions.remember(result);
            }
        }
    }
    Transaction transaction() { return new Transaction(); }
    /** Read-only quote of public/entitled outgoing bonuses; never commits reservations or consumes listeners. */
    int quote(String kind, long source, int amount, UUID viewer) {
        var card = execution.card(source);
        var intent = seed(kind, state.players.get(card.controller).hero, amount, source, card.controller, Map.of());
        var candidates = execution.triggers.capture("action_outgoing", state.players.keySet()).stream()
                .filter(candidate -> execution.card(execution.triggers.registration(candidate.registration()).source()).faceVisibleTo(viewer))
                .sorted(Comparator.comparingInt((BattleTriggers.Candidate candidate) -> execution.triggers.registration(candidate.registration()).spec().priority()).reversed()
                        .thenComparingLong(candidate -> execution.triggers.registration(candidate.registration()).activeSince())
                        .thenComparingLong(BattleTriggers.Candidate::registration)).toList();
        return new Transaction().phase(intent, "action_outgoing", candidates, new LinkedHashSet<>(), false).intent().amount();
    }
    private boolean available(Intent intent) {
        if (intent.kind().equals("resource")) {
            var target = execution.card(intent.target());
            return target.zone == Battle.Zone.PLAY_AREA && target.type() == CardDefinition.Type.HERO && target.health > 0 && state.players.get(target.controller).hero == target.id;
        }
        if (!Set.of("damage", "heal", "repair").contains(intent.kind())) return true;
        if(intent.kind().equals("damage"))intent.damageType();
        var card = execution.card(intent.target());
        if(card.zone!=Battle.Zone.PLAY_AREA||!card.alive())return false;
        return switch(intent.kind()){
            case "heal"->card.type()==CardDefinition.Type.CREATURE||card.type()==CardDefinition.Type.HERO;
            case "repair"->card.type()==CardDefinition.Type.ITEM||card.type()==CardDefinition.Type.STRUCTURE;
            default->card.type()!=CardDefinition.Type.SPELL;
        };
    }
}
