package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.CollectionNetwork;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

final class FoilTests {
    static void run(Checks checks,BattleContent content){
        checks.run("foil: removed ornaments are not accepted",()->{
            equal(List.of(CardFinish.HOLO),CardFinish.HOLOGRAPHIC);
            for(String old:List.of("holo_diamonds","holo_fan","holo_waves","holo_rings","holo_crystals","holo_satin","holo_moire","holo_flow","holo_weave","holo_guilloche"))
                rejects(()->CardFinish.fromId(old),"Unknown card finish");
        });
        checks.run("foil: explicitly selected copy finish persists",()->{
            var foil=new CardCollection.Copy(UUID.randomUUID(),"test:card",CardFinish.HOLO.id(),123456);
            var pile=new CardCollection.Pile(UUID.randomUUID(),List.of(foil),"",new BoardGeometry.Pose(0,0,0));
            var snapshot=new CardCollection.Snapshot(0,List.of(pile),null);
            var stored=CollectionStorage.write(snapshot);
            equal(snapshot,CollectionStorage.readSnapshot(stored));
            equal(snapshot,CollectionNetwork.JSON.fromJson(CollectionNetwork.JSON.toJson(snapshot),CardCollection.Snapshot.class));
        });
        checks.run("foil: finish stays with a copy through split, merge and persistence",()->{
            var rules=new DeckRules(Map.of("test:card",new DeckRules.Card(false)));
            var collection=new CardCollection(rules);
            var foil=new CardCollection.Copy(UUID.randomUUID(),"test:card",CardFinish.HOLO.id());
            var standard=new CardCollection.Copy(UUID.randomUUID(),"test:card");
            UUID pile=UUID.randomUUID(),destination=UUID.randomUUID();var origin=new BoardGeometry.Pose(0,0,0);
            collection.insert(new CardCollection.Pile(pile,List.of(foil,standard),"",origin));
            collection.transfer(pile,foil.id(),destination,origin);collection.merge(destination,pile);
            var restored=CollectionStorage.read(CollectionStorage.write(collection.snapshot()),rules);
            var copies=restored.snapshot().piles().getFirst().cards();
            equal(foil,copies.stream().filter(copy->copy.id().equals(foil.id())).findFirst().orElseThrow());
            equal(standard,copies.stream().filter(copy->copy.id().equals(standard.id())).findFirst().orElseThrow());
        });
        checks.run("foil: shuffle and mulligan preserve prints without exposing opponent finishes",()->{
            var prints=new ArrayList<Battle.CardPrint>();
            for(int i=0;i<12;i++)prints.add(new Battle.CardPrint("tobattle_catalog:useless",CardFinish.HOLO.id()));
            var battle=new Battle(content,new LuaEffectRuntime(),
                    new Battle.Participant(A,new Battle.CardPrint("tobattle_lab:hero",CardFinish.HOLO.id()),prints),
                    new Battle.Participant(B,"tobattle_lab:hero",Collections.nCopies(12,"tobattle_catalog:useless")),12345);
            try{
                equal(7L,battle.view(A).cards().stream().filter(card->card.controller().equals(A) && card.face()!=null && card.face().art().finish().equals(CardFinish.HOLO.id())).count());
                equal(Battle.Status.APPLIED,battle.mulligan(A,true,battle.revision()).status());
                equal(Battle.Status.APPLIED,battle.mulligan(B,false,battle.revision()).status());
                var own=battle.view(A);var enemy=battle.view(B);
                check(own.cards().stream().filter(card->card.controller().equals(A) && card.face()!=null)
                        .allMatch(card->card.face().art().finish().equals(CardFinish.HOLO.id())),"Mulligan lost coating");
                equal(CardFinish.HOLO.id(),own.cards().stream().filter(card->card.id()==own.hero()).findFirst().orElseThrow().face().art().finish());
                check(enemy.cards().stream().filter(card->card.controller().equals(A) && card.zone()==Battle.Zone.HAND)
                        .allMatch(card->card.face()==null && card.visibleDefinition()==null),"Opponent hand reveals foil identity");
                var json=new com.google.gson.Gson();equal(own,json.fromJson(json.toJson(own),Battle.View.class));
            }finally{battle.close();}
        });
    }
}
