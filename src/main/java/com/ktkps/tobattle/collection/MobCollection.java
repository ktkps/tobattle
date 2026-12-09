package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.*;
import java.util.*;

/** A species' collection; its active pile owns every card, including the starting hero. */
public record MobCollection(CardCollection.Snapshot table) {
    public static final MobCollection EMPTY=new MobCollection(new CardCollection.Snapshot(0,List.of(),null));
    public MobCollection{Objects.requireNonNull(table);}
    public MobCollection revalidate(DeckRules rules,BattleContent content){
        var piles=new ArrayList<CardCollection.Pile>();
        for(var pile:table.piles()){
            var cards=pile.cards().stream().filter(copy->content.cards().containsKey(copy.definition())).toList();
            if(!cards.isEmpty())piles.add(new CardCollection.Pile(pile.id(),cards,pile.name(),pile.pose()));
        }
        var collection=CardCollection.restore(rules,new CardCollection.Snapshot(table.revision(),piles,table.active()));var next=collection.snapshot();
        if(!next.equals(table)&&next.revision()==table.revision())next=new CardCollection.Snapshot(table.revision()+1,next.piles(),next.active());
        return new MobCollection(next);
    }
}
