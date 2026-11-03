package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.verification.*;
import java.nio.file.Path;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Contracts of the author-facing test executor, independent of the release catalog. */
final class VerificationTests {
    static void run(Checks checks,Path project){
        checks.run("verification: author scenario uses actual fixture deck and asserts health",()->{
            var resources=new PackResources(project.resolve("testing/fixtures"));
            resources.put("author:tobattle/tests/opening.json",scenario(30));
            var snapshot=com.ktkps.tobattle.content.ContentCatalog.load(resources);
            equal(1,snapshot.scenarios().size());
            ContentScenarios.run(snapshot,snapshot.scenarios().getFirst(),()->false);
            var changed=new PackResources(project.resolve("testing/fixtures"));
            changed.put("author:tobattle/tests/opening.json",scenario(29));
            var wrong=com.ktkps.tobattle.content.ContentCatalog.load(changed);
            rejects(()->ContentScenarios.run(wrong,wrong.scenarios().getFirst(),()->false),"Hero health");
        });
        checks.run("verification: missing cross-pack scenario deck fails before execution",()->{
            var resources=new PackResources(project.resolve("testing/fixtures"));
            resources.put("author:tobattle/tests/missing.json",scenario(30).replace("tobattle_catalog:starter","dependency:missing"));
            rejects(()->com.ktkps.tobattle.content.ContentCatalog.load(resources),"Missing scenario deck");
        });
        checks.run("verification: invalid Lua dependency fails shared reload validation",()->{
            var resources=new PackResources(project.resolve("testing/fixtures"));
            resources.put("author:tobattle/scripts/dependency.lua","return {requires={definitions={'dependency:missing'}},run=function(c) return api.finish() end}");
            rejects(()->com.ktkps.tobattle.content.ContentCatalog.load(resources),"dependency:missing");
        });
        checks.run("rules: minimum health survives state copies and expires at turn end",()->{
            var base=com.ktkps.tobattle.content.MinecraftBattleContent.load(new PackResources(project.resolve("testing/fixtures")));
            var content=BattleFixture.withScript(base,"test:minimum_health","""
                return function(c) return api.perform('modify_card',{target=c.hero,property='minimum_health',operation='set',value=1,duration={kind='turn_end'}},function(r) return api.finish() end) end
                """);
            content=BattleFixture.withScript(content,"test:lethal_hit","""
                return function(c) return api.perform('damage',{targets={{target=c.hero,amount=100}}},function(r) return api.finish() end) end
                """);
            try(var f=new BattleFixture(content,"test:minimum_health","test:lethal_hit","test:lethal_hit")){
                f.play(BattleFixture.A,"test:minimum_health");f.play(BattleFixture.A,"test:lethal_hit");equal(1,f.heroHealth(BattleFixture.A));
                f.end();f.end();f.play(BattleFixture.A,"test:lethal_hit");equal(com.ktkps.tobattle.core.Battle.Stage.FINISHED,f.view(BattleFixture.A).stage());
            }
        });
        checks.run("rules: invalid absorbed damage cannot commit damage",()->{
            var base=com.ktkps.tobattle.content.MinecraftBattleContent.load(new PackResources(project.resolve("testing/fixtures")));
            var content=BattleFixture.withScript(base,"test:bad_absorption","""
                return {run=function(c)
                 return api.perform('subscribe',{key='bad',event='action_incoming',handler='bad'},function(s)
                  return api.perform('damage',{targets={{target=c.hero,amount=1}}},function(r) return api.finish() end)
                 end)
                end,handlers={bad=function(c) return {amount=0,absorbed=2} end}}
                """);
            try(var f=new BattleFixture(content,"test:bad_absorption")){
                long card=f.find(BattleFixture.A,"test:bad_absorption",com.ktkps.tobattle.core.Battle.Zone.HAND);
                var result=f.battle.play(BattleFixture.A,card,f.battle.revision());equal(com.ktkps.tobattle.core.Battle.Status.FAILED,result.status());
                equal(40,f.battle.heroHealth(BattleFixture.A));
            }
        });
        checks.run("rules: cost division follows all discounts, rounds up and survives state copies",()->{
            var base=com.ktkps.tobattle.content.MinecraftBattleContent.load(new PackResources(project.resolve("testing/fixtures")));
            var content=BattleFixture.withScript(base,"test:price","return function(c) return api.finish() end");
            content=BattleFixture.withScript(content,"test:divide_price","""
                return function(c)
                 local target
                 for _,card in ipairs(c.objects) do if card.definition=='test:price' then target=card.ref end end
                 return api.perform('change_card',{target=target,property='cost',operation='set',value=6},function(a)
                  return api.perform('modify_card',{target=target,property='cost',operation='divide_ceiling',value=2,duration={kind='turn_end'}},function(b)
                   return api.perform('change_card',{target=target,property='cost',operation='add',value=-1},function(d) return api.finish() end)
                  end)
                 end)
                end
                """);
            try(var f=new BattleFixture(content,"test:divide_price","test:price")){
                f.play(BattleFixture.A,"test:divide_price");long target=f.find(BattleFixture.A,"test:price",com.ktkps.tobattle.core.Battle.Zone.HAND);
                equal(3,f.card(BattleFixture.A,target).face().cost());f.end();equal(5,f.card(BattleFixture.A,target).face().cost());
            }
        });
        checks.run("rules: modifier-guarded unbound payment listener expires with its grant",()->{
            var base=com.ktkps.tobattle.content.MinecraftBattleContent.load(new PackResources(project.resolve("testing/fixtures")));
            var content=BattleFixture.withScript(base,"test:payment","""
                return {run=function(c)
                 return api.perform('modify_card',{target=c.hero,property='minimum_health',operation='set',value=1,duration={kind='turn_end'}},function(grant)
                  return api.perform('subscribe',{key='payment',event='card_paid',handler='paid',card_bound=false,while_modifier=grant.modifier},function(s) return api.finish() end)
                 end)
                end,handlers={paid=function(c)
                 return api.perform('change_health_group',{changes={{target=c.hero,operation='add',value=-2}}},function(h) return api.finish() end)
                end}}
                """);
            content=BattleFixture.withScript(content,"test:nothing","return function(c) return api.finish() end");
            try(var f=new BattleFixture(content,"test:payment","test:nothing","test:nothing")){
                f.play(BattleFixture.A,"test:payment");f.play(BattleFixture.A,"test:nothing");equal(38,f.heroHealth(BattleFixture.A));
                f.end();f.end();f.play(BattleFixture.A,"test:nothing");equal(38,f.heroHealth(BattleFixture.A));
            }
        });
        checks.run("verification: simulation is repeatable and supports cancellation",()->{
            var snapshot=com.ktkps.tobattle.content.ContentCatalog.load(new PackResources(project.resolve("testing/fixtures")));
            var first=new java.util.ArrayList<String>();var second=new java.util.ArrayList<String>();
            equal(ContentVerification.simulate(snapshot,32,()->false,first::add),ContentVerification.simulate(snapshot,32,()->false,second::add));
            equal(first,second);
            equal("CANCELLED",ContentVerification.simulate(snapshot,32,()->true).outcome());
            var archive=VerificationReport.archive(snapshot);
            equal(64,VerificationReport.fingerprint(archive).length());
            equal(archive,VerificationReport.archive(snapshot));
        });
    }
    private static String scenario(int health){return """
        {"schema":1,"seed":12,"first":"tobattle_catalog:starter","second":"tobattle_catalog:starter",
         "steps":[{"action":"assert","actor":0,"health":%d}]}
        """.formatted(health);}
}
