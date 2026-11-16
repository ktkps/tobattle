package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.A;
import static com.ktkps.tobattle.core.CardDesignAcceptance.B;

/** Runs the shipped definitions, not copies of their rules in test fixtures. */
final class StartingHeroesAcceptance {
    private static BattleState.Card hero(CardDesignAcceptance f,String id) {
        var result=f.e.cards.create("tobattle_catalog:"+id,A,Battle.Zone.PLAY_AREA,false);
        f.e.drain();return f.e.card(result.card());
    }
    private static void hook(CardDesignAcceptance f,BattleState.Card source,CardDefinition.Hook hook) {
        f.e.hook(source,hook,null);f.e.drain();
    }
    private static void turnFinished(CardDesignAcceptance f,UUID actor) {
        f.e.state.active=actor;f.e.turnFact(false);f.e.drain();
    }
    private static Battle battle(BattleContent content,String hero,Map<String,Double> attributes) {
        var deck=Collections.nCopies(20,new Battle.CardPrint("tobattle_catalog:shield_wolf",CardFinish.STANDARD.id()));
        var vitals=new Battle.HeroVitals(40,40);
        return new Battle(content,new LuaEffectRuntime(),
                new Battle.Participant(A,new Battle.CardPrint("tobattle_catalog:"+hero,CardFinish.STANDARD.id()),deck,vitals,"Alex",attributes),
                new Battle.Participant(B,new Battle.CardPrint("tobattle_catalog:hero",CardFinish.STANDARD.id()),deck,vitals,"Zombie"),42);
    }
    private static void open(Battle battle) {
        equal(Battle.Status.APPLIED,battle.mulligan(A,false,battle.revision()).status());
        equal(Battle.Status.APPLIED,battle.mulligan(B,false,battle.revision()).status());
    }
    private static BattleContent rewardRule(BattleContent content,String result) {
        var programs=new HashMap<>(content.programs());
        programs.put("test:reward_rule",new BattleContent.Program("test:reward_rule","""
                return {api_version=4,run=function(c) return api.finish() end,
                conditions={reward=function(c) return c.intent.kind=='resource' and c.intent.data.origin=='sacrifice' end},
                handlers={change=function(c) return %s end}}
                """.formatted(result)));
        var cards=new HashMap<>(content.cards());
        cards.put("test:reward_rule",new CardDefinition("test:reward_rule",CardDefinition.Type.STRUCTURE,0,0,10,0,
                CardDefinition.Departure.DEFAULT,Set.of(),"Rule","",Map.of(),
                Map.of("action_incoming",new CardDefinition.Listener("test:reward_rule","change","reward","",Set.of(Battle.Zone.PLAY_AREA),false,false,0)),
                Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));
        return new BattleContent(cards,programs);
    }
    static void run(Checks checks,ContentCatalog catalog) {
        var content=catalog.collection().battle();
        checks.run("starting heroes: six legal choices, booster exclusions independent of deck eligibility",()->{
            equal(6,content.startingHeroes().size());
            var plain=content.card("tobattle_catalog:hero");
            check(plain.programs().isEmpty(),"Simpleton has effects");
            check(plain.collectible()&&!plain.boosterEligible(),"Simpleton must be deck-legal without random drops");
            var club=content.card("tobattle_catalog:negotiation_club");
            check(!club.collectible()&&!club.boosterEligible(),"Club is a generated token");
            var pool=catalog.boosters().pools().get("tobattle:standard");
            check(!pool.contains(plain.id())&&!pool.contains(club.id()),"Excluded card in booster pool");
            var deck=catalog.collection().decks().values().iterator().next();
            for(String id:content.startingHeroes()) {
                var cards=deck.cards().stream().map(c->c.equals(deck.hero())?id:c).toList();
                check(catalog.collection().rules().validate(cards).valid(),"Illegal starting hero "+id);
                if(!id.equals(plain.id()))check(pool.contains(id),"Starting hero missing from booster "+id);
            }
        });
        checks.run("knight: participant armor snapshot is applied by Lua once, health and localized names survive",()->{
            var attributes=new HashMap<String,Double>();attributes.put("minecraft:generic.armor",17.75);
            var battle=battle(content,"knight",attributes);try {
                attributes.put("minecraft:generic.armor",1.0);open(battle);
                var card=battle.view(A).cards().stream().filter(c->c.id()==battle.view(A).hero()).findFirst().orElseThrow();
                equal(17,card.visibleStats().armor());equal(40,card.visibleStats().health());
                equal("Рыцарь Alex",catalog.texts().text(card.face().name(),"ru_ru",card.face().textValues()));
                equal("Knight Alex",catalog.texts().text(card.face().name(),"en_us",card.face().textValues()));
                var wire=new com.google.gson.Gson();var restored=wire.fromJson(wire.toJson(card.face()),Battle.Face.class);
                equal(card.face().textValues(),restored.textValues());
                var sacrifice=battle.availableActions(A).sacrifices().getFirst();
                equal(Battle.Status.APPLIED,battle.sacrifice(A,sacrifice,battle.revision()).status());
                equal(17,battle.view(A).cards().stream().filter(c->c.id()==card.id()).findFirst().orElseThrow().visibleStats().armor());
            } finally {battle.close();}
        });
        checks.run("participant attributes: fractional mod IDs, missing values and copies stay server-owned",()->{
            var programs=new HashMap<>(content.programs());
            programs.put("test:attribute_probe",new BattleContent.Program("test:attribute_probe","""
                return {api_version=4,run=function(c)
                    local key=c.data['test:attribute']
                    assert(c.participant_attributes[key]==0.375)
                    assert(c.participant_attributes['test:absent']==nil)
                    c.participant_attributes[key]=999
                    return api.finish()
                end}
                """));
            var f=new CardDesignAcceptance(new BattleContent(content.cards(),programs));
            f.e.state.players.get(A).attributes=Map.of("other_mod:focus",0.375);
            var source=f.e.card(f.e.state.players.get(A).hero);
            for(int i=0;i<2;i++) {
                f.e.runProgram(source.id,source.form,"test:attribute_probe","run",A,Map.of("test:attribute","other_mod:focus"),List.of(),null,"PLAY",(e,outcome,result)->{});
                f.e.drain();
            }
            equal(0.375,f.e.state.players.get(A).attributes.get("other_mod:focus"));
            var copy=f.e.state.copy();equal(f.e.state.players.get(A).attributes,copy.players.get(A).attributes);
            f.e.state.players.get(A).attributes=Map.of();equal(0.375,copy.players.get(A).attributes.get("other_mod:focus"));
            check(f.e.state.players.get(B).attributes.isEmpty(),"Opponent inherited attributes");
        });
        checks.run("knight: missing armor is handled by Lua; non-finite host attributes are refused",()->{
            var battle=battle(content,"knight",Map.of());try {
                open(battle);
                equal(0,battle.view(A).cards().stream().filter(c->c.id()==battle.view(A).hero()).findFirst().orElseThrow().visibleStats().armor());
            } finally {battle.close();}
            for(double invalid:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY})
                rejects(()->new Battle.Participant(A,new Battle.CardPrint("tobattle_catalog:hero",CardFinish.STANDARD.id()),List.of(),null,"Alex",Map.of("test:value",invalid)),"Non-finite");
        });
        checks.run("sacrifice: core reward exists without hero effects, virtual activations retain the shared path",()->{
            var f=new CardDesignAcceptance(content);
            f.e.sacrifice(f.card("shield_wolf",A,Battle.Zone.HAND));f.e.drain();
            equal(2,f.e.state.players.get(A).maximum);
            var sowing=f.card("sowing",A,Battle.Zone.PLAY_AREA);f.run(sowing,"tobattle:four_sacrifices",null);
            equal(6,f.e.state.players.get(A).maximum);
            hero(f,"heal_to_damage");
            f.e.sacrifice(f.card("shield_wolf",A,Battle.Zone.HAND));f.e.drain();
            equal(7,f.e.state.players.get(A).maximum);
        });
        checks.run("copied hero appearance: localized title, participant name and prefix remain separate public facts",()->{
            var f=new CardDesignAcceptance(content);var target=hero(f,"knight");f.e.state.players.get(A).name="Alex";
            var spell=f.card("soul_link",B,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",target.id);
            var soul=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:linked_soul")).findFirst().orElseThrow();
            var face=new BattleDescriptions(f.e,B).project(Battle.cardView(f.e.state,soul,B)).face();
            equal("Душа Рыцарь Alex",face.namePrefix()+catalog.texts().text(face.name(),"ru_ru",face.textValues()));
            equal("Душа Knight Alex",face.namePrefix()+catalog.texts().text(face.name(),"en_us",face.textValues()));
        });
        checks.run("sacrifice: authored transforms change or stop the reward and source removal restores it",()->{
            for(String result:List.of("{amount=3}","{stop=true}")) {
                var f=new CardDesignAcceptance(rewardRule(content,result));
                var rule=f.e.cards.create("test:reward_rule",A,Battle.Zone.PLAY_AREA,false).card();f.e.drain();
                f.e.sacrifice(f.card("shield_wolf",A,Battle.Zone.HAND));f.e.drain();
                int expected=result.contains("amount")?4:1;equal(expected,f.e.state.players.get(A).maximum);
                f.e.destroy(rule);f.e.drain();
                f.e.sacrifice(f.card("shield_wolf",A,Battle.Zone.HAND));f.e.drain();
                equal(expected+1,f.e.state.players.get(A).maximum);
            }
        });
        checks.run("scholar: own end gain only; physical and virtual sacrifices and other cards cannot grant energy",()->{
            var f=new CardDesignAcceptance(content);var scholar=hero(f,"scholar");
            var offered=f.card("shield_wolf",A,Battle.Zone.HAND);
            f.e.sacrifice(offered);f.e.drain();equal(Battle.Zone.ASH,offered.zone);equal(1,f.e.state.players.get(A).maximum);
            var energy=f.card("energy",A,Battle.Zone.PLAY_AREA);f.run(energy,"tobattle_catalog:effects",null);equal(1,f.e.state.players.get(A).maximum);
            var sowing=f.card("sowing",A,Battle.Zone.PLAY_AREA);f.run(sowing,"tobattle:four_sacrifices",null);equal(1,f.e.state.players.get(A).maximum);
            hook(f,scholar,CardDefinition.Hook.TURN_END);equal(2,f.e.state.players.get(A).maximum);
            f.e.state.active=B;hook(f,scholar,CardDefinition.Hook.TURN_END);equal(2,f.e.state.players.get(A).maximum);
            f.e.state.active=A;hero(f,"heal_to_damage");f.run(energy,"tobattle_catalog:effects",null);equal(4,f.e.state.players.get(A).maximum);
        });
        checks.run("wildling: own turn only; temporary club is refused by command and absent from sacrifice actions",()->{
            var battle=battle(content,"wildling",Map.of());try {
                open(battle);
                var club=battle.view(A).cards().stream().filter(c->"tobattle_catalog:negotiation_club".equals(c.visibleDefinition())).findFirst().orElseThrow();
                check(!battle.availableActions(A).sacrifices().contains(club.id()),"Temporary card offered as sacrifice");
                long revision=battle.revision();equal("sacrifice_not_allowed",battle.sacrifice(A,club.id(),revision).reason());equal(revision,battle.revision());
            } finally {battle.close();}
            var f=new CardDesignAcceptance(content);var wildling=hero(f,"wildling");
            f.e.state.active=B;hook(f,wildling,CardDefinition.Hook.TURN_START);
            equal(0L,f.e.state.cards.values().stream().filter(c->c.definition.id().endsWith(":negotiation_club")).count());
            f.e.state.active=A;hook(f,wildling,CardDefinition.Hook.TURN_START);
            equal(1L,f.e.state.cards.values().stream().filter(c->c.definition.id().endsWith(":negotiation_club")).count());
        });
        checks.run("temporary club: survives opponent end and equipped state; leaves own hand without sacrifice or energy",()->{
            var f=new CardDesignAcceptance(content);
            var held=f.card("negotiation_club",A,Battle.Zone.HAND);
            var equipped=f.equipped("negotiation_club",A);
            check(!held.sacrificeAllowed,"Printed sacrifice prohibition missing");
            turnFinished(f,B);equal(Battle.Zone.HAND,held.zone);
            turnFinished(f,A);equal(Battle.Zone.VOID,held.zone);equal(Battle.Zone.PLAY_AREA,equipped.zone);equal(1,f.e.state.players.get(A).maximum);
        });
        checks.run("merchant: draws on own turns 2 and 4; opponent starts do not advance the counter",()->{
            var f=new CardDesignAcceptance(content);var merchant=hero(f,"merchant");
            for(int i=0;i<4;i++)f.card("shield_wolf",A,Battle.Zone.DRAW);
            for(int turn=1;turn<=4;turn++) {
                f.e.state.active=B;hook(f,merchant,CardDefinition.Hook.TURN_START);
                equal((turn-1)/2,f.e.zone(A,Battle.Zone.HAND).size());
                f.e.state.active=A;hook(f,merchant,CardDefinition.Hook.TURN_START);
                equal(turn/2,f.e.zone(A,Battle.Zone.HAND).size());
            }
        });
        checks.run("thief: real attacks discard one random enemy hand card per turn, not per attack",()->{
            var f=new CardDesignAcceptance(content);var thief=hero(f,"thief");f.equipped("training_blade",A);
            var target=f.e.card(f.e.state.players.get(B).hero);
            for(int i=0;i<4;i++)f.card("shield_wolf",B,Battle.Zone.HAND);
            for(int i=0;i<2;i++){new BattleAttacks(f.e).attack(thief.id,target.id,true,r->{});f.e.drain();}
            equal(3,f.e.zone(B,Battle.Zone.HAND).size());equal(1,f.e.zone(B,Battle.Zone.DISCARD).size());
            f.e.state.turn++;f.equipped("training_blade",A);new BattleAttacks(f.e).attack(thief.id,target.id,true,r->{});f.e.drain();
            equal(2,f.e.zone(B,Battle.Zone.HAND).size());
            equal(2L,f.e.state.randomHistory.stream().filter(d->d.operation().equals("sample")).count());
        });
    }
}
