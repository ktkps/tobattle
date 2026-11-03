package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.MinecraftBattleContent;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;

/** Generic continuous-effect contracts. No release card or release script is used. */
public final class ContinuousAcceptance {
 private ContinuousAcceptance() {}
 private static BattleState.Card source(CardDesignAcceptance f){return f.e.cards.initial(A,f.e.content.card("test:until_end"),Battle.Zone.PLAY_AREA,new BoardGeometry.Pose(0,0,0));}
 private static void activate(CardDesignAcceptance f,BattleState.Card source,String program){f.run(source,"test:"+program,null);}
 private static void boundary(CardDesignAcceptance f,EffectRuntime.Edge edge){f.e.modifiers.boundary(edge);f.e.settle();f.e.drain();}
 public static void run(Checks checks,Path project) throws java.io.IOException {
  var base=MinecraftBattleContent.load(new PackResources(project.resolve("testing/design-fixtures")));
  var content=BattleFixture.withScript(base,"test:select","""
   return {run=function(c)
    local effects={}
    if c.resources.energy<3 then return effects end
    for _,card in ipairs(c.objects) do
     if card.controller==c.actor and card.zone=='play_area' and card.type=='creature' then
      effects[#effects+1]={key='strength',target=card.ref,property='attack',operation='add',value=2}
      effects[#effects+1]={key='speed',target=card.ref,property='entry_attack_allowed',operation='grant',value=true}
     end
    end
    return effects
   end}
   """);
  for(var entry:Map.of("until_end","{kind='turn_end'}","until_start","{kind='boundary',participant=c.actor_ref,edge='turn_start',count=1}","linked","{kind='source',source_zones={'play_area'}}").entrySet())
   content=BattleFixture.withScript(content,"test:"+entry.getKey(),"return function(c) return api.perform('provide_modifiers',{program='test:select',duration="+entry.getValue()+"},function(r) return api.finish() end) end");
  final var rules=content;
  checks.run("continuous: conditional numeric and boolean effects follow current membership",()->{
   var f=new CardDesignAcceptance(rules);var caster=source(f);var first=f.card("club",A,Battle.Zone.PLAY_AREA);int original=first.attack;activate(f,caster,"until_end");equal(original,first.attack);check(!first.entryAttackAllowed,"Condition ignored");
   f.e.state.players.get(A).energy=3;f.e.settle();equal(original+2,first.attack);check(first.entryAttackAllowed,"Boolean grant missing");
   var later=f.e.cards.create("tobattle_catalog:club",A,Battle.Zone.PLAY_AREA,false);f.e.drain();equal(original+2,f.e.card(later.card()).attack);
   var enemy=f.card("club",B,Battle.Zone.PLAY_AREA);equal(original,enemy.attack);f.e.cards.control(enemy.id,A);f.e.drain();equal(original+2,enemy.attack);
   f.e.cards.transform(first.id,"tobattle_catalog:training_blade");f.e.drain();equal(rules.card("tobattle_catalog:training_blade").attack(),first.attack);check(!first.entryAttackAllowed,"Grant survived type change");
   f.e.state.players.get(A).energy=1;f.e.settle();equal(original,f.e.card(later.card()).attack);check(!enemy.entryAttackAllowed,"False condition retained grant");
  });
  checks.run("continuous: copies recalculate provider contributions instead of inheriting another side's aura",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);int original=unit.attack;activate(f,caster,"until_end");
   var own=f.e.cards.copy(unit.id,A,Battle.Zone.PLAY_AREA,false);f.e.drain();equal(original+2,f.e.card(own.card()).attack);
   var enemy=f.e.cards.copy(unit.id,B,Battle.Zone.PLAY_AREA,false);f.e.drain();equal(original,f.e.card(enemy.card()).attack);check(!f.e.card(enemy.card()).entryAttackAllowed,"Copied derived speed");
   f.e.cards.returned(unit.id);f.e.drain();equal(original,unit.attack);equal(Battle.Zone.HAND,unit.zone);
   f.e.cards.move(unit.id,Battle.Zone.PLAY_AREA,false,"TEST");f.e.drain();equal(original+2,unit.attack);
  });
  checks.run("continuous: turn effect keeps its original source and actor after departure transformation and control",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);int original=unit.attack;activate(f,caster,"until_end");
   f.e.cards.control(caster.id,B);f.e.cards.transform(caster.id,"tobattle_catalog:training_blade");f.e.drain();equal(original+2,unit.attack);
   f.e.destroy(caster.id);f.e.drain();equal(original+2,unit.attack);equal(1,f.e.state.providers.size());equal(caster.id,f.e.state.providers.values().iterator().next().source());equal(A,f.e.state.providers.values().iterator().next().actor());
   boundary(f,EffectRuntime.Edge.TURN_END);equal(original,unit.attack);equal(0,f.e.state.providers.size());
  });
  checks.run("continuous: source duration ends when source leaves its declared zone",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);int original=unit.attack;activate(f,caster,"linked");equal(original+2,unit.attack);
   f.e.cards.move(caster.id,Battle.Zone.DISCARD,false,"TEST");f.e.drain();equal(original,unit.attack);equal(0,f.e.state.providers.size());
   f.e.cards.move(caster.id,Battle.Zone.PLAY_AREA,false,"TEST");f.e.drain();equal(original,unit.attack);
  });
  checks.run("continuous: boundary lifetime survives battle-state copy and counts the named participant",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);int original=unit.attack;activate(f,caster,"until_start");
   var e=new BattleExecution(f.e.id,rules,f.e.runtime,f.e.state.copy(),new ArrayList<>(),new EffectRuntime.Work());e.state.active=B;e.modifiers.boundary(EffectRuntime.Edge.TURN_START);e.settle();e.drain();equal(original+2,e.card(unit.id).attack);
   e.state.active=A;e.modifiers.boundary(EffectRuntime.Edge.TURN_START);e.settle();e.drain();equal(original,e.card(unit.id).attack);equal(0,e.state.providers.size());equal(original+2,unit.attack);
  });
  checks.run("continuous: repeated registration has independent identity and explicit removal",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);int original=unit.attack;
   activate(f,caster,"until_end");long first=f.e.state.providers.keySet().iterator().next();activate(f,caster,"until_end");equal(2,f.e.state.providers.size());equal(original+4,unit.attack);
   check(f.e.modifiers.remove(first),"Could not remove provider");f.e.settle();equal(original+2,unit.attack);boundary(f,EffectRuntime.Edge.TURN_END);equal(original,unit.attack);
  });
  checks.run("continuous: provider ordering survives a target leaving and reentering the selector",()->{
   var f=new CardDesignAcceptance(rules);f.e.state.players.get(A).energy=3;var caster=source(f);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);activate(f,caster,"until_end");
   f.e.modifiers.add(unit.id,unit.id,EffectRuntime.Property.ATTACK,EffectRuntime.Operation.SET,7,EffectRuntime.Term.permanent(),false);f.e.settle();equal(7,unit.attack);
   f.e.state.players.get(A).energy=1;f.e.settle();equal(7,unit.attack);f.e.state.players.get(A).energy=3;f.e.settle();equal(7,unit.attack);
  });
  checks.run("continuous: pure selector cannot execute mutations",()->{
   var bad=BattleFixture.withScript(rules,"test:bad_selector","return function(c) return api.perform('damage',{targets={{target=c.hero,amount=5}}},function(r) return {} end) end");
   bad=BattleFixture.withScript(bad,"test:bad_provider","return function(c) return api.perform('provide_modifiers',{program='test:bad_selector',duration={kind='turn_end'}},function(r) return api.finish() end) end");
   var f=new CardDesignAcceptance(bad);var caster=source(f);rejects(()->activate(f,caster,"bad_provider"),"test:bad_selector");equal(30,f.e.card(f.e.state.players.get(A).hero).health);
  });
 }
}
