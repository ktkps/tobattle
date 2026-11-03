package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.*;
import java.util.*;

/** One entity type's authored workspace. Its active pile is the only assignment for that type. */
public record MobCollection(CardCollection.Snapshot table, Map<UUID,String> heroes) {
    public static final MobCollection EMPTY = new MobCollection(new CardCollection.Snapshot(0,List.of(),null),Map.of());
    public MobCollection { Objects.requireNonNull(table); heroes=Map.copyOf(heroes); heroes.values().forEach(CardDefinition::requireId); }
    public MobCollection revalidate(DeckRules rules, BattleContent content) {
        var collection = CardCollection.restore(rules, table);
        UUID active = collection.snapshot().active();
        if (active != null) {
            var hero = heroes.containsKey(active) ? content.cards().get(heroes.get(active)) : null;
            if (hero == null || hero.type() != CardDefinition.Type.HERO) collection.activate(null);
        }
        var next=collection.snapshot();
        if(!next.equals(table) && next.revision()==table.revision())next=new CardCollection.Snapshot(table.revision()+1,next.piles(),next.active(),next.inspected());
        return new MobCollection(next,heroes);
    }
    public static MobCollection edited(CardCollection.Snapshot table, MobCollection previous, BattleContent content) {
        Map<UUID,String> heroes=new HashMap<>();
        String defaultHero=content.baseHero();
        for(var pile:table.piles()){
            String id=previous.heroes().get(pile.id()); var hero=id==null?null:content.cards().get(id);
            if(hero==null||hero.type()!=CardDefinition.Type.HERO)id=defaultHero;
            if(id!=null)heroes.put(pile.id(),id);
        }
        return new MobCollection(table,heroes);
    }
}
