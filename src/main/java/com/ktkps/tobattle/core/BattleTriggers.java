package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent registrations. All invocation scheduling belongs to BattleExecution's one task queue. */
final class BattleTriggers {
    enum Status { ACTIVE, EXPIRED, CANCELLED, SPENT }
    record Registration(long id, long source, long program, String resource, long execution,
                        EffectRuntime.Subscription spec, Status status, long form, UUID actor, Map<String, Object> parameters, boolean intrinsic, boolean onBoard, long creator, long guard, long activeSince) {
        Registration status(Status value) { return new Registration(id, source, program, resource, execution, spec, value, form, actor, parameters, intrinsic, onBoard, creator, guard, activeSince); }
        Registration activated(long time) { return new Registration(id, source, program, resource, execution, spec, status, form, actor, parameters, intrinsic, onBoard, creator, guard, time); }
    }
    record Candidate(long registration, Battle.CardView source, long order) {}
    record Delivery(BattleSignal event, List<Candidate> candidates) {
        Delivery { candidates = List.copyOf(candidates); }
    }
    static final class State {
        final Map<Long, Registration> registrations = new LinkedHashMap<>();
        final List<BattleSignal> history = new ArrayList<>();
        int historyWeight;
        long nextRegistration, activationSequence;
        State copy() {
            State copy = new State(); copy.registrations.putAll(registrations); copy.history.addAll(history);
            copy.nextRegistration = nextRegistration; copy.activationSequence = activationSequence; copy.historyWeight = historyWeight; return copy;
        }
        void clear() { registrations.clear(); history.clear(); historyWeight = 0; }
    }
    private final BattleState state;
    private final EffectRuntime.Work work;
    BattleTriggers(BattleState state, EffectRuntime.Work work) { this.state = state; this.work = work; }
    long register(long source, long program, String resource, long execution, EffectRuntime.Subscription spec, long form, UUID actor, Map<String, Object> parameters, boolean intrinsic, long creator, long guard) {
        state.triggers.registrations.replaceAll((id, reg) -> { work.step(); return reg.status() == Status.ACTIVE && !guarded(reg) ? reg.status(Status.EXPIRED) : reg; });
        if (spec.lifetime() == EffectRuntime.Lifetime.SOURCE && !spec.zones().contains(state.cards.get(source).zone))
            throw new IllegalArgumentException("Source lifetime needs an active source zone at registration");
        for (Registration old : state.triggers.registrations.values()) {
            work.step();
            if (old.source() == source && old.program() == program && old.creator() == creator && old.guard() == guard && old.spec().key().equals(spec.key()) && old.status() != Status.CANCELLED) {
                if (!old.spec().equals(spec)) throw new IllegalArgumentException("Subscription key already has another declaration");
                return old.id();
            }
        }
        if (state.triggers.nextRegistration >= 16_384 || state.triggers.registrations.values().stream()
                .filter(reg -> reg.status() == Status.ACTIVE).count() >= 4096) throw new IllegalStateException("Subscription budget exceeded");
        capturedBudget(ProgramData.weight(parameters));
        long id = ++state.triggers.nextRegistration;
        state.triggers.registrations.put(id, new Registration(id, source, program, resource, execution, spec, Status.ACTIVE, form, actor, ProgramData.record(parameters), intrinsic, state.cards.get(source).zone == Battle.Zone.PLAY_AREA, creator, guard, spec.zones().contains(state.cards.get(source).zone) ? nextActivation() : 0));
        return id;
    }
    private void capturedBudget(int addedWeight) {
        int weight = addedWeight;
        for (var registration : state.triggers.registrations.values()) { work.step(); weight += ProgramData.weight(registration.parameters()); }
        if (weight > 2_097_152) throw new IllegalStateException("Captured subscription data budget exceeded");
    }
    Registration registration(long id) { return state.triggers.registrations.get(id); }
    boolean cancel(long program, long creator, long registration) {
        Registration reg = state.triggers.registrations.get(registration);
        if (reg == null || reg.program() != program && reg.creator() != creator) return false;
        state.triggers.registrations.put(registration, reg.status(Status.CANCELLED)); return true;
    }
    void endScope(long program, String scope) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.program() == program && reg.spec().scope().equals(scope) ? reg.status(Status.CANCELLED) : reg;
        });
    }
    void endExecution(long execution) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.execution() == execution && reg.spec().lifetime() == EffectRuntime.Lifetime.EXECUTION
                    && reg.status() == Status.ACTIVE ? reg.status(Status.EXPIRED) : reg;
        });
    }
    private long nextActivation() { return state.triggers.activationSequence = Math.incrementExact(state.triggers.activationSequence); }
    void reactivate(long source) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.source() == source && reg.spec().cardBound() && reg.status() == Status.ACTIVE && reg.spec().zones().contains(state.cards.get(source).zone)
                    ? reg.activated(nextActivation()) : reg;
        });
    }
    void leftZone(long source, Battle.Zone destination) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step();
            if (reg.source() != source || reg.status() != Status.ACTIVE) return reg;
            if (!reg.spec().zones().contains(destination)) return reg.spec().lifetime() == EffectRuntime.Lifetime.SOURCE ? reg.status(Status.EXPIRED) : reg.activated(0);
            return reg.activeSince() == 0 ? reg.activated(nextActivation()) : reg;
        });
    }
    List<Candidate> capture(String kind, Set<UUID> audience) {
        EffectRuntime.requireSubscriptionEvent(kind);
        var candidates = state.triggers.registrations.values().stream().filter(reg -> {
            work.step(); var card = state.cards.get(reg.source());
            return reg.status() == Status.ACTIVE && guarded(reg) && reg.spec().event().equals(kind) && card != null
                    && (!reg.spec().cardBound() || reg.form() == card.form)
                    && (!reg.spec().cardBound() || card.effectsEnabled)
                    && (!reg.spec().cardBound() || BattleEquipment.active(card))
                    && audience.contains(reg.spec().cardBound() ? card.controller : reg.actor()) && reg.spec().zones().contains(card.zone);
        }).map(reg -> new Candidate(reg.id(), Battle.cardView(state, state.cards.get(reg.source()), reg.spec().cardBound() ? state.cards.get(reg.source()).controller : reg.actor()), state.cards.get(reg.source()).order)).toList();
        return ordered(kind, candidates);
    }
    List<Candidate> combine(String kind, List<Candidate> before, List<Candidate> after) {
        Map<Long, Candidate> unique = new LinkedHashMap<>();
        before.forEach(candidate -> unique.put(candidate.registration(), candidate));
        after.forEach(candidate -> unique.putIfAbsent(candidate.registration(), candidate));
        return ordered(kind, List.copyOf(unique.values()));
    }
    private List<Candidate> ordered(String kind, List<Candidate> candidates) {
        boolean death = kind.equals(BattleSignal.Kind.CREATURE_DIED.key());
        return candidates.stream().sorted(Comparator
                .comparingInt((Candidate candidate) -> candidate.source().controller().equals(state.active) ? 0 : 1)
                .thenComparingInt(candidate -> zoneOrder(candidate.source().zone()))
                .thenComparingDouble(candidate -> candidate.source().pose() == null ? 0 : candidate.source().pose().x())
                .thenComparingDouble(candidate -> candidate.source().pose() == null ? 0 : (death ? -1 : 1) * candidate.source().pose().y())
                .thenComparingLong(candidate -> candidate.source().zone() == Battle.Zone.PLAY_AREA ? candidate.source().id() : candidate.order()).thenComparingLong(Candidate::registration)).toList();
    }
    private static int zoneOrder(Battle.Zone zone) {
        return switch (zone) { case PLAY_AREA -> 0; case HAND -> 1; case DRAW -> 2; case DISCARD -> 3; case ASH -> 4; default -> 5; };
    }
    private boolean guarded(Registration reg) { return reg.guard() == 0 || state.modifiers.containsKey(reg.guard()) || state.providers.containsKey(reg.guard()) || state.resourceModifiers.containsKey(reg.guard()); }
    Registration eligible(Candidate candidate) {
        Registration reg = state.triggers.registrations.get(candidate.registration());
        if (reg == null || !guarded(reg) || reg.status() == Status.CANCELLED || reg.status() == Status.SPENT) return null;
        var card = state.cards.get(reg.source());
        if (card == null || reg.spec().cardBound() && (reg.form() != card.form || !card.effectsEnabled)) return null;
        boolean live = reg.status() == Status.ACTIVE && reg.spec().zones().contains(card.zone)
                && (!reg.spec().cardBound()||BattleEquipment.active(card))
                && (!reg.spec().cardBound() || card.zone != Battle.Zone.PLAY_AREA || card.type() != CardDefinition.Type.CREATURE && card.type() != CardDefinition.Type.HERO && card.type()!=CardDefinition.Type.STRUCTURE || card.alive());
        // Only explicitly retained source-zone reactions survive departure. Execution end is a hard boundary.
        if (reg.status() == Status.EXPIRED && reg.spec().lifetime() == EffectRuntime.Lifetime.EXECUTION) return null;
        if (!live && !reg.spec().lastKnown()) return null;
        return reg;
    }
    void consume(Registration reg) {
        if (reg.spec().once()) state.triggers.registrations.put(reg.id(), reg.status(Status.SPENT));
    }
    boolean hasDefinition(long source, long program, String key) {
        return state.triggers.registrations.values().stream().anyMatch(reg -> reg.source() == source && reg.program() == program && reg.spec().key().equals(key));
    }
    void clearAttached(long target) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.source() == target && reg.spec().cardBound() && !reg.intrinsic()
                    ? reg.status(Status.CANCELLED) : reg;
        });
    }
    void transformed(long source) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.source() == source && reg.spec().cardBound() ? reg.status(Status.CANCELLED) : reg;
        });
    }
    void returned(long source) {
        state.triggers.registrations.replaceAll((id, reg) -> {
            work.step(); return reg.source() == source && reg.spec().cardBound() && !reg.intrinsic() && reg.onBoard() && !reg.spec().retainOnReturn()
                    ? reg.status(Status.CANCELLED) : reg;
        });
    }
    Map<Long, Long> copyRegistrations(long source, long form, long target, Map<Long, Long> programs, Map<Long, Long> modifiers) {
        Map<String, Registration> latest = new LinkedHashMap<>();
        for (var reg : state.triggers.registrations.values()) {
            work.step(); if (reg.source() == source && reg.form() == form && reg.spec().cardBound() && reg.spec().lifetime() != EffectRuntime.Lifetime.EXECUTION && programs.containsKey(reg.program()))
                latest.put(reg.program() + "/" + reg.creator() + "/" + reg.guard() + "/" + reg.spec().key(), reg);
        }
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (var reg : latest.values()) {
            work.step();
            if (reg.status() == Status.ACTIVE && state.triggers.registrations.values().stream().filter(item -> item.status() == Status.ACTIVE).count() >= 4096) throw new IllegalStateException("Active subscription limit exceeded");
            if (state.triggers.nextRegistration >= 16_384) throw new IllegalStateException("Subscription budget exceeded");
            capturedBudget(ProgramData.weight(reg.parameters()));
            long id = ++state.triggers.nextRegistration; var copy = state.cards.get(target);
            state.triggers.registrations.put(id, new Registration(id, target, programs.get(reg.program()), reg.resource(), 0, reg.spec(), reg.status(),
                    0, copy.controller, reg.parameters(), reg.intrinsic(), copy.zone == Battle.Zone.PLAY_AREA && reg.onBoard(), reg.creator() == source ? target : reg.creator(),
                    reg.guard() == 0 ? 0 : modifiers.getOrDefault(reg.guard(), reg.guard()),
                    reg.status() == Status.ACTIVE && reg.spec().zones().contains(copy.zone) ? nextActivation() : 0)); ids.put(reg.id(), id);
        }
        // Each attachment has its own captured parameters; copies remap their internal links too.
        for (long id : ids.values()) {
            var reg = state.triggers.registrations.get(id);
            @SuppressWarnings("unchecked") var parameters = (Map<String, Object>) ProgramData.remap(reg.parameters(), reference -> {
                if (reference.kind() == ProgramData.Kind.CARD && reference.identity().equals(Long.toString(source))) return new ProgramData.Reference(reference.battle(), reference.kind(), Long.toString(target));
                var mapping = switch (reference.kind()) { case PROGRAM -> programs; case MODIFIER -> modifiers; case REGISTRATION -> ids; default -> Map.<Long, Long>of(); };
                if (!mapping.isEmpty()) { Long mapped = mapping.get(Long.parseLong(reference.identity())); if (mapped != null) return new ProgramData.Reference(reference.battle(), reference.kind(), Long.toString(mapped)); }
                return reference;
            });
            state.triggers.registrations.put(id, new Registration(reg.id(), reg.source(), reg.program(), reg.resource(), reg.execution(), reg.spec(), reg.status(), reg.form(), reg.actor(),
                    ProgramData.record(parameters), reg.intrinsic(), reg.onBoard(), reg.creator(), reg.guard(), reg.activeSince()));
        }
        capturedBudget(0);
        return Map.copyOf(ids);
    }
    void remember(BattleSignal event) {
        state.triggers.history.add(event);
        state.triggers.historyWeight += ProgramData.weight(event.values());
        while (state.triggers.history.size() > 256 || state.triggers.historyWeight > 2_097_152)
            state.triggers.historyWeight -= ProgramData.weight(state.triggers.history.removeFirst().values());
    }
}
