package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.*;
import java.util.*;

/** A species' collection; its active pile owns every card, including the starting hero. */
public record MobCollection(CardCollection.Snapshot table) {
    public static final MobCollection EMPTY=new MobCollection(new CardCollection.Snapshot(0,List.of(),null));
    public MobCollection{Objects.requireNonNull(table);}
    public MobCollection revalidate(DeckRules rules,BattleContent content){
        var collection=CardCollection.restore(rules,table);var next=collection.snapshot();
        if(!next.equals(table)&&next.revision()==table.revision())next=new CardCollection.Snapshot(table.revision()+1,next.piles(),next.active(),next.inspected());
        return new MobCollection(next);
    }
}
