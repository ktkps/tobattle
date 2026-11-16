package com.ktkps.tobattle.core;
import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.content.*;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.EffectRuntime.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.A;
import static com.ktkps.tobattle.core.CardDesignAcceptance.B;
/** Independent contracts of shared tools, with no dependency on the retired directional card set. */
public final class EffectToolsAcceptance {
 public static void main(String[] args)throws Exception{
  var root=Path.of(args[0]);var checks=new Checks();var base=MinecraftBattleContent.load(new PackResources(root.resolve("testing/design-fixtures")));var programs=new HashMap<>(base.programs());
  programs.put("test:return_once",new BattleContent.Program("test:return_once", """
   return {api_version=4,state={used={type='boolean',default=false}},run=function(c)
    if c.state.used then return api.finish() end
    return api.perform('write_state',{revision=c.state_revision,set={used=true}},function()
     return api.perform('restore_card',{target=c.source,current=1},function() return api.finish() end)
    end)
   end}
   """));
  programs.put("test:detached",new BattleContent.Program("test:detached", """
   return {api_version=4,run=function(c)
    return api.perform('subscribe',{key='delayed',event='test:pulse',handler='fire',once=true,card_bound=false},function() return api.finish() end)
   end,handlers={fire=function(c) return api.perform('change_card',{target=c.hero,property='armor',operation='add',value=1},function() return api.finish() end) end}}
   """));
  var definitions=new HashMap<>(base.cards());definitions.put("tobattle_catalog:tool_subject",new CardDefinition("tobattle_catalog:tool_subject",CardDefinition.Type.CREATURE,0,3,6,0,CardDefinition.Departure.DEFAULT,Set.of(),"Subject","",Map.of(CardDefinition.Hook.DEATH,"test:return_once"),Map.of(),Map.of("tobattle:initial_armor",4),new ProgramData.Schema(Map.of()),false,true,Access.OWN,false));var content=new BattleContent(definitions,programs);
  checks.run("shared tools: restore retains identity, scalar maximum and single-use state",()->{
   var f=new CardDesignAcceptance(content);var c=f.card("tool_subject",A,Battle.Zone.PLAY_AREA);f.e.modifiers.add(c.id,c.id,Property.MAXIMUM_HEALTH,Operation.ADD,2,Term.permanent(),false);f.e.modifiers.refresh();long form=c.form;int count=f.e.state.cards.size();f.e.destroy(c.id);equal(Outcome.SKIPPED,f.e.cards.move(c.id,Battle.Zone.PLAY_AREA,false,"MOVE").outcome());f.e.drain();equal(Battle.Zone.PLAY_AREA,c.zone);equal(1,c.health);equal(8,c.maximumHealth);equal(form,c.form);equal(count,f.e.state.cards.size());f.e.destroy(c.id);f.e.drain();equal(Battle.Zone.VOID,c.zone);equal(Outcome.SKIPPED,f.e.cards.restore(c.id,1).outcome());
  });
  checks.run("shared tools: source policy disables own death effects and blocks new modifiers",()->{
   var f=new CardDesignAcceptance(content);var c=f.card("tool_subject",A,Battle.Zone.PLAY_AREA);f.e.cards.configureEffects(c.id,false,false,true,true);equal(Outcome.SKIPPED,f.e.modifiers.add(c.id,c.id,Property.ATTACK,Operation.ADD,2,Term.permanent(),false).outcome());f.e.destroy(c.id);f.e.drain();equal(Battle.Zone.VOID,c.zone);equal(0L,c.pendingDeath);
  });
  checks.run("shared tools: detached once-only reaction survives source policy",()->{
   var f=new CardDesignAcceptance(content);var c=f.card("tool_subject",A,Battle.Zone.PLAY_AREA);f.run(c,"test:detached",null);f.e.cards.configureEffects(c.id,false,false,true,true);f.e.publish(f.e.fact("test:pulse",c,null,null,"TEST",0,Map.of()));f.e.drain();equal(1,f.e.card(f.e.state.players.get(A).hero).armor);f.e.publish(f.e.fact("test:pulse",c,null,null,"TEST",0,Map.of()));f.e.drain();equal(1,f.e.card(f.e.state.players.get(A).hero).armor);
  });
  checks.run("shared tools: intrinsic armor is spent and copied without refilling",()->{
   var f=new CardDesignAcceptance(content);var c=f.card("tool_subject",A,Battle.Zone.PLAY_AREA);f.e.applyDamage(List.of(new Hit(c.id,2,0,Map.of(DamageType.KEY,"physical"))));f.e.drain();equal(3,c.armor);f.e.modifiers.refresh();equal(3,c.armor);var copy=f.e.cards.copy(c.id,A,Battle.Zone.HAND,false);f.e.drain();equal(3,f.e.card(copy.card()).armor);
  });
  checks.run("shared tools: source capacity follows controller and ends on departure",()->{
   var f=new CardDesignAcceptance(content);var c=f.card("tool_subject",A,Battle.Zone.PLAY_AREA);f.e.resourceModifiers.add(c.id,Resource.CREATURE_LIMIT,1,A,true,false,new Term(Duration.SOURCE,null,null,0,Set.of(Battle.Zone.PLAY_AREA)));equal(5,f.e.state.players.get(A).creatureLimit);f.e.cards.control(c.id,B);f.e.drain();equal(4,f.e.state.players.get(A).creatureLimit);equal(5,f.e.state.players.get(B).creatureLimit);f.e.cards.move(c.id,Battle.Zone.HAND,false,"MOVE");f.e.drain();equal(4,f.e.state.players.get(B).creatureLimit);
  });
  checks.run("shared tools: random values use repeatable copied state",()->{var a=new CardDesignAcceptance(content);var b=new CardDesignAcceptance(content);var pool=List.<Object>of("one","two","three");equal(a.e.random.sampleValues(pool,3,false),b.e.random.sampleValues(pool,3,false));equal(a.e.state.randomHistory,a.e.state.copy().randomHistory);});
  checks.finish(root.resolve("build/reports/effectToolsAcceptance"));
 }
}
