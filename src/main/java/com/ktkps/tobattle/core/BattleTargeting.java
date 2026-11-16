package com.ktkps.tobattle.core;

/** Pure pre-payment queries; options stay on the server until a pending choice is projected. */
final class BattleTargeting {
    static boolean playable(BattleExecution e, BattleState.Card card) {
        String resource = card.definition.programs().get(CardDefinition.Hook.PLAY_CHECK);
        if (resource == null || !card.effectsEnabled) return true;
        return e.runtime.playable(e.content.programs().get(resource), context(e, card, card.definition, card.form, card.controller, resource, "PLAY_CHECK"), e.work);
    }
    static EffectRuntime.Choice query(BattleExecution e, BattleState.Card card) {
        return query(e, card, card.definition, card.form, card.controller);
    }
    static EffectRuntime.Choice query(BattleExecution e, BattleState.Card card, CardDefinition definition, long form, java.util.UUID actor) {
        String resource = definition.programs().get(CardDefinition.Hook.PLAY_TARGETS);
        if (resource == null || !card.effectsEnabled) return null;
        var context = context(e, card, definition, form, actor, resource, "PLAY_TARGETS");
        var choice = e.runtime.targets(e.content.programs().get(resource), context, e.work);
        if (!choice.participant().equals(actor)) throw new IllegalArgumentException("Pre-play choice belongs to the controller");
        return choice;
    }
    private static EffectRuntime.Context context(BattleExecution e, BattleState.Card card, CardDefinition definition, long form, java.util.UUID actor, String resource, String trigger) {
        var player = e.state.players.get(actor);
        return new EffectRuntime.Context(e.id, actor, e.state.active, player.hero, card.id, null, null,
                trigger, player.resources(), Battle.visibleCards(e.state, actor), null, null, null,
                definition.data(), e.state.turn, e.state.rulesStage(), e.opponent(actor), Battle.attributes(e.state, actor, EffectRuntime.Access.VISIBLE),
                e.state.programs.read(card.id, form, e.content.programs().get(resource), e.runtime, e.work),player.attributes);
    }

}
