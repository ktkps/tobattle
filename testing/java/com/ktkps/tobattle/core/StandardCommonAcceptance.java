package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.ContentCatalog;
import java.nio.file.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.A;
import static com.ktkps.tobattle.core.CardDesignAcceptance.B;

/** Behavioral checks of the actual release JSON/Lua and the owner's editable source table. */
final class StandardCommonAcceptance {
    private static void hook(CardDesignAcceptance f,BattleState.Card c,CardDefinition.Hook hook){f.e.hook(c,hook,null);f.e.drain();}
    private static BattleState.Card create(CardDesignAcceptance f,String id,UUID actor,Battle.Zone zone){
        var result=f.e.cards.create("tobattle_catalog:"+id,actor,zone,false);f.e.drain();return f.e.card(result.card());
    }
    private static void confirm(CardDesignAcceptance f){
        var waiting=f.e.state.programs.waiting;check(waiting!=null,"No preview opened");
        f.e.state.programs.waiting=null;f.e.stage(waiting.previousStage());f.e.completeChoice(waiting,List.of(),"skipped");f.e.drain();
    }
    static void run(Checks checks,ContentCatalog catalog,Path root){
        var content=catalog.collection().battle();
        checks.run("base set: all 39 document rows match unique release definitions and scalar numbers",()->{
            var base=content.cards().values().stream().filter(c->c.tags().contains("tobattle:base")).toList();equal(39,base.size());
            var names=new HashMap<String,CardDefinition>();
            for(var card:base){String name=catalog.texts().text(card.name(),"ru_ru",Map.of()).toLowerCase(Locale.ROOT);check(names.put(name,card)==null,"Duplicate "+name);}
            var rows=Files.readAllLines(root.resolve("docs/standard-common-cards-plan.md")).stream().filter(s->s.startsWith("| ")&&!s.startsWith("| Название")).toList();equal(39,rows.size());
            for(String row:rows){
                var cells=Arrays.stream(row.split("\\|",-1)).map(String::strip).toList();
                var card=names.remove(cells.get(1).toLowerCase(Locale.ROOT));check(card!=null,"Missing "+cells.get(1));equal(Integer.parseInt(cells.get(2)),card.cost());
                var stats=cells.get(5).split("/");int attack=stats[0].equals("—")?0:Integer.parseInt(stats[0]);int durability=stats[1].equals("—")?0:Integer.parseInt(stats[1]);int health=stats[2].equals("—")?0:Integer.parseInt(stats[2]);
                equal(attack,card.attack());equal(card.type()==CardDefinition.Type.STRUCTURE?durability:health,card.maxHealth());equal(card.type()==CardDefinition.Type.STRUCTURE?0:durability,card.durability());
            }
            check(names.isEmpty(),"Extra base cards");
        });
        checks.run("base art and text: skeleton holds horn; ranged is a tag; quantities use units",()->{
            var skeleton=Battle.face(content.card("tobattle_catalog:skeleton_archer"),3);
            equal("minecraft:skeleton",skeleton.art().entity());equal("minecraft:goat_horn",skeleton.art().entityVisual().equipment().get("mainhand"));
            equal("minecraft:music_disc_pigstep",Battle.face(content.card("tobattle_catalog:pigstep_fan"),6).art().entityVisual().equipment().get("mainhand"));
            for(var card:content.cards().values())if(card.tags().contains("tobattle:base")){
                var text=catalog.texts().text(card.description(),"ru_ru",Battle.face(card,card.cost()).values());
                check(!text.contains("Дальняя атака")&&!text.contains("Дальний бой"),"Attack tag in rules "+card.id());
                check(!text.contains("1/1/1/1"),"Directional rules "+card.id());
            }
            check(catalog.texts().text(content.card("tobattle_catalog:bolt").description(),"ru_ru",Map.of("value_1",6)).contains("6 ед. урона"),"Missing damage units");
        });
        checks.run("base mentor: play discounts only present hand spells, with no lasting aura",()->{
            var f=new CardDesignAcceptance(content);var hand=f.card("draw_two",A,Battle.Zone.HAND);var draw=f.card("draw_two",A,Battle.Zone.DRAW);var mentor=f.card("mentor",A,Battle.Zone.PLAY_AREA);
            hook(f,mentor,CardDefinition.Hook.PLAY);equal(3,hand.cost);equal(4,draw.cost);
            equal(4,f.card("draw_two",A,Battle.Zone.HAND).cost);equal(6,mentor.attack);
        });
        checks.run("base armor and growth: death grant is one; only creature deaths feed the boar",()->{
            var f=new CardDesignAcceptance(content);var boar=f.card("hoglin",A,Battle.Zone.PLAY_AREA);var armor=f.card("shield_wolf",A,Battle.Zone.PLAY_AREA);
            f.e.destroy(armor.id);f.e.drain();equal(1,f.e.card(f.e.state.players.get(A).hero).armor);equal(5,boar.attack);equal(5,boar.health);
            var weapon=f.equipped("training_blade",A);f.e.destroy(weapon.id);f.e.drain();equal(5,boar.attack);equal(5,boar.health);
        });
        checks.run("base Bob: self and allied ranged weapon gain attack, enemy and melee weapon do not",()->{
            var f=new CardDesignAcceptance(content);var bob=f.card("bob",A,Battle.Zone.PLAY_AREA);var bow=f.card("shooter_weapon",A,Battle.Zone.PLAY_AREA);var sword=f.card("training_blade",A,Battle.Zone.PLAY_AREA);var enemy=f.card("llama",B,Battle.Zone.PLAY_AREA);
            equal(3,bob.attack);equal(6,bow.attack);equal(3,sword.attack);equal(5,enemy.attack);
            f.e.destroy(bob.id);f.e.drain();equal(4,bow.attack);
        });
        checks.run("base repair: selected enemy item fully repairs, allied structure repairs by three",()->{
            var f=new CardDesignAcceptance(content);var item=f.card("training_blade",B,Battle.Zone.PLAY_AREA);item.durability=1;
            var spell=f.card("field_repair",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:repair",item.id);equal(2,item.durability);
            var building=f.card("training_yard",A,Battle.Zone.PLAY_AREA);building.health=2;
            var mud=f.card("mud_repair",A,Battle.Zone.PLAY_AREA);f.run(mud,"tobattle_catalog:repair",building.id);equal(5,building.health);
            var targets=BattleTargeting.query(f.e,mud);check(targets.options().stream().anyMatch(r->r.identity().equals(Long.toString(building.id))),"Allied building absent from selector");
        });
        checks.run("base fan: each completed attack draws; denied attacks do not",()->{
            var f=new CardDesignAcceptance(content);var fan=f.card("pigstep_fan",A,Battle.Zone.PLAY_AREA);for(int i=0;i<3;i++)f.card("angry_pig",A,Battle.Zone.DRAW);
            for(int i=0;i<2;i++){new BattleAttacks(f.e).attack(fan.id,f.e.state.players.get(B).hero,true,r->{});f.e.drain();}
            equal(2,f.e.zone(A,Battle.Zone.HAND).size());
            f.e.modifiers.add(fan.id,fan.id,EffectRuntime.Property.ATTACK_ALLOWED,EffectRuntime.Operation.DENY,true,EffectRuntime.Term.permanent(),false);f.e.modifiers.refresh();
            new BattleAttacks(f.e).attack(fan.id,f.e.state.players.get(B).hero,true,r->{});f.e.drain();equal(2,f.e.zone(A,Battle.Zone.HAND).size());
        });
        checks.run("base ritual axe: breaking during an attack summons the same beast from hand without PLAY",()->{
            var f=new CardDesignAcceptance(content);var axe=f.equipped("ritual_axe",A);axe.durability=1;var beast=f.card("angry_pig",A,Battle.Zone.HAND);var other=f.card("night_ray",A,Battle.Zone.HAND);
            new BattleAttacks(f.e).attack(f.e.state.players.get(A).hero,f.e.state.players.get(B).hero,true,r->{});f.e.drain();
            equal(Battle.Zone.VOID,axe.zone);equal(Battle.Zone.PLAY_AREA,beast.zone);equal(Battle.Zone.HAND,other.zone);
            check(f.e.state.triggers.history.stream().noneMatch(e->e.kind().equals("card_played")),"Summon emitted PLAY");
        });
        checks.run("base purification: removes acquired effects and source aura, refuses new modifiers",()->{
            var f=new CardDesignAcceptance(content);var bob=f.card("bob",B,Battle.Zone.PLAY_AREA);
            f.e.modifiers.add(bob.id,bob.id,EffectRuntime.Property.ATTACK,EffectRuntime.Operation.ADD,5,EffectRuntime.Term.permanent(),false);f.e.modifiers.refresh();
            var spell=f.card("purification",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:purify",bob.id);equal(1,bob.attack);check(!bob.effectsEnabled&&!bob.modifiersAllowed,"Policy absent");
            equal(EffectRuntime.Outcome.SKIPPED,f.e.modifiers.add(spell.id,bob.id,EffectRuntime.Property.ATTACK,EffectRuntime.Operation.ADD,1,EffectRuntime.Term.permanent(),false).outcome());
        });
        checks.run("base rebirth: same identity returns once at one health, keeping attack and maximum",()->{
            var f=new CardDesignAcceptance(content);var horse=f.card("bloodless_steed",A,Battle.Zone.PLAY_AREA);int count=f.e.state.cards.size();
            f.e.destroy(horse.id);f.e.drain();equal(Battle.Zone.PLAY_AREA,horse.zone);equal(1,horse.health);equal(8,horse.maximumHealth);equal(10,horse.attack);equal(count,f.e.state.cards.size());
            f.e.destroy(horse.id);f.e.drain();equal(Battle.Zone.VOID,horse.zone);
        });
        checks.run("base ritual: discard moves into draw, original draw and ash survive; burn waits for cleanup",()->{
            var f=new CardDesignAcceptance(content);var draw=f.card("angry_pig",A,Battle.Zone.DRAW);var discard=f.card("draw_two",A,Battle.Zone.DISCARD);var ash=f.card("energy",A,Battle.Zone.ASH);var ritual=f.card("chronomancy",A,Battle.Zone.PLAY_AREA);
            f.run(ritual,"tobattle_catalog:ritual",null);equal(10,f.e.state.players.get(A).maximum);equal(10,f.e.state.players.get(A).energy);equal(Battle.Zone.DRAW,draw.zone);equal(Battle.Zone.DRAW,discard.zone);equal(Battle.Zone.ASH,ash.zone);equal(Battle.Zone.PLAY_AREA,ritual.zone);
            new TurnFlow(f.e).end();f.e.drain();equal(Battle.Zone.ASH,ritual.zone);
        });
        checks.run("base focus: private preview, two independent copies, original stays in draw",()->{
            var f=new CardDesignAcceptance(content);var original=f.card("angry_pig",A,Battle.Zone.DRAW);var spell=f.card("focus",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:focus",null);
            check(BattleChoices.project(f.e.state,content,A).options().getFirst().face()!=null,"No preview face");equal(null,BattleChoices.project(f.e.state,content,B));equal(null,Battle.cardView(f.e.state,original,B).visibleDefinition());
            confirm(f);equal(Battle.Zone.DRAW,original.zone);equal(2,f.e.zone(A,Battle.Zone.HAND).size());
            check(f.e.zone(A,Battle.Zone.HAND).stream().noneMatch(c->c.id==original.id),"Original moved or substituted");
        });
        checks.run("base focus: expensive card is shown without copies; empty pile does not open a choice",()->{
            var f=new CardDesignAcceptance(content);f.card("snowball_bear",A,Battle.Zone.DRAW);var spell=f.card("focus",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:focus",null);confirm(f);equal(0,f.e.zone(A,Battle.Zone.HAND).size());
            var empty=new CardDesignAcceptance(content);var emptySpell=empty.card("focus",A,Battle.Zone.PLAY_AREA);empty.run(emptySpell,"tobattle_catalog:focus",null);equal(null,empty.e.state.programs.waiting);
        });
        checks.run("base structures: source capacity follows levels and controller, then disappears",()->{
            var f=new CardDesignAcceptance(content);var house=create(f,"friends_house",A,Battle.Zone.PLAY_AREA);equal(5,f.e.state.players.get(A).creatureLimit);
            house.buildingLevel=3;f.e.resourceModifiers.refresh();equal(7,f.e.state.players.get(A).creatureLimit);
            var shown=new BattleDescriptions(f.e,A).project(Battle.cardView(f.e.state,house,A)).face();equal(3,shown.values().get("value_1"));
            equal("+3 жетон существ.",catalog.texts().text(shown.description(),"ru_ru",shown.values()));
            f.e.cards.control(house.id,B);f.e.drain();equal(4,f.e.state.players.get(A).creatureLimit);equal(7,f.e.state.players.get(B).creatureLimit);
            f.e.destroy(house.id);f.e.drain();equal(4,f.e.state.players.get(B).creatureLimit);
        });
        checks.run("base structures: yard buffs only own hand, bath heals only own hero on own start",()->{
            var f=new CardDesignAcceptance(content);var hand=f.card("angry_pig",A,Battle.Zone.HAND);var enemy=f.card("angry_pig",B,Battle.Zone.HAND);var yard=f.card("training_yard",A,Battle.Zone.PLAY_AREA);
            hook(f,yard,CardDefinition.Hook.TURN_START);equal(2,hand.attack);equal(2,hand.health);equal(1,enemy.attack);
            var bath=f.card("bathhouse",A,Battle.Zone.PLAY_AREA);var hero=f.e.card(f.e.state.players.get(A).hero);hero.health=20;hook(f,bath,CardDefinition.Hook.TURN_START);equal(21,hero.health);
            f.e.state.active=B;hook(f,bath,CardDefinition.Hook.TURN_START);equal(21,hero.health);
        });
        checks.run("base creature secret: ignores summons, hits played creature for six, fires once",()->{
            var f=new CardDesignAcceptance(content);var secret=f.card("creature_secret",A,Battle.Zone.PLAY_AREA);hook(f,secret,CardDefinition.Hook.PLAY);
            var summoned=create(f,"snowball_bear",B,Battle.Zone.PLAY_AREA);equal(8,summoned.health);
            f.e.state.active=B;f.e.state.players.get(B).energy=20;
            var played=f.card("snowball_bear",B,Battle.Zone.HAND);f.e.requestPlay(B,played.id,Set.of(Battle.Zone.HAND),false,null,r->{});f.e.drain();equal(2,played.health);
            var second=f.card("snowball_bear",B,Battle.Zone.HAND);f.e.requestPlay(B,second.id,Set.of(Battle.Zone.HAND),false,null,r->{});f.e.drain();equal(8,second.health);
        });
        checks.run("base counter: cancels paid spell body before damage",()->{
            var f=new CardDesignAcceptance(content);var secret=f.card("counter",A,Battle.Zone.PLAY_AREA);hook(f,secret,CardDefinition.Hook.PLAY);
            f.e.state.active=B;f.e.state.players.get(B).energy=20;
            var spell=f.card("wave",B,Battle.Zone.HAND);var hero=f.e.card(f.e.state.players.get(A).hero);int health=hero.health;
            f.e.requestPlay(B,spell.id,Set.of(Battle.Zone.HAND),false,null,r->{});f.e.drain();
            equal(health,hero.health);equal(14,f.e.state.players.get(B).energy);equal(Battle.Zone.VOID,spell.zone);
        });
    }
}
