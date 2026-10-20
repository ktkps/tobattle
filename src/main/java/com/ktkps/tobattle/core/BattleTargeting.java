package com.ktkps.tobattle.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Read-only target queries, visibility checks and revision-bound results. Never executes paid effects. */
final class BattleTargeting {
    private final UUID battle;
    private final BattleContent content;
    private final EffectRuntime runtime;
    private final Set<String> reportedFailures = new HashSet<>();
    private final Map<UUID, Map<Long, Battle.TargetChoice>> cached = new HashMap<>();
    private long revision = -1;

    BattleTargeting(UUID battle, BattleContent content, EffectRuntime runtime) {
        this.battle = battle; this.content = content; this.runtime = runtime;
    }
    Map<Long, Battle.TargetChoice> choices(BattleState state, UUID actor) {
        if (state.stage != Battle.Stage.ACTIVE || !actor.equals(state.active)) return Map.of();
        if (revision != state.revision) { cached.clear(); revision = state.revision; }
        return cached.computeIfAbsent(actor, ignored -> compute(state, actor));
    }
    private Map<Long, Battle.TargetChoice> compute(BattleState state, UUID actor) {
        Map<Long, Battle.TargetChoice> choices = new LinkedHashMap<>();
        var objects = Battle.visibleCards(state, actor);
        var player = state.players.get(actor);
        var work = new EffectRuntime.Work();
        for (var source : state.cards.values()) {
            if (!source.controller.equals(actor) || source.zone != Battle.Zone.HAND) continue;
            String program = source.definition.programs().get(CardDefinition.Hook.PLAY_TARGETS);
            if (program == null) continue;
            try {
                var context = new EffectRuntime.Context(battle, actor, state.active, player.hero, source.id,
                        null, null, "PLAY_TARGETS", player.resources(), objects, null, null, null, source.definition.data(), state.turn, state.stage, state.players.keySet().stream().filter(id -> !id.equals(source.controller)).findFirst().orElseThrow(), Battle.attributes(state, actor, false),
                        state.programs.read(source.id, source.form, content.programs().get(program), runtime, work));
                var candidates = runtime.targets(content.programs().get(program), context, work);
                Set<Long> unique = new HashSet<>();
                for (long id : candidates) {
                    work.step();
                    var target = state.cards.get(id);
                    if (!unique.add(id) || target == null || target.zone != Battle.Zone.PLAY_AREA || !target.faceVisibleTo(actor)) {
                        throw new IllegalArgumentException("Target query must return unique visible board references");
                    }
                }
                choices.put(source.id, new Battle.TargetChoice(candidates, true));
            } catch (RuntimeException failure) {
                if (reportedFailures.add(program)) System.getLogger(BattleTargeting.class.getName()).log(
                        System.Logger.Level.WARNING, "Target query failed in battle " + battle + ": " + program, failure);
                choices.put(source.id, new Battle.TargetChoice(java.util.List.of(), false));
            }
        }
        return Map.copyOf(choices);
    }
}
