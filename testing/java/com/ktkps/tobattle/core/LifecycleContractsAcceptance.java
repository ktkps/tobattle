package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.MinecraftBattleContent;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;
/** Shared creation, upgrade and attack-causality contracts, independent of standard. */
public final class LifecycleContractsAcceptance {
 private LifecycleContractsAcceptance() {}
 private static final EffectRuntime.InitialCharacteristics DEFAULT=EffectRuntime.InitialCharacteristics.DEFAULT;
 private static BattleContent card(BattleContent base,String id,CardDefinition.Type type,Map<CardDefinition.Hook,String> hooks,Map<String,CardDefinition.Listener> listeners){
  var cards=new LinkedHashMap<>(base.cards());cards.put(id,new CardDefinition(id,type,0,type==CardDefinition.Type.CREATURE||type==CardDefinition.Type.ITEM?1:0,type==CardDefinition.Type.CREATURE||type==CardDefinition.Type.STRUCTURE?2:0,type==CardDefinition.Type.ITEM?5:0,CardDefinition.Departure.DEFAULT,Set.of("tobattle:melee"),id,"",hooks,listeners,Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));return new BattleContent(cards,base.programs());
 }
 private static BattleState.Card invoke(CardDesignAcceptance f,String script){var source=f.e.cards.initial(A,f.e.content.card(script),Battle.Zone.PLAY_AREA,new BoardGeometry.Pose(0,0,0));f.run(source,script,null);return source;}
 private static long hero(CardDesignAcceptance f,UUID actor){return f.e.state.players.get(actor).hero;}
 private static void line(CardDesignAcceptance f){f.e.card(hero(f,A)).pose=new BoardGeometry.Pose(0,0,0);f.e.card(hero(f,B)).pose=new BoardGeometry.Pose(0,-30,0);for(var c:f.e.state.cards.values())if(c.type()==CardDefinition.Type.CREATURE)c.pose=new BoardGeometry.Pose(80,0,0);}
 private static int token(CardDesignAcceptance f,UUID actor,String token){return f.e.state.players.get(actor).tokens.getOrDefault(token,0);}
 private static CardDefinition.Listener listener(String program,boolean lastKnown,boolean perLevel){return new CardDefinition.Listener(program,"run","","",Set.of(Battle.Zone.PLAY_AREA),false,lastKnown,0,perLevel);}
 private static void upgrade(CardDesignAcceptance f,long id){f.e.requestPlay(A,id,Set.of(Battle.Zone.HAND),false,null,r->equal(EffectRuntime.Outcome.APPLIED,r.outcome()));f.e.drain();}
 public static void run(Checks checks,Path project)throws java.io.IOException{
  var base=MinecraftBattleContent.load(new PackResources(project.resolve("testing/design-fixtures")));
  var creation=BattleFixture.withScript(base,"test:entry","""
   return function(c)
    for _,v in ipairs(c.objects) do if refs.same(v.ref,c.source) and (v.attack~=7) then error('Entry observed uninitialized characteristics') end end
    return api.perform('change_resource',{resource='token',token='test:entered',operation='add',value=1},function(r) return api.finish() end)
   end
   """);
  creation=card(creation,"test:unit",CardDefinition.Type.CREATURE,Map.of(CardDefinition.Hook.ENTER_BOARD,"test:entry"),Map.of());
  creation=card(creation,"test:weapon",CardDefinition.Type.ITEM,Map.of(),Map.of());
  creation=BattleFixture.withScript(creation,"test:spawn","""
   return {run=function(c)
    return api.perform('subscribe',{key='created',event='card_created',handler='created'},function(s)
     return api.perform('create_card',{definition='test:unit',zone='play_area',initial={attack=7,cost=6}},function(u)
      return api.perform('create_card',{definition='test:weapon',zone='hand',initial={attack=4,durability=5,cost=3}},function(w) return api.finish() end)
     end)
    end)
   end,handlers={created=function(c)
    if c.event.card.definition~='test:unit' then return api.finish() end
    if c.event.card.attack~=7 or c.event.card.cost~=6 then error('Creation observed uninitialized characteristics') end
    return api.perform('change_resource',{resource='token',token='test:created',operation='add',value=1},function(r) return api.finish() end)
   end}}
   """);final var spawn=creation;
  checks.run("creation: initial characteristics are visible to creation and entry observers for different card types",()->{
   var f=new CardDesignAcceptance(spawn);invoke(f,"test:spawn");equal(1,token(f,A,"test:created"));equal(1,token(f,A,"test:entered"));
   var weapon=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("test:weapon")).findFirst().orElseThrow();equal(4,weapon.attack);equal(5,weapon.durability);equal(3,weapon.cost);
  });
  checks.run("creation: initial characteristics persist through state copies return and card copy, reset on transform",()->{
   var f=new CardDesignAcceptance(spawn);var result=f.e.cards.create("test:unit",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(7, null, null, 6));f.e.drain();var unit=f.e.card(result.card());
   f.e.modifiers.add(unit.id,unit.id,EffectRuntime.Property.ATTACK,EffectRuntime.Operation.ADD,2,EffectRuntime.Term.permanent(),false);f.e.settle();
   var copied=f.e.cards.copy(unit.id,B,Battle.Zone.HAND,false);f.e.drain();var copy=f.e.card(copied.card());equal(9,copy.attack);equal(9,copy.attack);equal(6,copy.cost);
   f.e.cards.returned(unit.id);f.e.drain();equal(7,unit.attack);equal(7,unit.attack);equal(6,unit.cost);
   var e=new BattleExecution(f.e.id,spawn,f.e.runtime,f.e.state.copy(),new ArrayList<>(),new EffectRuntime.Work());e.settle();equal(7,e.card(unit.id).attack);
   f.e.cards.transform(unit.id,"test:weapon");f.e.drain();equal(1,unit.attack);equal(5,unit.durability);equal(0,unit.cost);
  });
  checks.run("creation: invalid types and negative values fail before allocation; capacity rejection leaves no object",()->{
   var f=new CardDesignAcceptance(spawn);int count=f.e.state.cards.size();rejects(()->f.e.cards.create("tobattle_catalog:hero",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(2, null, null, null)),"Initial attack");equal(count,f.e.state.cards.size());
   rejects(()->new EffectRuntime.InitialCharacteristics(-1, null, null, null),"Negative initial characteristic");
   for(int i=0;i<4;i++)f.card("club",A,Battle.Zone.PLAY_AREA);count=f.e.state.cards.size();var rejected=f.e.cards.create("test:unit",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(7, null, null, null));equal(EffectRuntime.Outcome.SKIPPED,rejected.outcome());equal(count,f.e.state.cards.size());
  });
  checks.run("creation: negative initial attack is rejected before allocation",()->{
   var f=new CardDesignAcceptance(spawn);int count=f.e.state.cards.size();rejects(()->new EffectRuntime.InitialCharacteristics(-1,null,null,null),"Negative initial characteristic");equal(count,f.e.state.cards.size());
  });
  var building=BattleFixture.withScript(base,"test:upgrade_observer","""
   return function(c)
    if not refs.same(c.event.card.ref,c.source) then return api.finish() end
    if c.event.values.level~=c.event.values.previous_level+c.event.values.added_levels then error('Invalid upgrade fact') end
    return api.perform('change_resource',{resource='token',token='test:levels',operation='add',value=c.event.values.added_levels},function(r) return api.finish() end)
   end
   """);
  building=BattleFixture.withScript(building,"test:per_level_observer","return function(c) return api.perform('change_resource',{resource='token',token='test:observations',operation='add',value=1},function(r) return api.finish() end) end");
  building=card(building,"test:building",CardDefinition.Type.STRUCTURE,Map.of(),Map.of("building_upgraded",listener("test:upgrade_observer",false,false)));final var buildings=building;
  checks.run("buildings: upgrade fact reports added levels once while normal listeners scale by level",()->{
   var f=new CardDesignAcceptance(buildings);var first=f.e.cards.create("test:building",A,Battle.Zone.PLAY_AREA,false);f.e.drain();var copy=f.e.cards.create("test:building",A,Battle.Zone.HAND,false);f.e.drain();upgrade(f,copy.card());equal(2,f.e.card(first.card()).buildingLevel);equal(1,token(f,A,"test:levels"));
   var two=f.e.cards.copy(first.card(),A,Battle.Zone.HAND,false);f.e.drain();upgrade(f,two.card());equal(4,f.e.card(first.card()).buildingLevel);equal(3,token(f,A,"test:levels"));var layered=card(buildings,"test:layered",CardDefinition.Type.STRUCTURE,Map.of(),Map.of("building_upgraded",listener("test:per_level_observer",false,true)));
   var g=new CardDesignAcceptance(layered);var buildingCard=g.e.cards.create("test:layered",A,Battle.Zone.PLAY_AREA,false);g.e.drain();var next=g.e.cards.create("test:layered",A,Battle.Zone.HAND,false);g.e.drain();upgrade(g,next.card());equal(2,token(g,A,"test:observations"));var levels=g.e.cards.copy(buildingCard.card(),A,Battle.Zone.HAND,false);g.e.drain();upgrade(g,levels.card());equal(6,token(g,A,"test:observations"));
  });
  var attacks=BattleFixture.withScript(base,"test:old_finish","""
   return function(c)
    if c.event.values.skipped then return api.perform('change_resource',{resource='token',token='test:skipped',operation='add',value=1},function(r) return api.finish() end) end
    if c.event.values.attack~=5 or not refs.same(c.event.values.weapon,c.source) or c.source_at_trigger.attack~=5 then error('Lost causal attack snapshot') end
    return api.perform('change_resource',{resource='token',token='test:finished',operation='add',value=1},function(r) return api.finish() end)
   end
   """);
  attacks=BattleFixture.withScript(attacks,"test:new_finish","return function(c) return api.perform('change_resource',{resource='token',token='test:late',operation='add',value=1},function(r) return api.finish() end) end");
  attacks=BattleFixture.withScript(attacks,"test:replace","""
   return {run=function(c)
    return api.perform('create_card',{definition='test:new_weapon',zone='play_area'},function(r) return api.finish() end)
   end,conditions={attack=function(c) return c.event.values.data and c.event.values.data.origin=='attack' end}}
   """);
  attacks=card(attacks,"test:old_weapon",CardDefinition.Type.ITEM,Map.of(),Map.of("attack_finished",listener("test:old_finish",true,true)));
  attacks=card(attacks,"test:new_weapon",CardDefinition.Type.ITEM,Map.of(),Map.of("attack_finished",listener("test:new_finish",false,true)));
  attacks=card(attacks,"test:reactor",CardDefinition.Type.CREATURE,Map.of(),Map.of("damage_resolved",new CardDefinition.Listener("test:replace","run","attack","",Set.of(Battle.Zone.PLAY_AREA),true,false,0)));
  attacks=card(attacks,"test:start_reactor",CardDefinition.Type.CREATURE,Map.of(),Map.of("attack_started",new CardDefinition.Listener("test:replace","run","","",Set.of(Battle.Zone.PLAY_AREA),true,false,0)));final var attackRules=attacks;
  checks.run("attacks: captured last-known observer finishes after weapon breaks with causal amount",()->{
   var f=new CardDesignAcceptance(attackRules);var weapon=f.e.cards.create("test:old_weapon",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(5, null, null, null));f.e.drain();line(f);BattleEquipment.position(f.e,A,f.e.state.cards.values().stream().filter(c->c.definition.id().equals("test:old_weapon")).findFirst().orElseThrow(),f.e.card(hero(f,A)).pose);new BattleAttacks(f.e).attack(hero(f,A),hero(f,B),true,r->{});f.e.drain();equal(1,token(f,A,"test:finished"));equal(5,f.e.card(weapon.card()).attack);
  });
  checks.run("attacks: replacement during damage cannot steal the committed weapon's completion",()->{
   var f=new CardDesignAcceptance(attackRules);f.e.cards.create("test:old_weapon",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(5, null, null, null));f.e.cards.create("test:reactor",A,Battle.Zone.PLAY_AREA,false);f.e.drain();line(f);BattleEquipment.position(f.e,A,f.e.state.cards.values().stream().filter(c->c.definition.id().equals("test:old_weapon")).findFirst().orElseThrow(),f.e.card(hero(f,A)).pose);new BattleAttacks(f.e).attack(hero(f,A),hero(f,B),true,r->{});f.e.drain();equal(1,token(f,A,"test:finished"));equal(0,token(f,A,"test:late"));equal(25,f.e.card(hero(f,B)).health);
  });
  checks.run("attacks: new unequipped item before resolution does not interrupt the equipped weapon",()->{
   var f=new CardDesignAcceptance(attackRules);f.e.cards.create("test:old_weapon",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(5, null, null, null));f.e.cards.create("test:start_reactor",A,Battle.Zone.PLAY_AREA,false);f.e.drain();line(f);BattleEquipment.position(f.e,A,f.e.state.cards.values().stream().filter(c->c.definition.id().equals("test:old_weapon")).findFirst().orElseThrow(),f.e.card(hero(f,A)).pose);new BattleAttacks(f.e).attack(hero(f,A),hero(f,B),true,r->equal("applied",r.get("status")));f.e.drain();equal(0,token(f,A,"test:skipped"));equal(1,token(f,A,"test:finished"));equal(0,token(f,A,"test:late"));equal(25,f.e.card(hero(f,B)).health);
  });
  var dying=BattleFixture.withScript(base,"test:dying_finish","""
   return function(c)
    if c.event.card.type~='creature' or c.event.values.attack~=5 or c.source_at_trigger.type~='creature' or #c.event.values.results~=2 then error('Lost departed attacker snapshot') end
    return api.perform('change_resource',{resource='token',token='test:dying_finished',operation='add',value=1},function(r) return api.finish() end)
   end
   """);
  dying=card(dying,"test:dying_attacker",CardDefinition.Type.CREATURE,Map.of(),Map.of("attack_finished",listener("test:dying_finish",true,true)));final var dyingRules=dying;
  checks.run("attacks: attacker killed by retaliation retains the committed public subject and results",()->{
   var f=new CardDesignAcceptance(dyingRules);var attacker=f.e.cards.create("test:dying_attacker",A,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(5, null, null, null));var defender=f.e.cards.create("test:dying_attacker",B,Battle.Zone.PLAY_AREA,false,new EffectRuntime.InitialCharacteristics(8, 8, null, null));f.e.drain();f.e.card(hero(f,A)).pose=new BoardGeometry.Pose(-90,90,0);f.e.card(hero(f,B)).pose=new BoardGeometry.Pose(90,-90,0);f.e.card(attacker.card()).pose=new BoardGeometry.Pose(0,0,0);f.e.card(defender.card()).pose=new BoardGeometry.Pose(0,-30,0);
   new BattleAttacks(f.e).attack(attacker.card(),defender.card(),true,r->{});f.e.drain();equal(Battle.Zone.VOID,f.e.card(attacker.card()).zone);equal(3,f.e.card(defender.card()).health);equal(1,token(f,A,"test:dying_finished"));
  });

 }
}
