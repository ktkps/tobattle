package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.acceptance.PackResources;
import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.nio.file.Path;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Frozen advanced mechanic fixtures. Changes to the release catalog never change these contracts. */
public final class CardDesignAcceptance {
    static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    final BattleExecution e;
    final List<Battle.Event> events=new ArrayList<>();
    CardDesignAcceptance(BattleContent content) {
        var state = new BattleState(); state.active=A; state.turn=1; state.stage=Battle.Stage.ACTIVE;
        e = new BattleExecution(UUID.randomUUID(),content,new LuaEffectRuntime(),state,events,new EffectRuntime.Work());
        for (var actor : List.of(A,B)) {
            var p = new BattleState.Player(); state.players.put(actor,p);
            p.hero=e.cards.initial(actor,content.card("tobattle_catalog:hero"),Battle.Zone.PLAY_AREA,new BoardGeometry.Pose(0,actor.equals(A)?30:-30,0)).id;
        }
        state.initializing=false;
    }
    BattleState.Card card(String id, UUID actor, Battle.Zone zone) {
        var card=e.cards.initial(actor,e.content.card("tobattle_catalog:"+id),zone,new BoardGeometry.Pose(0,0,0));
        if(zone==Battle.Zone.PLAY_AREA) { e.hook(card,CardDefinition.Hook.ENTER_BOARD,null); e.modifiers.refresh(); e.drain(); }
        return card;
    }
    void run(BattleState.Card source, String program, Long target) {
        e.runProgram(source.id,source.form,program,"run",source.controller,source.definition.data(),target==null?List.of():List.of(target),null,"PLAY",(next,outcome,result)->{});
        e.drain();
    }
    BattleState.Card equipped(String definition,UUID actor){var item=card(definition,actor,Battle.Zone.PLAY_AREA);BattleEquipment.position(e,actor,item,e.card(e.state.players.get(actor).hero).pose);e.drain();return item;}
    String text(BattleState.Card card) {
        return new BattleDescriptions(e,A).project(Battle.cardView(e.state,card,A)).face().description();
    }
    public static void main(String[] args) throws Exception {
        var resources=new PackResources(Path.of(args[0]).resolve("testing/design-fixtures"));
        var content=MinecraftBattleContent.load(resources); var checks=new Checks();
        SleepAcceptance.run(checks,content);
        checks.run("catalog modules validate",()->new LuaEffectRuntime().validate(content));
        checks.run("weapon tutor costs two and draws a weapon with a cost discount, preserving durability",()->{
            var f=new CardDesignAcceptance(content);
            var weapon=f.card("training_blade",A,Battle.Zone.DRAW);
            f.card("club",A,Battle.Zone.DRAW);
            var spell=f.card("weapon_tutor",A,Battle.Zone.PLAY_AREA);
            equal(2,spell.cost);
            f.run(spell,"tobattle_catalog:tutor",null);
            equal(Battle.Zone.HAND,weapon.zone);equal(weapon.definition.cost()-1,weapon.cost);equal(weapon.definition.attack(),weapon.attack);
        });
        checks.run("starting hero is explicit despite alphabetically earlier replacement hero",()->{
            equal("tobattle_catalog:hero",content.startingHeroes().getFirst());
            equal(CardDefinition.Type.HERO,content.card("tobattle_catalog:heal_to_damage").type());
            check("tobattle_catalog:heal_to_damage".compareTo(content.startingHeroes().getFirst())<0,"Regression needs replacement hero before base hero");
        });
        checks.run("battle starts with base hero while replacement remains a hand card",()->{
            var deck=Collections.nCopies(6,"tobattle_catalog:heal_to_damage");
            var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(A,content.startingHeroes().getFirst(),deck),new Battle.Participant(B,content.startingHeroes().getFirst(),deck),12345);
            try {
                var view=battle.view(A);
                equal("tobattle_catalog:hero",view.cards().stream().filter(card->card.id()==view.hero()).findFirst().orElseThrow().visibleDefinition());
                equal(6L,view.cards().stream().filter(card->card.controller().equals(A)&&card.zone()==Battle.Zone.HAND&&"tobattle_catalog:heal_to_damage".equals(card.visibleDefinition())).count());
            } finally {battle.close();}
        });
        checks.run("blood deck is even and contains both revised cards",()->{
            var deck=MinecraftBattleDecks.loadAll(resources,content).get(net.minecraft.resources.ResourceLocation.parse("tobattle_catalog:blood_priest"));
            check(deck!=null,"Missing blood deck");
            for(var id:deck.cards())check(content.card(id).cost()%2==0,"Odd card: "+id);
            equal(2L,deck.cards().stream().filter("tobattle_catalog:blood_damage"::equals).count());
            equal(2L,deck.cards().stream().filter("tobattle_catalog:blood_sacrifice"::equals).count());
            equal(8,content.card("tobattle_catalog:blood_sacrifice").cost());
            equal(6,content.card("tobattle_catalog:blood_sacrifice").attack());
            equal(6,content.card("tobattle_catalog:blood_sacrifice").maxHealth());
        });
        checks.run("dynamic spell damage uses actual outgoing bonus without committing program state",()->{
            var f=new CardDesignAcceptance(content); f.card("mentor",A,Battle.Zone.PLAY_AREA);
            var spell=f.card("blood_bolt",A,Battle.Zone.HAND);
            equal("Наносит выбранной цели {4} урона. Ваш герой получает лечение {4}",spell.definition.description());
            check(f.text(spell).contains("5"),"Missing spell bonus");
            equal(f.text(spell),f.text(spell));
            var secret=f.card("creature_secret",A,Battle.Zone.HAND);
            check(f.text(secret).contains("7 урона"),"Expected marked six plus one: "+f.text(secret));
            // Quotes run on a projection during normal Battle.view; no reservation is committed here either.
            check(f.e.state.programs.instances.values().stream().allMatch(p->p.revision()==0),"Preview wrote program state");
        });
        checks.run("stacked building healing includes outgoing healing bonus per layer",()->{
            var f=new CardDesignAcceptance(content); f.equipped("priest_weapon",A);
            var house=f.card("healing_house",A,Battle.Zone.PLAY_AREA);house.buildingLevel=2;
            check(f.text(house).contains("4"),"Expected (1+1)*2 healing: "+f.text(house));
        });
        checks.run("healing house uses heal actions and healing bonus",()->{
            var f=new CardDesignAcceptance(content);f.equipped("priest_weapon",A);
            var unit=f.card("useless",A,Battle.Zone.PLAY_AREA);unit.health=2;
            var house=f.card("healing_house",A,Battle.Zone.PLAY_AREA);
            f.run(house,"tobattle_catalog:healing_house",null);equal(4,unit.health);
        });
        checks.run("blood fuel buffs creature and registers delayed destruction",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("club",A,Battle.Zone.PLAY_AREA);
            var spell=f.card("blood_damage",A,Battle.Zone.PLAY_AREA);
            f.run(spell,"tobattle_catalog:blood_damage",unit.id);equal(unit.definition.attack()+2,unit.health);equal(unit.definition.attack()+2,unit.attack);
            f.e.publish(f.e.fact("turn_step",f.e.card(f.e.state.players.get(A).hero),null,null,"TURN",0,Map.of("participant",A.toString(),"step","refill","edge","before")));f.e.drain();
            check(unit.zone!=Battle.Zone.PLAY_AREA,"Buffed creature survived next own start");
        });
        checks.run("fiend destroys enemy and absorbs its current stats",()->{
            var f=new CardDesignAcceptance(content);var target=f.card("useless",B,Battle.Zone.PLAY_AREA);
            var fiend=f.card("blood_sacrifice",A,Battle.Zone.PLAY_AREA);
            int health=target.health,attack=target.attack;f.run(fiend,"tobattle_catalog:blood_sacrifice",target.id);equal(fiend.definition.attack()+attack,fiend.attack);equal(fiend.definition.maxHealth()+health,fiend.health);
            check(target.zone!=Battle.Zone.PLAY_AREA,"Target survived");
        });
        checks.run("soul is a token with target name and model but no copied abilities",()->{
            var f=new CardDesignAcceptance(content);var target=f.card("useless",B,Battle.Zone.PLAY_AREA);
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",target.id);
            var copy=f.e.state.cards.values().stream().filter(c->c.id!=target.id&&c.type()==CardDefinition.Type.CREATURE).findFirst().orElseThrow();
            equal("tobattle_catalog:linked_soul",copy.definition.id());equal(B,copy.controller);equal(Math.max(1,target.health/2),copy.health);check(!copy.attackAllowed,"Soul can attack");
            var face=Battle.cardView(f.e.state,copy,A).face();
            equal("Душа "+target.definition.name(),face.namePrefix()+face.name());
            equal(Battle.cardView(f.e.state,target,A).face().art().entity(),face.art().entity());
            equal(0,copy.attack);equal(0,copy.targetPriority);
        });
        checks.run("hero provoke changes actual combat target",()->{
            var f=new CardDesignAcceptance(content);var attacker=f.card("useless",B,Battle.Zone.PLAY_AREA);f.card("rabbit",A,Battle.Zone.PLAY_AREA);
            var spell=f.card("forced_opponents",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:forced_opponents",null);
            equal(f.e.state.players.get(A).hero,f.e.combat.target(attacker).id);
            f.e.startTurnModifiers();f.e.drain();
            equal(0,f.e.card(f.e.state.players.get(A).hero).targetPriority);
        });
        checks.run("even draw receives three cards from the revised even draw pile",()->{
            var f=new CardDesignAcceptance(content);
            for(int i=0;i<6;i++)f.card("blood_sacrifice",A,Battle.Zone.DRAW);
            var spell=f.card("even_draw",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle_catalog:effects",null);
            equal(3L,f.e.state.cards.values().stream().filter(c->c.controller.equals(A)&&c.zone==Battle.Zone.HAND).count());
        });
        checks.run("soul weapon does not splash after an allied creature attack",()->{
            var f=new CardDesignAcceptance(content);f.equipped("soul_weapon",A);
            var unit=f.card("rabbit",A,Battle.Zone.PLAY_AREA);
            f.e.modifiers.add(unit.id,unit.id,EffectRuntime.Property.ATTACK,EffectRuntime.Operation.ADD,1,EffectRuntime.Term.permanent(),false);f.e.modifiers.refresh();
            new BattleAttacks(f.e).attack(unit.id,null,true,result->{});f.e.drain();
            equal(30-content.card("tobattle_catalog:rabbit").attack()-1,f.e.card(f.e.state.players.get(B).hero).health);
        });
        checks.run("mass damage hurts both soul and original then soul mirrors its own damage",()->{
            var f=new CardDesignAcceptance(content);long hero=f.e.state.players.get(B).hero;
            f.e.state.players.get(B).name="Именованный враг";
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",hero);
            var soul=f.e.state.cards.values().stream().filter(c->c.type()==CardDefinition.Type.CREATURE).findFirst().orElseThrow();
            var face=Battle.cardView(f.e.state,soul,A).face();
            equal("Душа Именованный враг",face.namePrefix()+TextCatalog.format(face.name(),face.textValues()));equal(B,face.art().participant());
            equal(hero,f.e.state.players.get(B).hero);equal(15,soul.health);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(hero,2,spell.id,Map.of(),A),new EffectRuntime.Hit(soul.id,2,spell.id,Map.of(),A)));f.e.drain();
            equal(26,f.e.card(hero).health);equal(13,soul.health);
            var healing=f.card("heal",B,Battle.Zone.PLAY_AREA);f.run(healing,"tobattle_catalog:effects",hero);
            equal(30,f.e.card(hero).health);equal(13,soul.health);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(hero,4,spell.id,Map.of(),A)));f.e.drain();
            equal(13,soul.health);
        });
        checks.run("lethal damage to soul still mirrors to original",()->{
            var f=new CardDesignAcceptance(content);var target=f.card("useless",B,Battle.Zone.PLAY_AREA);target.initial=new EffectRuntime.InitialCharacteristics(null,8,null,null);target.maximumHealth=target.health=8;
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",target.id);
            var soul=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:linked_soul")).findFirst().orElseThrow();
            f.e.applyDamage(List.of(new EffectRuntime.Hit(soul.id,5,spell.id,Map.of(),A)));f.e.drain();
            equal(Battle.Zone.VOID,soul.zone);equal(3,target.health);
        });
        checks.run("replacement hero soul keeps card name and model rather than participant portrait",()->{
            var f=new CardDesignAcceptance(content);f.e.state.players.get(B).name="Имя участника";
            var target=f.card("heal_to_damage",B,Battle.Zone.PLAY_AREA);
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",target.id);
            var soul=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:linked_soul")).findFirst().orElseThrow();
            var face=Battle.cardView(f.e.state,soul,A).face();
            equal("Душа "+target.definition.name(),face.namePrefix()+face.name());equal(null,face.art().participant());
            equal(Battle.cardView(f.e.state,target,A).face().art().item(),face.art().item());
        });
        checks.run("participant portrait and soul name survive real display packet transfer",()->{
            var f=new CardDesignAcceptance(content);f.e.state.players.get(B).name="Именной моб";
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",f.e.state.players.get(B).hero);
            var soul=f.e.state.cards.values().stream().filter(c->c.type()==CardDefinition.Type.CREATURE).findFirst().orElseThrow();
            var view=Battle.cardView(f.e.state,soul,A);
            var entry=new com.ktkps.tobattle.network.CardDisplayNetwork.Entry("test:soul",new com.ktkps.tobattle.network.CollectionProtocol.Display(view.face(),view.visibleStats()));
            var assembly=new com.ktkps.tobattle.network.CardDisplayNetwork.Assembly();
            var received=assembly.accept(com.ktkps.tobattle.network.CardDisplayNetwork.packets(List.of(entry)).getFirst(),0).orElseThrow();
            equal(entry,received.get("test:soul"));
        });
        checks.run("soul expires only at caster next start without damaging original",()->{
            var f=new CardDesignAcceptance(content);long hero=f.e.state.players.get(B).hero;
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",hero);
            var soul=f.e.state.cards.values().stream().filter(c->c.type()==CardDefinition.Type.CREATURE).findFirst().orElseThrow();
            for(var actor:List.of(B,A)) {
                f.e.state.turn++;
                f.e.publish(f.e.fact("turn_step",f.e.card(f.e.state.players.get(actor).hero),null,null,"TURN",0,Map.of("participant",actor.toString(),"step","refill","edge","before")));f.e.drain();
                equal(actor.equals(B)?Battle.Zone.PLAY_AREA:Battle.Zone.VOID,soul.zone);
            }
            equal(30,f.e.card(hero).health);
        });
        checks.run("soul has independent health buffs and disappears with original",()->{
            var f=new CardDesignAcceptance(content);var target=f.card("useless",B,Battle.Zone.PLAY_AREA);
            var spell=f.card("soul_link",A,Battle.Zone.PLAY_AREA);f.run(spell,"tobattle:soul_link",target.id);
            var soul=f.e.state.cards.values().stream().filter(c->c.definition.id().equals("tobattle_catalog:linked_soul")).findFirst().orElseThrow();
            var buff=f.card("small_blessing",B,Battle.Zone.PLAY_AREA);f.run(buff,"tobattle_catalog:effects",soul.id);
            equal(Math.max(1,target.health/2)+1,soul.health);equal(target.definition.attack(),target.attack);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(target.id,7,spell.id,Map.of(),A)));f.e.drain();
            equal(Battle.Zone.VOID,soul.zone);
        });
        checks.run("healing weapon description follows increased program bonus",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.equipped("priest_weapon",A);
            f.e.card(f.e.state.players.get(A).hero).pose=new BoardGeometry.Pose(0,0,0);f.e.card(f.e.state.players.get(B).hero).pose=new BoardGeometry.Pose(0,-30,0);new BattleAttacks(f.e).attack(f.e.state.players.get(A).hero,null,true,result->{});f.e.drain();
            check(f.text(weapon).contains("Бонус лечения 2"),"Stale healing bonus: "+f.text(weapon));
        });
        checks.run("soul altar gives the killed enemy creature card to its owner",()->{
            var f=new CardDesignAcceptance(content);f.card("soul_altar",A,Battle.Zone.PLAY_AREA);
            var target=f.card("club",B,Battle.Zone.PLAY_AREA);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(target.id,1,f.e.state.players.get(A).hero,Map.of(),A)));f.e.drain();
            check(f.e.state.cards.values().stream().anyMatch(c->c.controller.equals(A)&&c.zone==Battle.Zone.HAND&&c.definition.id().equals(target.definition.id())),"Altar did not give card");
        });
        checks.run("public snapshots resolve dynamic slots and repeated reads preserve battle state",()->{
            var definitions=new LinkedHashMap<>(content.cards());var programs=new LinkedHashMap<>(content.programs());
            var original=content.card("tobattle_catalog:hero");var hooks=new HashMap<>(original.programs());hooks.put(CardDefinition.Hook.BATTLE_START,"test:setup_bonus");
            definitions.put(original.id(),new CardDefinition(original.id(),original.type(),original.cost(),original.attack(),original.maxHealth(),original.durability(),original.departure(),original.tags(),original.name(),original.description(),hooks,original.listeners(),original.data(),original.properties(),original.concealed(),original.cleanup(),original.continuousAccess(),original.collectible()));
            programs.put("test:setup_bonus",new BattleContent.Program("test:setup_bonus","return function(c) return api.perform('create_card',{definition='tobattle_catalog:mentor',zone='play_area'},function(r) return api.finish() end) end"));
            var pack=new BattleContent(definitions,programs);
            var deck=Collections.nCopies(6,"tobattle_catalog:blood_bolt");
            var battle=new Battle(pack,new LuaEffectRuntime(),new Battle.Participant(A,original.id(),deck),new Battle.Participant(B,original.id(),deck),12345);
            try {
                equal(Battle.Status.APPLIED,battle.mulligan(A,false,battle.revision()).status());equal(Battle.Status.APPLIED,battle.mulligan(B,false,battle.revision()).status());
                long revision=battle.revision();var view=battle.view(A);
                var spell=view.cards().stream().filter(c->c.zone()==Battle.Zone.HAND&&c.controller().equals(A)).findFirst().orElseThrow();
                check(spell.face().description().contains("5 урона"),"Unresolved spell bonus: "+spell.face().description());
                equal(view,battle.view(A));equal(revision,battle.revision());
            } finally {battle.close();}
        });
        ArmorAcceptance.run(content,checks);
        checks.finish(Path.of(args[1]));
    }
}





