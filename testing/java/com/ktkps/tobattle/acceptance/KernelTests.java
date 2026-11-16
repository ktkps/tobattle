package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.core.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

final class KernelTests {
    static void run(Checks c, BattleContent content) {
        c.run("host vitals: initial hero health survives authoritative recalculation and terminal capture", () -> {
            var pack=withScript(content,"test:world_lethal","return function(c) return api.perform('damage',{targets={{target=c.hero,amount=999}}},function(r) return api.finish() end) end");
            var cards=java.util.stream.IntStream.range(0,12).mapToObj(i->new Battle.CardPrint("test:world_lethal",CardFinish.STANDARD.id())).toList();
            var battle=new Battle(pack,new com.ktkps.tobattle.scripting.LuaEffectRuntime(),new Battle.Participant(A,new Battle.CardPrint("tobattle_lab:hero",CardFinish.STANDARD.id()),cards,new Battle.HeroVitals(7,17)),new Battle.Participant(B,new Battle.CardPrint("tobattle_lab:hero",CardFinish.STANDARD.id()),cards,new Battle.HeroVitals(30,50)),42);
            try {
                equal(7,battle.heroHealth(A));equal(30,battle.heroHealth(B));
                battle.mulligan(A,false,battle.revision());battle.mulligan(B,false,battle.revision());
                var hero=battle.view(A).cards().stream().filter(card->card.id()==battle.view(A).hero()).findFirst().orElseThrow();equal(17,hero.visibleStats().maximumHealth());equal(7,hero.visibleStats().health());
                long card=battle.view(A).cards().stream().filter(ca->ca.zone()==Battle.Zone.HAND&&ca.controller().equals(A)).findFirst().orElseThrow().id();
                equal(Battle.Status.APPLIED,battle.play(A,card,battle.revision()).status());equal(Battle.Stage.FINISHED,battle.view(A).stage());check(battle.heroHealth(A)<=0,"Lethal hero health was lost");equal("LETHAL",battle.endingReason());
                equal(Battle.Status.REFUSED,battle.surrender(B,battle.revision()).status());equal("LETHAL",battle.endingReason());
            } finally {battle.close();}
        });
        c.run("fatigue: each empty attempt causes 1 then 2", () -> {
            try (var f = new BattleFixture(content, List.of("tobattle_catalog:draw_two"), List.of(), 0)) {
                f.play(A, "tobattle_catalog:draw_two"); equal(37, f.heroHealth(A));
                equal(List.of(1, 2), f.events.stream().filter(e -> e.kind() == BattleChange.Kind.FATIGUE).map(e -> e.projections().get(A).health().amount()).toList());
            }
        });
        c.run("state: separate card instances do not share counters", () -> {
            var pack = withScript(content, "test:counter", """
                return {state={n={type='integer',default=0}},run=function(c)
                    return api.perform('read_state',{},function(s)
                        return api.perform('write_state',{revision=s.revision,set={n=s.values.n+1}},function(w)
                            return api.perform('damage',{targets={{target=c.hero,amount=w.values.n}}},function(r) return api.finish() end)
                        end)
                    end)
                end}
                """);
            try (var f = new BattleFixture(pack, "test:counter", "test:counter")) { f.play(A,"test:counter"); f.play(A,"test:counter"); equal(38,f.heroHealth(A)); }
        });
        c.run("state: stale write refuses without replay", () -> {
            var pack=withScript(content,"test:stale","""
                return {state={n={type='integer',default=0}},run=function(c)
                    return api.perform('read_state',{},function(s)
                        return api.perform('write_state',{revision=s.revision,set={n=1}},function(w)
                            return api.perform('write_state',{revision=s.revision,set={n=99}},function(r)
                                assert(r.status=='refused'); assert(r.values.n==1); return api.finish()
                            end)
                        end)
                    end)
                end}
                """);
            try(var f=new BattleFixture(pack,"test:stale")){f.play(A,"test:stale");}
        });
        c.run("choice: draw resumes once, both actors blocked, late token refused", () -> {
            var pack=withScript(content,"test:wait","""
                return function(c) return api.perform('draw',{count=1},function(d)
                    return api.perform('choose',{options={c.hero}},function(r) return api.finish() end)
                end) end
                """);
            try(var f=new BattleFixture(pack,"test:wait")) {
                f.applied(f.battle.play(A,f.find(A,"test:wait",Battle.Zone.HAND),f.battle.revision()));
                var wait=f.battle.pending(); equal(Battle.Stage.WAITING,f.view(A).stage());
                long hand=f.view(A).cards().stream().filter(card->card.controller().equals(A)&&card.zone()==Battle.Zone.HAND).count();
                equal(Battle.Status.REFUSED,f.battle.endTurn(A,f.battle.revision()).status());
                f.battle.arrange(java.util.Map.of(f.view(A).hero(),new com.ktkps.tobattle.core.BoardGeometry.Pose(20,30,0)));
                equal(Battle.Stage.WAITING,f.view(A).stage());
                equal(Battle.Status.REFUSED,f.battle.choose(B,wait.token(),f.battle.revision(),List.of(0),false).status());
                f.applied(f.battle.choose(A,wait.token(),f.battle.revision(),List.of(0),false));
                equal(hand,f.view(A).cards().stream().filter(card->card.controller().equals(A)&&card.zone()==Battle.Zone.HAND).count());
                equal(Battle.Status.REFUSED,f.battle.choose(A,wait.token(),f.battle.revision(),List.of(0),false).status());
            }
        });
        c.run("choice: optional timer returns expired inside accepted effect", () -> {
            var pack=withScript(content,"test:expiry","return function(c) return api.perform('choose',{options={c.hero},timeout_ticks=1},function(r) assert(r.status=='expired'); assert(#r.selected==0); return api.finish() end) end");
            try(var f=new BattleFixture(pack,"test:expiry")) { f.applied(f.battle.play(A,f.find(A,"test:expiry",Battle.Zone.HAND),f.battle.revision()));
                f.applied(f.battle.expireChoice(f.battle.pending().token())); equal(Battle.Stage.ACTIVE,f.view(A).stage()); }
        });
        c.run("PLAY: empty target pool still pays and plays", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:small_blessing")) {f.play(A,"tobattle_catalog:small_blessing"); equal(19,f.view(A).resources().get("energy")); equal(Battle.Stage.ACTIVE,f.view(A).stage());}
        });
        c.run("replacement: concealed reaction converts one heal and reveals", () -> {
            try(var f=new BattleFixture(content,"tobattle_lab:conversion","tobattle_catalog:heal","tobattle_catalog:heal")) {
                f.play(A,"tobattle_lab:conversion"); long secret=f.find(A,"tobattle_lab:conversion",Battle.Zone.PLAY_AREA);
                equal(null,f.card(B,secret).face()); f.play(A,"tobattle_catalog:heal",f.view(A).hero());
                equal(36,f.heroHealth(A)); check(f.card(B,secret).face()!=null,"Secret did not reveal");
                f.play(A,"tobattle_catalog:heal",f.view(A).hero()); equal(40,f.heroHealth(A));
            }
        });
        c.run("continuation: delayed choice survives source cleanup", () -> {
            try(var f=new BattleFixture(content,"tobattle_lab:future")) {
                f.play(A,"tobattle_lab:future"); f.end(); f.end(); equal(Battle.Stage.WAITING,f.view(A).stage());
                check(f.view(A).choice()!=null,"No deferred choice"); equal(1,f.view(A).choice().minimum());
                f.resolveChoices(); equal(Battle.Stage.ACTIVE,f.view(A).stage());
            }
        });
        c.run("return: preserve buffs and card identity", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:club","tobattle_catalog:small_blessing","tobattle_catalog:return")) {
                f.play(A,"tobattle_catalog:club"); long unit=f.find(A,"tobattle_catalog:club",Battle.Zone.PLAY_AREA);
                f.play(A,"tobattle_catalog:small_blessing",unit); f.play(A,"tobattle_catalog:return",unit);
                var returned=f.card(A,unit); equal(Battle.Zone.HAND,returned.zone()); equal(content.card("tobattle_catalog:club").attack()+1,returned.visibleStats().attack()); equal(content.card("tobattle_catalog:club").attack()+1,returned.visibleStats().attack()); equal(0,returned.face().cost());
            }
        });
        c.run("aura: quiet affects other allies only and does not accumulate", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:club","tobattle_catalog:quiet")) {
                f.play(A,"tobattle_catalog:club"); f.play(A,"tobattle_catalog:quiet");
                equal(content.card("tobattle_catalog:club").attack()+3,f.card(A,f.find(A,"tobattle_catalog:club",Battle.Zone.PLAY_AREA)).visibleStats().attack());
                equal(content.card("tobattle_catalog:quiet").attack(),f.card(A,f.find(A,"tobattle_catalog:quiet",Battle.Zone.PLAY_AREA)).visibleStats().attack());
                f.battle.arrange(java.util.Map.of(f.view(A).hero(),new com.ktkps.tobattle.core.BoardGeometry.Pose(20,30,0)));
                equal(content.card("tobattle_catalog:club").attack()+3,f.card(A,f.find(A,"tobattle_catalog:club",Battle.Zone.PLAY_AREA)).visibleStats().attack());
            }
        });
        c.run("combat: double hero attack keeps weapon strength without incoming damage", () -> {
            try(var f=new BattleFixture(content,"tobattle:double_blade")) {f.playEquipped(A,"tobattle:double_blade");f.battle.arrange(Map.of(f.view(A).hero(),new BoardGeometry.Pose(0,0,0),f.view(B).hero(),new BoardGeometry.Pose(0,-30,0))); f.end(); equal(34,f.heroHealth(B)); equal(content.card("tobattle:double_blade").attack(),f.card(A,f.find(A,"tobattle:double_blade",Battle.Zone.PLAY_AREA)).visibleStats().attack());}
        });
        c.run("combat: forced attack respects unified sleep", () -> {
            try(var f=new BattleFixture(content,"tobattle_lab:chronicle","tobattle:force_attack","tobattle:force_attack")) {
                f.play(A,"tobattle_lab:chronicle"); long unit=f.find(A,"tobattle_lab:chronicle",Battle.Zone.PLAY_AREA);
                f.battle.arrange(Map.of(unit,new BoardGeometry.Pose(0,0,0),f.view(B).hero(),new BoardGeometry.Pose(0,-30,0)));f.play(A,"tobattle:force_attack",unit); equal(40,f.heroHealth(B)); f.end(); equal(40,f.heroHealth(B)); f.end();
                int attack=f.card(A,unit).visibleStats().attack();f.play(A,"tobattle:force_attack",unit);
                equal(40-attack,f.heroHealth(B)); f.end(); check(f.heroHealth(B)<40-attack,"Forced attack consumed the normal cycle");
            }
        });
        c.run("hero replacement: participant survives and resources remain", () -> {
            try(var f=new BattleFixture(content)) {long previous=f.view(A).hero(); f.applied(f.battle.replaceHero(A,"tobattle_catalog:hero"));
                check(previous!=f.view(A).hero(),"Hero identity reused"); equal(Battle.Stage.ACTIVE,f.view(A).stage()); equal(20,f.view(A).resources().get("maximum_energy"));}
        });
        c.run("fault: committed resource survives, execution closes, diagnostics internal", () -> {
            var pack=withScript(content,"test:fault","return function(c) return api.perform('change_resource',{resource='token',token='test:kept',operation='add',value=7},function(r) error('deliberate') end) end");
            try(var f=new BattleFixture(pack,"test:fault")) {var result=f.battle.play(A,f.find(A,"test:fault",Battle.Zone.HAND),f.battle.revision());
                equal(Battle.Status.FAILED,result.status()); equal(Battle.Stage.FAULTED,f.view(A).stage()); equal(7,f.view(A).resources().get("token:test:kept")); equal(null,f.battle.pending());
                check(result.events().stream().filter(e->e.kind()==BattleChange.Kind.EXECUTION_FAILED).allMatch(e->e.viewers().isEmpty()),"Diagnostic leaked");}
        });
        c.run("budget: infinite Lua is bounded and faults accepted execution", () -> {
            var pack=withScript(content,"test:loop","return function(c) while true do end end");
            try(var f=new BattleFixture(pack,"test:loop")) {var result=f.battle.play(A,f.find(A,"test:loop",Battle.Zone.HAND),f.battle.revision()); equal(Battle.Status.FAILED,result.status()); check(result.reason().contains("budget"),result.reason());}
        });
        c.run("visibility: other HAND and both DRAW faces never projected", () -> {
            try(var f=new BattleFixture(content,"tobattle_catalog:bolt")) {
                for(var actor:List.of(A,B)) for(var card:f.view(actor).cards()) if(card.zone()==Battle.Zone.DRAW||card.zone()==Battle.Zone.HAND&&!card.controller().equals(actor)) {
                    equal(null,card.visibleDefinition()); equal(null,card.visibleStats()); equal(null,card.face());
                }
            }
        });
        c.run("terminal: disconnect fixes outcome and late input cannot resume", () -> {
            try(var f=new BattleFixture(content)) {f.applied(f.battle.disconnected(A)); equal(B,f.view(B).winner()); equal(Battle.Status.REFUSED,f.battle.endTurn(B,f.battle.revision()).status()); equal(Battle.Status.REFUSED,f.battle.disconnected(B).status());}
        });
    }
}
