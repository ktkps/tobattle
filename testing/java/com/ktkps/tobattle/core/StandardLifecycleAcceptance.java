package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.CollectionContent;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;
/** Live standard cards: lifecycle regressions, separate from frozen engine fixtures. */
public final class StandardLifecycleAcceptance {
 private StandardLifecycleAcceptance() {}
 private static long hero(CardDesignAcceptance f,UUID actor){return f.e.state.players.get(actor).hero;}
 private static void play(CardDesignAcceptance f,String id){var card=f.card(id,A,Battle.Zone.HAND);f.e.state.players.get(A).energy=9;f.e.requestPlay(A,card.id,Set.of(Battle.Zone.HAND),false,null,r->equal(EffectRuntime.Outcome.APPLIED,r.outcome()));f.e.drain();}
 public static void run(Checks checks,CollectionContent collection){var content=collection.battle();
  checks.run("standard: double strike uses two normal attack opportunities and retargets after a kill",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.card("double_strike",A,Battle.Zone.PLAY_AREA);f.card("weapon_squire",B,Battle.Zone.PLAY_AREA);f.card("energy",B,Battle.Zone.DRAW);
   equal(2,f.e.card(hero(f,A)).attackCount);new TurnFlow(f.e).end();f.e.drain();equal(27,f.e.card(hero(f,B)).health);equal(4,weapon.durability);
  });
  checks.run("standard: friends house grants one token for each accepted level",()->{
   var f=new CardDesignAcceptance(content);for(int level=1;level<=4;level++){play(f,"friends_house");equal(4+level,f.e.state.players.get(A).creatureLimit);}
  });
  checks.run("standard: ancient tide creates its final golem directly on the board",()->{
   var f=new CardDesignAcceptance(content);var victim=f.card("fiend",B,Battle.Zone.PLAY_AREA);victim.health=3;var spell=f.card("ancient_tide",A,Battle.Zone.PLAY_AREA);var events=new ArrayList<Battle.Event>();
   var e=new BattleExecution(f.e.id,content,f.e.runtime,f.e.state,events,new EffectRuntime.Work());e.runProgram(spell.id,spell.form,"tobattle_catalog:ancient_tide","run",A,spell.definition.data(),List.of(),null,"PLAY",(n,o,r)->{});e.drain();
   var golem=e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:blood_golem")).findFirst().orElseThrow();
   var created=events.stream().filter(v->v.kind()==BattleChange.Kind.CARD_CREATED).flatMap(v->v.projections().values().stream()).filter(v->v.card()!=null&&v.card().id()==golem.id).findFirst().orElseThrow().card().after();
   equal(Battle.Zone.PLAY_AREA,created.zone());equal(6,created.visibleStats().attack());equal(3,created.visibleStats().health());
   check(events.stream().flatMap(v->v.projections().values().stream()).noneMatch(v->v.card()!=null&&v.card().id()==golem.id&&v.card().after()!=null&&v.card().after().zone()==Battle.Zone.DRAW),"Golem entered draw pile");
  });
  checks.run("standard: double strike does not multiply explicit rage attacks or consume normal opportunities",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.card("double_strike",A,Battle.Zone.PLAY_AREA);var rage=f.card("rage",A,Battle.Zone.PLAY_AREA);f.card("energy",B,Battle.Zone.DRAW);f.run(rage,"tobattle_catalog:rage",null);
   equal(24,f.e.card(hero(f,B)).health);equal(4,weapon.durability);equal(0,f.e.state.players.get(A).heroAutomaticAttempts);
   new TurnFlow(f.e).end();f.e.drain();equal(18,f.e.card(hero(f,B)).health);equal(2,weapon.durability);
  });
  checks.run("standard: double strike cannot attack unarmed after its last durability",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.card("double_strike",A,Battle.Zone.PLAY_AREA);f.card("energy",B,Battle.Zone.DRAW);
   f.e.modifiers.add(weapon.id,weapon.id,EffectRuntime.Property.DURABILITY,EffectRuntime.Operation.SET,1,EffectRuntime.Term.permanent(),false);f.e.settle();new TurnFlow(f.e).end();f.e.drain();equal(27,f.e.card(hero(f,B)).health);equal(Battle.Zone.VOID,weapon.zone);equal(1,f.e.card(hero(f,A)).attackCount);
  });
  checks.run("standard: copied leveled house grants its levels once and granted tokens persist after demolition",()->{
   var f=new CardDesignAcceptance(content);play(f,"friends_house");play(f,"friends_house");var house=f.e.state.cards.values().stream().filter(c->c.zone==Battle.Zone.PLAY_AREA&&c.definition.id().equals("tobattle_catalog:friends_house")).findFirst().orElseThrow();
   var copy=f.e.cards.copy(house.id,B,Battle.Zone.PLAY_AREA,false);f.e.drain();equal(2,f.e.card(copy.card()).buildingLevel);equal(6,f.e.state.players.get(B).creatureLimit);equal(6,f.e.state.players.get(A).creatureLimit);
   f.e.destroy(house.id);f.e.drain();equal(6,f.e.state.players.get(A).creatureLimit);
  });
  checks.run("standard: ancient tide with an empty board produces no living creature or draw-pile residue",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("ancient_tide",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:ancient_tide",null);
   var golems=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:blood_golem")).toList();equal(1,golems.size());equal(Battle.Zone.VOID,golems.getFirst().zone);equal(0,golems.getFirst().maximumHealth);
  });
  checks.run("standard: soul link publishes the created soul with its initial health",()->{
   var f=new CardDesignAcceptance(content);var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);var events=new ArrayList<Battle.Event>();var e=new BattleExecution(f.e.id,content,f.e.runtime,f.e.state,events,new EffectRuntime.Work());
   e.runProgram(spell.id,spell.form,"tobattle:soul_link","run",A,spell.definition.data(),List.of(hero(f,B)),null,"PLAY",(n,o,r)->{});e.drain();
   var soul=e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:linked_soul")).findFirst().orElseThrow();var created=events.stream().filter(v->v.kind()==BattleChange.Kind.CARD_CREATED).flatMap(v->v.projections().values().stream()).filter(v->v.card()!=null&&v.card().id()==soul.id).findFirst().orElseThrow().card().after();equal(15,created.visibleStats().health());equal(15,created.visibleStats().maximumHealth());
  });
  checks.run("standard: soul weapon secondary damage survives its final durability",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.card("soul_weapon",A,Battle.Zone.PLAY_AREA);var enemy=f.card("fiend",B,Battle.Zone.PLAY_AREA);
   f.e.modifiers.add(weapon.id,weapon.id,EffectRuntime.Property.DURABILITY,EffectRuntime.Operation.SET,1,EffectRuntime.Term.permanent(),false);f.e.settle();new BattleAttacks(f.e).attack(hero(f,A),hero(f,B),true,r->{});f.e.drain();
   equal(25,f.e.card(hero(f,B)).health);equal(4,enemy.health);equal(Battle.Zone.VOID,weapon.zone);
  });
 }
}
