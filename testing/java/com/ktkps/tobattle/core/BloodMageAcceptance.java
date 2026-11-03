package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.CollectionContent;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;

/** Author scenarios run against the shipped blood mage, independent of engine fixtures. */
public final class BloodMageAcceptance {
 private BloodMageAcceptance() {}
 private static BattleState.Card hero(CardDesignAcceptance f,UUID actor){return f.e.card(f.e.state.players.get(actor).hero);}
 private static void run(CardDesignAcceptance f,String id,Long target){var source=f.card(id,A,Battle.Zone.PLAY_AREA);f.run(source,source.definition.programs().get(CardDefinition.Hook.PLAY),target);}
 private static void end(CardDesignAcceptance f){f.e.publish(f.e.fact("turn_step",hero(f,A),null,null,"TURN",0,Map.of("participant",A.toString(),"step","end_effects","edge","after")));f.e.drain();f.e.expireTurnModifiers();f.e.drain();}
 private static void play(CardDesignAcceptance f,BattleState.Card card,Long target){
  f.e.requestPlay(A,card.id,Set.of(Battle.Zone.HAND),false,null,r->{});f.e.drain();
  var waiting=f.e.state.programs.waiting;
  if(waiting!=null){check(target!=null,"Unexpected target selection");var ref=new ProgramData.Reference(f.e.id,ProgramData.Kind.CARD,Long.toString(target));check(waiting.choice().spec().options().contains(ref),"Target unavailable");f.e.state.programs.waiting=null;f.e.state.stage=waiting.previousStage();f.e.completeChoice(waiting,List.of(ref),"selected");f.e.drain();}
 }
 public static void run(Checks checks,CollectionContent collection){var content=collection.battle();
  checks.run("blood mage: agreed 28-card composition and retired exclusive content",()->{
   var deck=collection.decks().get("tobattle_catalog:blood_mage");check(deck!=null,"Missing deck");equal(28,deck.cards().size());equal(11,new HashSet<>(deck.cards()).size());check(collection.rules().validate(deck.cards()).valid(),"Illegal deck");
   equal(4L,deck.cards().stream().filter("tobattle_catalog:life_tap"::equals).count());equal(3L,deck.cards().stream().filter("tobattle_catalog:sowing"::equals).count());equal(1L,deck.cards().stream().filter("tobattle_catalog:ancient_tide"::equals).count());
   for(var id:deck.cards()){check(content.card(id).cost()%2==0,"Odd cost: "+id);check(content.card(id).type()!=CardDefinition.Type.BUILDING,"Unexpected building");}
   check(!collection.decks().containsKey("tobattle_catalog:blood_priest"),"Old deck retained");
   for(var id:List.of("blood_bolt","blood_face","blood_horse","blood_hungry_servant","drain","even_draw","health_trade","blood_damage","blood_sacrifice"))check(!content.cards().containsKey("tobattle_catalog:"+id),"Old exclusive retained: "+id);
   check(!content.card("tobattle_catalog:blood_golem").collectible(),"Token is collectible");
  });
  checks.run("blood mage: discounted energy is paid before equal current and maximum health, then spell",()->{
   var f=new CardDesignAcceptance(content);var target=f.card("fiend",B,Battle.Zone.PLAY_AREA);target.health=4;
   var harvest=f.card("harvest",A,Battle.Zone.HAND);var tap=f.card("life_tap",A,Battle.Zone.HAND);f.e.state.players.get(A).energy=9;
   play(f,tap,null);equal(7,f.e.state.players.get(A).energy);equal(30,hero(f,A).health);equal(3,harvest.cost);
   play(f,harvest,target.id);equal(4,f.e.state.players.get(A).energy);equal(31,hero(f,A).health);equal(31,hero(f,A).maximumHealth);check(target.zone!=Battle.Zone.PLAY_AREA,"Not consumed");
  });
  checks.run("blood mage: discounts before division even when added later, odd price rounds up",()->{
   var f=new CardDesignAcceptance(content);var blade=f.card("red_blades",A,Battle.Zone.HAND);run(f,"life_tap",null);
   f.e.modifiers.add(blade.id,blade.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-1,EffectRuntime.Term.permanent(),false);f.e.settle();equal(2,blade.cost);
   f.e.modifiers.add(blade.id,blade.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-2,EffectRuntime.Term.permanent(),false);f.e.settle();equal(1,blade.cost);
   end(f);equal(1,blade.cost);
  });
  checks.run("blood mage: created copied and transformed spells receive exactly one active division",()->{
   var f=new CardDesignAcceptance(content);var blade=f.card("red_blades",A,Battle.Zone.HAND);run(f,"life_tap",null);
   var created=f.e.cards.create("tobattle_catalog:blood_bonds",A,Battle.Zone.HAND,false);f.e.drain();equal(4,f.e.card(created.card()).cost);
   var copied=f.e.cards.copy(blade.id,A,Battle.Zone.HAND,false);f.e.drain();equal(2,f.e.card(copied.card()).cost);
   f.e.cards.transform(created.card(),"tobattle_catalog:ancient_tide");f.e.drain();equal(5,f.e.card(created.card()).cost);
   end(f);equal(4,blade.cost);equal(10,f.e.card(created.card()).cost);
  });
  checks.run("blood mage: life tap affects hand membership without changing draw discard or opposing cards",()->{
   var f=new CardDesignAcceptance(content);var drawn=f.card("harvest",A,Battle.Zone.DRAW);var discarded=f.card("harvest",A,Battle.Zone.DISCARD);var opponent=f.card("harvest",B,Battle.Zone.HAND);run(f,"life_tap",null);
   equal(6,drawn.cost);equal(6,discarded.cost);equal(6,opponent.cost);
   f.e.drawCards(A,1,r->{});f.e.drain();equal(Battle.Zone.HAND,drawn.zone);equal(3,drawn.cost);
   f.e.cards.move(drawn.id,Battle.Zone.DRAW,false,"TEST");f.e.drain();equal(6,drawn.cost);
   f.e.cards.move(discarded.id,Battle.Zone.HAND,false,"TEST");f.e.drain();equal(3,discarded.cost);
   var created=f.e.cards.create("tobattle_catalog:harvest",A,Battle.Zone.DRAW,false);f.e.drain();equal(6,f.e.card(created.card()).cost);
   f.e.cards.move(created.card(),Battle.Zone.HAND,false,"TEST");f.e.drain();equal(3,f.e.card(created.card()).cost);
   end(f);equal(6,discarded.cost);equal(6,f.e.card(created.card()).cost);
  });
  checks.run("blood mage: own path under life tap draws three and immediately discounts the received spells",()->{
   var f=new CardDesignAcceptance(content);for(int i=0;i<3;i++)f.card("harvest",A,Battle.Zone.DRAW);var path=f.card("own_path",A,Battle.Zone.HAND);run(f,"life_tap",null);f.e.state.players.get(A).energy=9;
   equal(2,path.cost);play(f,path,null);equal(7,f.e.state.players.get(A).energy);equal(28,hero(f,A).health);
   var hand=f.e.state.cards.values().stream().filter(c->c.controller.equals(A)&&c.zone==Battle.Zone.HAND).toList();equal(3,hand.size());for(var card:hand)equal(3,card.cost);
   equal(0L,f.e.state.cards.values().stream().filter(c->c.controller.equals(A)&&c.zone==Battle.Zone.DRAW).count());
   end(f);for(var card:hand)equal(6,card.cost);
  });
  checks.run("blood mage: own path still rejects genuinely odd draw costs under life tap",()->{
   var f=new CardDesignAcceptance(content);var odd=f.card("harvest",A,Battle.Zone.DRAW);f.card("harvest",A,Battle.Zone.DRAW);f.card("harvest",A,Battle.Zone.DRAW);
   f.e.modifiers.add(odd.id,odd.id,EffectRuntime.Property.COST,EffectRuntime.Operation.ADD,-1,EffectRuntime.Term.permanent(),false);f.e.settle();run(f,"life_tap",null);equal(5,odd.cost);
   var path=f.card("own_path",A,Battle.Zone.HAND);f.e.settle();f.e.state.players.get(A).energy=9;play(f,path,null);equal(0L,f.e.state.cards.values().stream().filter(c->c.zone==Battle.Zone.HAND&&c.definition.id().equals("tobattle_catalog:harvest")).count());
  });
  checks.run("blood mage: creature payment and other resource spending do not cost health",()->{
   var f=new CardDesignAcceptance(content);var unit=f.card("demolisher",A,Battle.Zone.HAND);run(f,"life_tap",null);f.e.state.players.get(A).energy=9;
   play(f,unit,null);equal(3,f.e.state.players.get(A).energy);equal(30,hero(f,A).health);equal(6,unit.cost);
  });
  checks.run("blood mage: lethal health payment is permitted and stops spell resolution",()->{
   var f=new CardDesignAcceptance(content);var target=f.card("fiend",B,Battle.Zone.PLAY_AREA);target.health=4;var harvest=f.card("harvest",A,Battle.Zone.HAND);run(f,"life_tap",null);hero(f,A).health=3;f.e.state.players.get(A).energy=9;
   play(f,harvest,target.id);check(f.e.finished(),"Hero survived lethal payment");equal(6,f.e.state.players.get(A).energy);equal(Battle.Zone.PLAY_AREA,target.zone);
  });
  checks.run("blood mage: rage protects even payment reducing maximum health to zero",()->{
   var f=new CardDesignAcceptance(content);var target=f.card("fiend",B,Battle.Zone.PLAY_AREA);target.health=4;var harvest=f.card("harvest",A,Battle.Zone.HAND);run(f,"rage",null);run(f,"life_tap",null);
   f.e.modifiers.add(hero(f,A).id,hero(f,A).id,EffectRuntime.Property.MAXIMUM_HEALTH,EffectRuntime.Operation.SET,2,EffectRuntime.Term.permanent(),false);f.e.settle();f.e.state.players.get(A).energy=9;
   play(f,harvest,target.id);check(!f.e.finished(),"Rage failed");equal(3,hero(f,A).health);equal(3,hero(f,A).maximumHealth);
  });
  checks.run("blood mage: wounded hero pays current health rather than only lowering its ceiling",()->{
   var f=new CardDesignAcceptance(content);var blade=f.card("red_blades",A,Battle.Zone.HAND);hero(f,A).health=20;hero(f,B).health=29;run(f,"life_tap",null);f.e.state.players.get(A).energy=9;
   play(f,blade,hero(f,B).id);equal(18,hero(f,A).health);equal(28,hero(f,A).maximumHealth);equal(22,hero(f,B).health);
  });
  checks.run("blood mage: each active life tap halves again and charges paid energy, then expires",()->{
   var f=new CardDesignAcceptance(content);var blade=f.card("red_blades",A,Battle.Zone.HAND);hero(f,B).health=29;run(f,"life_tap",null);run(f,"life_tap",null);equal(1,blade.cost);f.e.state.players.get(A).energy=9;
   play(f,blade,hero(f,B).id);equal(28,hero(f,A).health);equal(28,hero(f,A).maximumHealth);end(f);
   f.e.state.turn++;f.e.state.active=A;f.e.state.modifierExpiryTurn=0;var next=f.card("red_blades",A,Battle.Zone.HAND);equal(4,next.cost);f.e.state.players.get(A).energy=9;
   play(f,next,hero(f,B).id);equal(28,hero(f,A).health);
  });
  checks.run("blood mage: harvest accepts either side up to four current health and grants no attack",()->{
   for(var side:List.of(A,B)){var f=new CardDesignAcceptance(content);var target=f.card("fiend",side,Battle.Zone.PLAY_AREA);target.health=4;run(f,"harvest",target.id);equal(34,hero(f,A).health);equal(34,hero(f,A).maximumHealth);equal(0,hero(f,A).attack);}
   var f=new CardDesignAcceptance(content);var target=f.card("fiend",B,Battle.Zone.PLAY_AREA);run(f,"harvest",target.id);equal(Battle.Zone.PLAY_AREA,target.zone);equal(30,hero(f,A).health);
  });
  checks.run("blood mage: fiend consumes current stats from either side without copying abilities",()->{
   for(var side:List.of(A,B)){var f=new CardDesignAcceptance(content);var victim=f.card("demolisher",side,Battle.Zone.PLAY_AREA);victim.health=1;var fiend=f.card("fiend",A,Battle.Zone.PLAY_AREA);f.run(fiend,"tobattle_catalog:consume",victim.id);equal(12,fiend.attack);equal(7,fiend.health);equal(7,fiend.maximumHealth);check(!fiend.entryAttackAllowed,"Copied speed");check(fiend.tags.contains("tobattle:undead"),"Missing undead");}
  });
  checks.run("blood mage: bonds halve all current health including buildings, round up, restore fixed amount",()->{
   var f=new CardDesignAcceptance(content);var unit=f.card("fiend",B,Battle.Zone.PLAY_AREA);unit.health=5;var building=f.card("berserk_tavern",B,Battle.Zone.PLAY_AREA);hero(f,A).health=1;
   run(f,"blood_bonds",null);equal(1,hero(f,A).health);equal(15,hero(f,B).health);equal(3,unit.health);equal(6,unit.maximumHealth);equal(2,building.health);
   f.e.applyDamage(List.of(new EffectRuntime.Hit(unit.id,1)),null);f.e.drain();end(f);equal(4,unit.health);equal(30,hero(f,B).health);equal(4,building.health);
  });
  checks.run("blood mage: bonds and health payment bypass armor and do not grow rage weapon",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);f.card("energy",A,Battle.Zone.DRAW);run(f,"absorb_draw",null);run(f,"blood_bonds",null);equal(15,hero(f,A).health);equal(4,weapon.attack);
   f.e.applyDamage(List.of(new EffectRuntime.Hit(hero(f,A).id,3)),null);f.e.drain();equal(15,hero(f,A).health);equal(5,weapon.attack);
  });
  checks.run("blood mage: red blades can hit wounded friendly creature building or hero",()->{
   for(var id:List.of("fiend","berserk_tavern","hero")){var f=new CardDesignAcceptance(content);var target=id.equals("hero")?hero(f,A):f.card(id,A,Battle.Zone.PLAY_AREA);target.health--;var blade=f.card("red_blades",A,Battle.Zone.HAND);var options=BattleTargeting.query(f.e,blade).options();check(options.contains(new ProgramData.Reference(f.e.id,ProgramData.Kind.CARD,Long.toString(target.id))),"Missing target "+id);f.run(blade,"tobattle_catalog:effects",target.id);if(id.equals("hero"))equal(22,target.health);else check(target.zone!=Battle.Zone.PLAY_AREA,"Survived blades");}
  });
  checks.run("blood mage: crimson mist only damages wounded enemies",()->{
   var f=new CardDesignAcceptance(content);var wounded=f.card("fiend",B,Battle.Zone.PLAY_AREA);wounded.health=5;var full=f.card("fiend",B,Battle.Zone.PLAY_AREA);var ally=f.card("fiend",A,Battle.Zone.PLAY_AREA);ally.health=5;hero(f,B).health=29;
   run(f,"crimson_mist",null);equal(1,wounded.health);equal(6,full.health);equal(5,ally.health);equal(25,hero(f,B).health);
  });
  checks.run("blood mage: netherborn wounds itself and all other creatures only",()->{
   var f=new CardDesignAcceptance(content);var enemy=f.card("fiend",B,Battle.Zone.PLAY_AREA);var unit=f.card("netherborn",A,Battle.Zone.PLAY_AREA);f.run(unit,"tobattle_catalog:blood_area",null);equal(3,unit.health);equal(5,enemy.health);equal(30,hero(f,A).health);check(unit.tags.contains("tobattle:undead"),"Missing undead");
  });
  checks.run("blood mage: own path draws three only when remaining draw costs are even",()->{
   var f=new CardDesignAcceptance(content);for(int i=0;i<3;i++)f.card("harvest",A,Battle.Zone.DRAW);run(f,"own_path",null);equal(3L,f.e.state.cards.values().stream().filter(c->c.zone==Battle.Zone.HAND).count());
   var g=new CardDesignAcceptance(content);g.card("energy",A,Battle.Zone.DRAW);g.card("harvest",A,Battle.Zone.DRAW);run(g,"own_path",null);equal(0L,g.e.state.cards.values().stream().filter(c->c.zone==Battle.Zone.HAND).count());
  });
  checks.run("blood mage: sowing activates four sacrifices respecting maximum energy cap",()->{
   var f=new CardDesignAcceptance(content);run(f,"sowing",null);equal(5,f.e.state.players.get(A).maximum);run(f,"sowing",null);equal(9,f.e.state.players.get(A).maximum);run(f,"sowing",null);equal(9,f.e.state.players.get(A).maximum);
  });
  checks.run("blood mage: demolisher has speed and doubles damage only against buildings",()->{
   var f=new CardDesignAcceptance(content);var unit=f.card("demolisher",A,Battle.Zone.PLAY_AREA);check(unit.entryAttackAllowed,"Missing speed");check(unit.tags.contains("tobattle:monster"),"Missing monster");var building=f.card("husic_house",B,Battle.Zone.PLAY_AREA);
   f.e.modifiers.add(building.id,building.id,EffectRuntime.Property.MAXIMUM_HEALTH,EffectRuntime.Operation.SET,20,EffectRuntime.Term.permanent(),false);f.e.settle();f.e.applyDamage(List.of(new EffectRuntime.Hit(building.id,6,unit.id)),null);f.e.drain();equal(8,building.health);
   f.e.applyDamage(List.of(new EffectRuntime.Hit(hero(f,B).id,6,unit.id)),null);f.e.drain();equal(24,hero(f,B).health);
  });
  checks.run("blood mage: ancient tide consumes both boards and summons summed current stats",()->{
   var f=new CardDesignAcceptance(content);var a=f.card("fiend",A,Battle.Zone.PLAY_AREA);a.health=2;var b=f.card("demolisher",B,Battle.Zone.PLAY_AREA);b.health=1;var building=f.card("berserk_tavern",B,Battle.Zone.PLAY_AREA);
   run(f,"ancient_tide",null);var golem=f.e.state.cards.values().stream().filter(c->c.zone==Battle.Zone.PLAY_AREA&&c.definition.id().equals("tobattle_catalog:blood_golem")).findFirst().orElseThrow();equal(12,golem.attack);equal(3,golem.health);equal(3,golem.maximumHealth);equal(Battle.Zone.PLAY_AREA,building.zone);check(a.zone!=Battle.Zone.PLAY_AREA&&b.zone!=Battle.Zone.PLAY_AREA,"Victims survived");
  });
 }
}
