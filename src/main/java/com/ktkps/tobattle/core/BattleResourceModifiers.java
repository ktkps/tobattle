package com.ktkps.tobattle.core;

import java.util.*;
import static com.ktkps.tobattle.core.EffectRuntime.*;

/** Ledger of additive capacity grants; base resources and derived public limits have distinct ownership. */
final class BattleResourceModifiers {
    record Grant(long id,long source,long form,UUID recipient,Resource resource,int amount,boolean followsController,
                 boolean perLevel,Set<Battle.Zone> zones,BattleModifiers.Expiry expiry) {
        Grant { zones=Set.copyOf(zones); }
    }
    private final BattleExecution e;
    BattleResourceModifiers(BattleExecution execution){e=execution;}
    ModifierResult add(long source,Resource resource,int amount,UUID recipient,boolean followsController,boolean perLevel,Term term){
        if(resource!=Resource.CREATURE_LIMIT&&resource!=Resource.HAND_LIMIT&&resource!=Resource.ITEM_LIMIT)throw new IllegalArgumentException("Resource modifiers require a capacity resource");
        if(amount<0)throw new IllegalArgumentException("Capacity grants require nonnegative values");
        var card=e.card(source);var expiry=e.modifiers.expiry(term);
        if(term.kind()==Duration.TURN_END&&expiry==null)return new ModifierResult(Outcome.SKIPPED,0);
        if(!e.state.players.containsKey(recipient))throw new IllegalArgumentException("Unknown grant recipient");
        var zones=term.kind()==Duration.SOURCE?term.sourceZones():Set.<Battle.Zone>of();
        if(!zones.isEmpty()&&(!zones.contains(card.zone)||!card.alive()))return new ModifierResult(Outcome.SKIPPED,0);
        if(e.state.resourceModifiers.size()>=256)throw new IllegalStateException("Capacity grant limit exceeded");
        long id=e.state.modifierSequence=Math.incrementExact(e.state.modifierSequence);
        e.state.resourceModifiers.put(id,new Grant(id,source,card.form,recipient,resource,amount,followsController,perLevel,zones,expiry));
        refresh();return new ModifierResult(Outcome.APPLIED,id);
    }
    boolean remove(long id){return e.state.resourceModifiers.remove(id)!=null;}
    void refresh(){
        e.state.resourceModifiers.values().removeIf(grant->{
            e.work.step();var source=e.card(grant.source());var expiry=grant.expiry();
            return expiry!=null&&e.state.boundaries.getOrDefault(expiry.boundary(),0L)>=expiry.occurrence()
                || !grant.zones().isEmpty()&&(source.form!=grant.form()||!grant.zones().contains(source.zone)||!source.alive());
        });
        var totals=new HashMap<UUID,Map<Resource,Integer>>();
        for(var grant:e.state.resourceModifiers.values()){
            e.work.step();var source=e.card(grant.source());if(!grant.zones().isEmpty()&&(!source.effectsEnabled||!BattleEquipment.active(source)))continue;
            UUID recipient=grant.followsController()?source.controller:grant.recipient();
            int amount=Math.multiplyExact(grant.amount(),grant.perLevel()?source.buildingLevel:1);
            totals.computeIfAbsent(recipient,key->new EnumMap<>(Resource.class)).merge(grant.resource(),amount,Math::addExact);
        }
        for(var entry:e.state.players.entrySet()){
            var player=entry.getValue();var bonus=totals.getOrDefault(entry.getKey(),Map.of());
            int creatures=Math.addExact(player.baseCreatureLimit,bonus.getOrDefault(Resource.CREATURE_LIMIT,0));
            int hand=Math.addExact(player.baseHandLimit,bonus.getOrDefault(Resource.HAND_LIMIT,0));
            int items=Math.addExact(player.baseItemLimit,bonus.getOrDefault(Resource.ITEM_LIMIT,0));
            if(creatures<0||hand<0||items<0)throw new IllegalStateException("Negative derived capacity");
            int oldItems=player.itemLimit;player.itemLimit=items;e.resourceChanged(entry.getKey(),Resource.ITEM_LIMIT,null,oldItems,items);
            int oldCreatures=player.creatureLimit,oldHand=player.handLimit;player.creatureLimit=creatures;player.handLimit=hand;
            e.resourceChanged(entry.getKey(),Resource.CREATURE_LIMIT,null,oldCreatures,creatures);
            e.resourceChanged(entry.getKey(),Resource.HAND_LIMIT,null,oldHand,hand);
        }
    }
}
