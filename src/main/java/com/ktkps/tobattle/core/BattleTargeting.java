package com.ktkps.tobattle.core;

/** Pure pre-payment queries; options stay on the server until a pending choice is projected. */
final class BattleTargeting {
    static EffectRuntime.Choice query(BattleExecution e, BattleState.Card card) {
        return query(e, card, card.definition, card.form, card.controller);
    }
    static EffectRuntime.Choice query(BattleExecution e, BattleState.Card card, CardDefinition definition, long form, java.util.UUID actor) {
        String resource = definition.programs().get(CardDefinition.Hook.PLAY_TARGETS);
        if (resource == null) return null;
        var player = e.state.players.get(actor);
        var context = new EffectRuntime.Context(e.id, actor, e.state.active, player.hero, card.id, null, null,
                "PLAY_TARGETS", player.resources(), Battle.visibleCards(e.state, actor), null, null, null,
                definition.data(), e.state.turn, e.state.stage, e.opponent(actor), Battle.attributes(e.state, actor, false),
                e.state.programs.read(card.id, form, e.content.programs().get(resource), e.runtime, e.work));
        var choice = e.runtime.targets(e.content.programs().get(resource), context, e.work);
        if (!choice.participant().equals(actor)) throw new IllegalArgumentException("Pre-play choice belongs to the controller");
        return choice;
    }
}
