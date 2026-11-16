package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.MinecraftBattleContent;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;

/** Regression contracts for the single forward ray and scalar combat resources. */
public final class ScalarCombatAcceptance {
 private static BoardGeometry.Pose at(double x,double y){return new BoardGeometry.Pose(x,y,0);}
 private static BattleState.Card unit(CardDesignAcceptance f,UUID owner,int attack,int health,double x,double y){
  var result=f.e.cards.create("test:unit",owner,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(attack,health,null,null));f.e.drain();var card=f.e.card(result.card());card.pose=at(x,y);return card;
 }
 private static void strike(CardDesignAcceptance f,BattleState.Card source){new BattleAttacks(f.e).attack(source.id,null,true,r->equal("applied",r.get("status")));f.e.drain();}
 public static void main(String[] args)throws Exception{
  var root=Path.of(args[0]);var checks=new Checks();var base=MinecraftBattleContent.load(new PackResources(root.resolve("testing/design-fixtures")));var cards=new HashMap<>(base.cards());
  cards.put("test:unit",new CardDefinition("test:unit",CardDefinition.Type.CREATURE,0,3,8,0,CardDefinition.Departure.DEFAULT,Set.of(),"Unit","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));var content=new BattleContent(cards,base.programs());
  checks.run("target: nearest forward enemy blocks, allies and off-axis enemies do not",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,8,0,40);var far=unit(f,B,1,8,0,-10);var near=unit(f,B,1,8,0,5);unit(f,A,1,8,0,22);unit(f,B,1,8,50,25);
   f.e.card(f.e.state.players.get(B).hero).pose=at(0,-50);equal(near.id,f.e.combat.target(source).id);equal(1,f.e.combat.rays(source).size());equal(CardSide.FRONT,f.e.combat.rays(source).getFirst().side());
   near.pose=at(50,5);equal(far.id,f.e.combat.target(source).id);
  });
  checks.run("target: empty ray falls back to hero and a nearer hero ends the ray",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,8,0,40);long hero=f.e.state.players.get(B).hero;f.e.card(hero).pose=at(60,-40);equal(hero,f.e.combat.target(source).id);
   unit(f,B,1,8,0,-35);f.e.card(hero).pose=at(0,0);equal(hero,f.e.combat.target(source).id);
  });
  checks.run("combat: simultaneous creature retaliation changes health, never attack",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,8,0,40);var target=unit(f,B,2,7,0,0);strike(f,source);equal(6,source.health);equal(4,target.health);equal(3,source.attack);equal(2,target.attack);
  });
  checks.run("combat: hero does not retaliate by default even with an item",()->{
   var f=new CardDesignAcceptance(content);f.card("training_blade",B,Battle.Zone.PLAY_AREA);var source=unit(f,A,3,8,0,40);f.e.card(f.e.state.players.get(B).hero).pose=at(0,0);strike(f,source);equal(8,source.health);equal(27,f.e.card(f.e.state.players.get(B).hero).health);
  });
  checks.run("combat: hero attack spends one durability and preserves weapon attack",()->{
   var f=new CardDesignAcceptance(content);var weapon=f.equipped("training_blade",A);var hero=f.e.card(f.e.state.players.get(A).hero);hero.pose=at(0,40);f.e.card(f.e.state.players.get(B).hero).pose=at(0,0);int durability=weapon.durability,attack=weapon.attack;strike(f,hero);equal(durability-1,weapon.durability);equal(attack,weapon.attack);
   var shown=Battle.cardView(f.e.state,hero,A);equal(weapon.definition.attack(),shown.face().printed().attack());equal(weapon.definition.durability(),shown.face().printed().durability());equal(hero.definition.maxHealth(),shown.face().printed().health());
  });
  checks.run("combat: ranged tag does not suppress creature retaliation",()->{
   var f=new CardDesignAcceptance(content);var source=f.card("llama",A,Battle.Zone.PLAY_AREA);source.pose=at(0,40);var target=unit(f,B,2,20,0,0);int health=source.health;strike(f,source);equal(health-2,source.health);equal(20-source.attack,target.health);
  });
  checks.run("skip: affects only ordinary attacks, survives state copy and resets next own turn",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,8,0,40);source.skipOrdinaryAttack=true;var target=unit(f,B,2,20,0,0);
   check(!f.e.combat.canAutoAttack(source),"Skip ignored");check(f.e.combat.canRetaliate(source),"Retaliation disabled");check(f.e.state.copy().cards.get(source.id).skipOrdinaryAttack,"Copy lost skip");
   strike(f,source);equal(17,target.health);new TurnFlow(f.e).end();f.e.drain();equal(17,target.health);new TurnFlow(f.e).end();f.e.drain();check(!source.skipOrdinaryAttack,"Skip leaked to next own turn");
  });
  checks.run("forecast: attacker and defender can both receive lethal damage",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,1,0,40);var target=unit(f,B,2,2,0,0);
   var prediction=BattleTactics.incoming(BattleTactics.project(f.e.state,A),Map.of(),Set.of(source.id));check(prediction.get(source.id).lethal(),"No lethal retaliation forecast");check(prediction.get(target.id).lethal(),"No lethal target forecast");equal(1,source.health);equal(2,target.health);
  });
  checks.run("forecast: armor is consumed per hit and skipped sources do not contribute",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,20,0,40);var other=unit(f,A,3,20,0,32);var target=unit(f,B,2,2,0,-10);target.armor=4;
   var position=BattleTactics.project(f.e.state,A);var single=BattleTactics.incoming(position,Map.of(),Set.of(source.id));equal(1,single.get(target.id).amount());check(!single.get(target.id).lethal(),"Armor ignored");
   var both=BattleTactics.incoming(position,Map.of(),Set.of(source.id,other.id));check(both.get(target.id).lethal(),"Sequential armor use ignored");equal(4,target.armor);
   equal(Map.of(),BattleTactics.incoming(position,Map.of(),Set.of()));
  });
  checks.run("forecast: a hidden blocker never discloses its health or a lethal result",()->{
   var f=new CardDesignAcceptance(content);var source=unit(f,A,3,20,0,40);
   var publicPosition=BattleTactics.project(f.e.state,A);var hidden=new BattleTactics.Position(A,A,1,List.of(A,B),publicPosition.units(),List.of(new BattleTactics.Unknown(900,B,at(0,0),true)));
   equal(Map.of(),BattleTactics.incoming(hidden,Map.of(),Set.of(source.id)));
  });
  checks.finish(root.resolve("build/reports/scalarCombatAcceptance"));
 }
}
