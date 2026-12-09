package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.core.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

final class CompositionTests {
    static void run(Checks c, BattleContent content) {
        c.run("counter secret: paid spell body is stopped without refund", () -> {
            try(var f=new BattleFixture(content,List.of("tobattle_catalog:counter"),List.of("tobattle_catalog:bolt"),20)) {
                f.play(A,"tobattle_catalog:counter");f.end();long spell=f.find(B,"tobattle_catalog:bolt",Battle.Zone.HAND);
                f.play(B,spell,f.view(A).hero());equal(40,f.heroHealth(A));equal(16,f.view(B).resources().get("energy"));
                check(f.view(B).cards().stream().noneMatch(card->card.id()==spell),"Stopped spell did not reach VOID");
            }
        });
        c.run("secret check: duplicate refuses before payment", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:counter","tobattle_catalog:counter")) {
                f.play(A,"tobattle_catalog:counter");long revision=f.battle.revision();int energy=f.view(A).resources().get("energy");
                equal(Battle.Status.REFUSED,f.battle.play(A,f.find(A,"tobattle_catalog:counter",Battle.Zone.HAND),revision).status());
                equal(revision,f.battle.revision());equal(energy,f.view(A).resources().get("energy"));
            }
        });
        c.run("chronomancy: higher existing cap is preserved while energy becomes ten", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:chronomancy")) {f.play(A,"tobattle_catalog:chronomancy");
                equal(10,f.view(A).resources().get("maximum_energy"));equal(10,f.view(A).resources().get("energy"));equal(20,f.view(A).resources().get("energy_cap"));}
        });
        c.run("three volleys: authored card emits three public projectile impacts",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:pings")){
                f.events.clear();f.play(A,"tobattle_catalog:pings");equal(37,f.heroHealth(B));
                for(var viewer:List.of(A,B)){
                    var impacts=f.events.stream().filter(e->e.viewers().contains(viewer)).map(e->e.projections().get(viewer)).filter(change->change.kind()==BattleChange.Kind.DAMAGE_APPLIED).toList();
                    equal(3,impacts.size());for(var impact:impacts){check(impact.health().visual()!=null,"Authored volley has no travel metadata");equal(EffectVisual.Kind.PROJECTILE,impact.health().visual().kind());}
                }
            }
        });
        c.run("frost: authored area freeze activates snowflake on enemy hero",()->{
            try(var f=new BattleFixture(content,"tobattle_catalog:freeze_all")){
                f.play(A,"tobattle_catalog:freeze_all");var hero=f.card(A,f.view(B).hero());
                check(hero.face().keywords().stream().anyMatch(k->k.tag().equals("tobattle:sleeping")&&k.active(hero.visibleStats())),"Frost has no active public snowflake");
            }
        });
        c.run("freeze: DENY stops a forced attack until caster next start", () -> {
            try(var f=new BattleFixture(content,List.of("tobattle:angry_pig","tobattle:force_attack"),List.of("tobattle_catalog:freeze"),20)) {
                f.play(A,"tobattle:angry_pig");long unit=f.find(A,"tobattle:angry_pig",Battle.Zone.PLAY_AREA);f.battle.arrange(Map.of(unit,new BoardGeometry.Pose(0,0,0),f.view(B).hero(),new BoardGeometry.Pose(0,-30,0)));f.end();equal(40-content.card("tobattle:angry_pig").attack(),f.heroHealth(B));
                f.play(B,"tobattle_catalog:freeze",unit);check(f.card(A,unit).visibleStats().tags().contains("tobattle:sleeping"),"Frozen public marker missing");f.end();f.play(A,"tobattle:force_attack",unit);equal(40-content.card("tobattle:angry_pig").attack(),f.heroHealth(B));f.end();equal(40-content.card("tobattle:angry_pig").attack(),f.heroHealth(B));
                equal(true,f.card(A,unit).visibleStats().attackAllowed());
                check(!f.card(A,unit).visibleStats().tags().contains("tobattle:sleeping"),"Frozen marker outlived the restriction");
            }
        });
        c.run("fatigue: one remaining card means one received card then one fatigue", () -> {
            try(var f=new BattleFixture(content,List.of("tobattle_catalog:draw_two"),List.of(),1)) {
                f.play(A,"tobattle_catalog:draw_two");equal(39,f.heroHealth(A));equal(1L,f.events.stream().filter(e->e.kind()==BattleChange.Kind.FATIGUE).count());
                equal(6L,f.view(A).cards().stream().filter(card->card.controller().equals(A)&&card.zone()==Battle.Zone.HAND).count());
            }
        });
        c.run("ordinary return: acquired buffs removed without preserve flag", () -> {
            var pack=withScript(content,"test:return_default","return function(c) for _,u in ipairs(c.objects) do if u.controller==c.actor and u.type=='creature' and u.zone=='play_area' then return api.perform('return_card',{target=u.ref},function(r) return api.finish() end) end end return api.finish() end");
            try(var f=new BattleFixture(pack,"tobattle_catalog:club","tobattle_catalog:small_blessing","test:return_default")) {
                f.play(A,"tobattle_catalog:club");long unit=f.find(A,"tobattle_catalog:club",Battle.Zone.PLAY_AREA);f.play(A,"tobattle_catalog:small_blessing",unit);f.play(A,"test:return_default");
                equal(Battle.Zone.HAND,f.card(A,unit).zone());equal(content.card("tobattle_catalog:club").attack(),f.card(A,unit).visibleStats().attack());equal(content.card("tobattle_catalog:club").attack(),f.card(A,unit).visibleStats().attack());
            }
        });
        c.run("VOID: bound grant ends but independent delayed program survives", () -> {
            var pack=withScript(content,"test:late_bonus","""
                return {run=function(c) return api.perform('damage',{targets={{target=c.hero,amount=1}}},function(hit)
                    return api.perform('subscribe',{key='later',event='turn_step',handler='later',condition='enemy_end',card_bound=false,once=true},function(s) return api.finish() end)
                end) end,
                conditions={enemy_end=function(c) return c.event.values.participant~=c.actor and c.event.values.step=='end_effects' and c.event.values.edge=='after' end},
                handlers={later=function(c) return api.perform('damage',{targets={{target=c.hero,amount=1}}},function(hit) return api.finish() end) end}}
                """);
            var definitions=new LinkedHashMap<>(pack.cards());var old=definitions.get("test:late_bonus");
            definitions.put(old.id(),new CardDefinition(old.id(),old.type(),old.cost(),old.attack(),old.maxHealth(),old.durability(),CardDefinition.Departure.VOID,old.tags(),old.name(),old.description(),old.programs(),old.listeners(),old.data(),old.properties(),false,true,old.continuousAccess(),old.collectible()));
            try(var f=new BattleFixture(new BattleContent(definitions,pack.programs()),"tobattle_catalog:frost","test:late_bonus")) {
                f.play(A,"tobattle_catalog:frost");f.play(A,"test:late_bonus");equal(36,f.heroHealth(A));f.end();f.end();equal(35,f.heroHealth(A));
            }
        });
        c.run("granted spell behavior: bonus remains on deferred hit from DISCARD", () -> {
            var pack=withScript(content,"test:discard_bonus","""
                return {run=function(c) return api.perform('damage',{targets={{target=c.hero,amount=1}}},function(hit)
                    return api.perform('subscribe',{key='later',event='turn_step',handler='later',condition='enemy_end',card_bound=false,once=true},function(s) return api.finish() end)
                end) end,
                conditions={enemy_end=function(c) return c.event.values.participant~=c.actor and c.event.values.step=='end_effects' and c.event.values.edge=='after' end},
                handlers={later=function(c) return api.perform('damage',{targets={{target=c.hero,amount=1}}},function(hit) return api.finish() end) end}}
                """);
            try(var f=new BattleFixture(pack,"tobattle_catalog:frost","test:discard_bonus")) {
                f.play(A,"tobattle_catalog:frost");f.play(A,"test:discard_bonus");equal(36,f.heroHealth(A));f.end();f.end();equal(32,f.heroHealth(A));
            }
        });
        c.run("formula: damage 5 times 2 minus 3 equals 7", () -> {
            var pack=withScript(content,"test:formula","""
                return {run=function(c)
                    return api.perform('subscribe',{key='double',event='action_outgoing',handler='double'},function(a)
                        return api.perform('subscribe',{key='armor',event='action_incoming',handler='armor'},function(b)
                            return api.perform('damage',{targets={{target=c.hero,amount=5}}},function(r)
                                assert(r.results[1].amount==7); return api.finish()
                            end)
                        end)
                    end)
                end,handlers={double=function(c) return {amount=c.intent.amount*2} end,
                    armor=function(c) return {amount=math.max(0,c.intent.amount-3)} end}}
                """);
            try(var f=new BattleFixture(pack,"test:formula")){f.play(A,"test:formula");equal(33,f.heroHealth(A));}
        });
        c.run("formula: heal 5 plus 2 converts, damage doubles, armor 3 gives 11", () -> {
            var pack=withScript(content,"test:conversion_formula","""
                return {run=function(c)
                    return api.perform('subscribe',{key='heal',event='action_outgoing',handler='heal'},function(a)
                    return api.perform('subscribe',{key='damage',event='action_outgoing',handler='damage'},function(b)
                    return api.perform('subscribe',{key='replace',event='action_replace',handler='replace'},function(d)
                    return api.perform('subscribe',{key='armor',event='action_incoming',handler='armor'},function(e)
                        return api.perform('heal',{target=c.hero,amount=5},function(r) assert(r.results[1].amount==11); return api.finish() end)
                    end) end) end) end)
                end,handlers={
                    heal=function(c) if c.intent.kind~='heal' then return {applies=false} end return {amount=c.intent.amount+2} end,
                    damage=function(c) if c.intent.kind~='damage' then return {applies=false} end return {amount=c.intent.amount*2} end,
                    replace=function(c) if c.intent.kind~='heal' then return {applies=false} end return {kind='damage'} end,
                    armor=function(c) return {amount=math.max(0,c.intent.amount-3)} end}}
                """);
            try(var f=new BattleFixture(pack,"test:conversion_formula")){f.play(A,"test:conversion_formula");equal(29,f.heroHealth(A));}
        });
        c.run("reservation: shared shield spent once across repeated group target", () -> {
            var pack=withScript(content,"test:reserve","""
                return {state={shield={type='integer',default=5}},run=function(c)
                    return api.perform('subscribe',{key='shield',event='action_incoming',handler='shield'},function(s)
                        return api.perform('damage',{targets={{target=c.hero,amount=4},{target=c.hero,amount=4}}},function(d)
                            assert(d.results[1].amount==0); assert(d.results[2].amount==3)
                            return api.perform('read_state',{},function(r) assert(r.values.shield==0); return api.finish() end)
                        end)
                    end)
                end,handlers={shield=function(c)
                    local used=math.min(c.state.shield,c.intent.amount)
                    return {amount=c.intent.amount-used,reserve={set={shield=c.state.shield-used}}}
                end}}
                """);
            try(var f=new BattleFixture(pack,"test:reserve")){f.play(A,"test:reserve");equal(37,f.heroHealth(A));}
        });
        c.run("group: simultaneous lethal heroes produces draw and no continuation", () -> {
            var pack=withScript(content,"test:draw_game","""
                return function(c)
                    local hits={}
                    for _,card in ipairs(c.objects) do if card.type=='hero' and card.zone=='play_area' then hits[#hits+1]={target=card.ref,amount=100} end end
                    return api.perform('damage',{targets=hits},function(r) error('continuation after terminal result') end)
                end
                """);
            try(var f=new BattleFixture(pack,"test:draw_game")){f.play(A,"test:draw_game");equal(Battle.Stage.FINISHED,f.view(A).stage());equal(true,f.view(A).draw());equal(null,f.view(A).winner());}
        });
        c.run("direct health: bypasses absorption and is not a damage event", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:absorb_five","tobattle_catalog:life_tap")) {
                f.play(A,"tobattle_catalog:absorb_five"); f.events.clear(); f.play(A,"tobattle_catalog:life_tap"); equal(39,f.heroHealth(A));
                check(f.events.stream().noneMatch(e->e.kind()==BattleChange.Kind.DAMAGE_APPLIED),"Direct health became damage");
            }
        });
        c.run("life group: normal departure respects ASH and frees slots before death hooks", () -> {
            var cards=new LinkedHashMap<>(content.cards());var programs=new LinkedHashMap<>(content.programs());
            programs.put("test:death_probe",new BattleContent.Program("test:death_probe","""
                return function(c) return api.perform('query_cards',{participant=c.actor_ref},function(q)
                    for _,card in ipairs(q.cards) do assert(card.type~='creature') end
                    return api.perform('change_resource',{resource='token',token='test:deaths',operation='add',value=1},function(r) return api.finish() end)
                end) end
                """));
            cards.put("test:dying",new CardDefinition("test:dying",CardDefinition.Type.CREATURE,0,1,2,0,CardDefinition.Departure.ASH,java.util.Set.of("tobattle:melee"),"dying","",Map.of(CardDefinition.Hook.DEATH,"test:death_probe"),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));
            var pack=withScript(new BattleContent(cards,programs),"test:kill_group","""
                return function(c) return api.perform('create_card',{definition='test:dying',zone='play_area'},function(a)
                    return api.perform('create_card',{definition='test:dying',zone='play_area'},function(b)
                        return api.perform('destroy_group',{targets={a.card,b.card},departure='default'},function(r) return api.finish() end)
                    end)
                end) end
                """);
            try(var f=new BattleFixture(pack,"test:kill_group")) {
                f.play(A,"test:kill_group");equal(2,f.view(A).resources().get("token:test:deaths"));
                equal(2L,f.view(A).cards().stream().filter(card->"test:dying".equals(card.visibleDefinition())&&card.zone()==Battle.Zone.ASH).count());
            }
        });
        c.run("copy: remaining duration expires in hand without restarting clock", () -> {
            try(var f=new BattleFixture(content,"tobattle_lab:chronicle","tobattle_lab:copy")) {
                f.play(A,"tobattle_lab:chronicle"); f.end();f.end();long unit=f.find(A,"tobattle_lab:chronicle",Battle.Zone.PLAY_AREA);
                equal(2,f.card(A,unit).visibleStats().attack());f.play(A,"tobattle_lab:copy",unit);long copy=f.find(A,"tobattle_lab:chronicle",Battle.Zone.HAND);
                check(copy!=unit,"Copy reused ID");equal(f.card(A,unit).visibleStats().attack(),f.card(A,copy).visibleStats().attack());
                f.end();f.end();equal(4,f.card(A,unit).visibleStats().maximumHealth());equal(4,f.card(A,copy).visibleStats().maximumHealth());
            }
        });
        c.run("control plus copy: same deadline, independent identities", () -> {
            try(var f=new BattleFixture(content,List.of("tobattle_lab:borrow"),List.of("tobattle_catalog:useless"),20)) {
                f.end();f.play(B,"tobattle_catalog:useless");long enemy=f.find(B,"tobattle_catalog:useless",Battle.Zone.PLAY_AREA);f.end();
                f.play(A,"tobattle_lab:borrow",enemy);long copy=f.find(A,"tobattle_catalog:useless",Battle.Zone.HAND);
                equal(A,f.card(A,enemy).controller());equal(content.card("tobattle_catalog:useless").attack()+2,f.card(A,enemy).visibleStats().attack());equal(content.card("tobattle_catalog:useless").attack()+2,f.card(A,copy).visibleStats().attack());
                f.end();f.end();equal(content.card("tobattle_catalog:useless").attack(),f.card(A,enemy).visibleStats().attack());equal(content.card("tobattle_catalog:useless").attack(),f.card(A,copy).visibleStats().attack());
            }
        });
        c.run("cost: clamped after every entry, 0 minus 1 plus 1 equals 1", () -> {
            var pack=withScript(content,"test:cost","""
                return function(c) return api.perform('change_card',{target=c.source,property='cost',operation='add',value=-1},function(a)
                    return api.perform('change_card',{target=c.source,property='cost',operation='add',value=1},function(b) return api.finish() end)
                end) end
                """);
            try(var f=new BattleFixture(pack,"test:cost")){f.play(A,"test:cost");equal(1,f.card(A,f.find(A,"test:cost",Battle.Zone.PLAY_AREA)).face().cost());}
        });
        c.run("properties: chronological SET permits future ADD", () -> {
            var pack=withScript(content,"test:set","""
                return function(c) return api.perform('create_card',{definition='tobattle_catalog:llama',zone='play_area'},function(u)
                    return api.perform('change_card',{target=u.card,property='attack',operation='add',value=5},function(a)
                    return api.perform('change_card',{target=u.card,property='attack',operation='set',value=1},function(b)
                    return api.perform('change_card',{target=u.card,property='attack',operation='add',value=2},function(d) return api.finish() end)
                    end) end)
                end) end
                """);
            try(var f=new BattleFixture(pack,"test:set")){f.play(A,"test:set");equal(3,f.card(A,f.find(A,"tobattle_catalog:llama",Battle.Zone.PLAY_AREA)).visibleStats().attack());}
        });
        c.run("randomness: identical seed and commands yield same target health", () -> {
            try(var a=new BattleFixture(content,"tobattle_catalog:pings");var b=new BattleFixture(content,"tobattle_catalog:pings")) {
                a.play(A,"tobattle_catalog:pings");b.play(A,"tobattle_catalog:pings");equal(a.heroHealth(B),b.heroHealth(B));equal(37,a.heroHealth(B));
            }
        });
        c.run("terminal: either participant can surrender during opening and late mulligans cannot resume it",()->{
            for(var actor:List.of(A,B)){
                var deck=Collections.nCopies(20,"tobattle:basic_energy");
                var battle=new Battle(content,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,"tobattle_lab:hero",deck),new Battle.Participant(B,"tobattle_lab:hero",deck),12345);
                try{
                    equal(Battle.Status.APPLIED,battle.surrender(actor,battle.revision()).status());equal(actor.equals(A)?B:A,battle.view(A).winner());equal(Battle.Stage.FINISHED,battle.view(A).stage());
                    long revision=battle.revision();equal(Battle.Status.REFUSED,battle.mulligan(A,false,revision).status());equal(Battle.Status.REFUSED,battle.surrender(B,revision).status());equal(revision,battle.revision());
                }finally{battle.close();}
            }
        });
        c.run("terminal: surrender during choice cancels waiting and all late responses", () -> {
            var pack=withScript(content,"test:surrender_wait","return function(c) return api.perform('choose',{options={c.hero}},function(r) error('late execution') end) end");
            try(var f=new BattleFixture(pack,"test:surrender_wait")) {
                f.applied(f.battle.play(A,f.find(A,"test:surrender_wait",Battle.Zone.HAND),f.battle.revision()));var token=f.battle.pending().token();
                f.applied(f.battle.surrender(B,f.battle.revision()));equal(A,f.view(A).winner());equal(null,f.battle.pending());
                equal(Battle.Status.REFUSED,f.battle.choose(A,token,f.battle.revision(),List.of(0),false).status());
            }
        });
        c.run("command: stale revision never changes state", () -> {
            try(var f=new BattleFixture(content)) {f.applied(f.battle.sacrifice(A,f.find(A,"tobattle:basic_energy",Battle.Zone.HAND),f.battle.revision()));long revision=f.battle.revision();
                equal(Battle.Status.REFUSED,f.battle.endTurn(A,0).status());equal(revision,f.battle.revision());equal(A,f.view(A).activePlayer());}
        });
    }
}
