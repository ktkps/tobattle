package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.client.render.CardNumberVisual;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;
public final class CardDisplayAcceptance {
 private CardDisplayAcceptance() {}
 private static void play(CardDesignAcceptance f,BattleState.Card card){f.e.state.players.get(A).energy=9;f.e.requestPlay(A,card.id,Set.of(Battle.Zone.HAND),false,null,r->equal(EffectRuntime.Outcome.APPLIED,r.outcome()));f.e.drain();}
 private static Battle.CardView view(CardDesignAcceptance f,BattleState.Card card){return Battle.cardView(f.e.state,card,A);}
 public static void run(Checks checks,Path project)throws java.io.IOException{
  var content=MinecraftBattleContent.load(new PackResources(project.resolve("testing/design-fixtures")));
  checks.run("card display: persistent numeric colors compare to printed values, with wound priority",()->{
   equal(CardNumberVisual.WHITE,CardNumberVisual.color(4,4,true));equal(CardNumberVisual.GREEN,CardNumberVisual.color(2,4,true));equal(CardNumberVisual.RED,CardNumberVisual.color(6,4,true));
   equal(CardNumberVisual.GREEN,CardNumberVisual.color(6,4,false));equal(CardNumberVisual.RED,CardNumberVisual.color(2,4,false));
   equal(CardNumberVisual.RED,CardNumberVisual.healthColor(6,7,4));equal(CardNumberVisual.GREEN,CardNumberVisual.healthColor(7,7,4));equal(CardNumberVisual.WHITE,CardNumberVisual.healthColor(4,4,4));
  });
  checks.run("card display: number change always draws an opaque confirmed glyph at nonzero scale",()->{
   for(int i=0;i<=1000;i++){var sample=CardNumberVisual.frame(4,2,i/1000f);check(sample.value()==4||sample.value()==2,"Invented intermediate gameplay number");check(sample.scale()>=.85f&&sample.scale()<=1,"Glyph disappeared");int color=CardNumberVisual.color(sample.value(),4,true);equal(255,color>>>24);}
   equal(4,CardNumberVisual.frame(4,2,0).value());equal(2,CardNumberVisual.frame(4,2,1).value());equal(1f,CardNumberVisual.frame(2,2,.5f).scale());
  });
  checks.run("card display: paid board price is stable while rules cost changes, then discard uses live price",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("even_draw",A,Battle.Zone.HAND);f.e.modifiers.add(spell.id,spell.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-2,new EffectRuntime.Term(EffectRuntime.Duration.TURN_END,null,null,0,Set.of()),false);f.e.settle();play(f,spell);
   equal(2,view(f,spell).face().displayCost());equal(4,view(f,spell).face().printed().cost());f.e.expireTurnModifiers();f.e.drain();equal(4,spell.cost);equal(4,view(f,spell).face().cost());equal(2,view(f,spell).face().displayCost());
   var copied=new BattleExecution(f.e.id,content,f.e.runtime,f.e.state.copy(),new ArrayList<>(),new EffectRuntime.Work());equal(2,Battle.cardView(copied.state,copied.card(spell.id),A).face().displayCost());
   f.e.cards.move(spell.id,Battle.Zone.DISCARD,false,"TEST");f.e.drain();equal(4,view(f,spell).face().displayCost());
  });
  checks.run("card display: permanent discounts remain in discard and entering a new play captures a new price",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("even_draw",A,Battle.Zone.HAND);f.e.modifiers.add(spell.id,spell.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-2,EffectRuntime.Term.permanent(),false);f.e.settle();play(f,spell);
   f.e.cards.move(spell.id,Battle.Zone.DISCARD,false,"TEST");f.e.drain();equal(2,spell.cost);equal(2,view(f,spell).face().displayCost());
   f.e.cards.move(spell.id,Battle.Zone.HAND,false,"TEST");f.e.modifiers.add(spell.id,spell.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,1,EffectRuntime.Term.permanent(),false);f.e.settle();play(f,spell);equal(3,view(f,spell).face().displayCost());
  });
  checks.run("card display: immutable history retains the played discount after cleanup and packet round trip",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("even_draw",A,Battle.Zone.HAND);f.card("club",A,Battle.Zone.DRAW);f.card("club",A,Battle.Zone.DRAW);f.card("club",A,Battle.Zone.DRAW);
   f.e.modifiers.add(spell.id,spell.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-2,new EffectRuntime.Term(EffectRuntime.Duration.TURN_END,null,null,0,Set.of()),false);f.e.settle();var events=new ArrayList<Battle.Event>();var e=new BattleExecution(f.e.id,content,f.e.runtime,f.e.state,events,new EffectRuntime.Work());e.state.players.get(A).energy=9;e.requestPlay(A,spell.id,Set.of(Battle.Zone.HAND),false,null,r->{});e.drain();
   var history=new BattleHistory();for(var event:events){var change=event.projections().get(A);if(change!=null)history.accept(change);}events.clear();e.expireTurnModifiers();e.drain();e.depart(spell,Battle.Zone.DISCARD,"TURN_CLEANUP");e.drain();
   for(var event:events){var change=event.projections().get(A);if(change!=null)history.accept(change);}
   var entry=history.entries().stream().filter(v->v.action().equals("PLAY")&&v.source().id()==spell.id).findFirst().orElseThrow();equal(2,entry.source().face().displayCost());equal(4,Battle.cardView(e.state,spell,A).face().displayCost());
   var json=com.ktkps.tobattle.network.CollectionNetwork.JSON;equal(entry.source().face(),json.fromJson(json.toJson(entry.source().face()),Battle.Face.class));
  });
 }
 public static void live(Checks checks,CollectionContent collection){var content=collection.battle();
  checks.run("card display: life tap price stays on board and history even when it stops affecting the played card",()->{
   var f=new CardDesignAcceptance(content);var source=f.card("life_tap",A,Battle.Zone.PLAY_AREA);f.run(source,"tobattle_catalog:life_tap",null);var spell=f.card("own_path",A,Battle.Zone.HAND);f.e.settle();
   play(f,spell);equal(4,spell.cost);equal(4,view(f,spell).face().cost());equal(2,view(f,spell).face().displayCost());equal(7,f.e.state.players.get(A).energy);
   f.e.cards.move(spell.id,Battle.Zone.DISCARD,false,"TEST");f.e.drain();equal(4,view(f,spell).face().displayCost());
  });
 }
}
