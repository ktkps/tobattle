package com.ktkps.tobattle.core;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Membership and explicit within-zone order. Every placement shares hand-overflow admission. */
final class BattleZones {
    private final BattleState state;
    private final EffectRuntime.Work work;
    BattleZones(BattleState state, EffectRuntime.Work work) { this.state = state; this.work = work; }
    static List<BattleState.Card> ordered(BattleState state) {
        return state.cards.values().stream().sorted(Comparator.comparingLong((BattleState.Card card) -> card.order).thenComparingLong(card -> card.id)).toList();
    }
    List<BattleState.Card> cards(UUID controller, Battle.Zone zone) {
        return ordered(state).stream().filter(card -> card.zone == zone && (zone == Battle.Zone.ASH || card.controller.equals(controller))).toList();
    }
    Battle.Zone admit(UUID controller, Battle.Zone requested, long excluding) {
        if (requested == Battle.Zone.HAND && cards(controller, requested).stream().filter(card -> card.id != excluding).count() >= state.players.get(controller).handLimit)
            return Battle.Zone.VOID;
        return requested;
    }
    void place(BattleState.Card card, Battle.Zone zone) {
        if(zone!=Battle.Zone.PLAY_AREA){card.buildingSlot=Battle.BuildingSlot.NONE;card.demolition=false;card.creatureSlot=-1;card.itemSlot=-1;card.equipped=false;}
        card.zone = zone; card.order = Math.incrementExact(state.nextOrder); state.nextOrder = card.order;
    }
    void reorder(List<BattleState.Card> cards) {
        for (var card : cards) { work.step(); card.order = Math.incrementExact(state.nextOrder); state.nextOrder = card.order; }
    }
    void top(BattleState.Card card) {
        var cards = new java.util.ArrayList<>(cards(card.controller, card.zone)); cards.remove(card); cards.addFirst(card); reorder(cards);
    }
}
