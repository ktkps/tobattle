package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.CollectionContent;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;

/** Author-owned expectations for the new berserker, using the actual release pack. */
public final class BerserkAcceptance {
    private BerserkAcceptance() {}
    private static long hero(CardDesignAcceptance f,UUID actor){return f.e.state.players.get(actor).hero;}
    private static void hit(CardDesignAcceptance f,long target,int amount){f.e.applyDamage(List.of(new EffectRuntime.Hit(target,amount,hero(f,B))),null);f.e.drain();}
    public static void run(Checks checks,CollectionContent collection){
        var content=collection.battle();
        checks.run("berserk: exactly 30 collectible cards and twelve definitions",()->{
            var deck=collection.decks().get("tobattle_catalog:berserk");equal(30,deck.cards().size());equal(12,new HashSet<>(deck.cards()).size());
            equal(4L,deck.cards().stream().filter("tobattle_catalog:energy"::equals).count());
            check(collection.rules().validate(deck.cards()).valid(),"Invalid berserker deck");
            check(!content.cards().containsKey("tobattle_catalog:berserk_weapon"),"Old weapon retained");
            check(!content.cards().containsKey("tobattle_catalog:absorb_five"),"Old exclusive spell retained");
            equal(2,content.card("tobattle_catalog:training_blade").cost());
            var weapon=content.card("tobattle_catalog:rage_weapon");equal(4,weapon.cost());equal(4,weapon.attack());equal(2,weapon.durability());
        });
        checks.run("berserk: absorption and positive health damage each grow equipped weapon once",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);
            f.card("energy",A,Battle.Zone.DRAW);var shield=f.card("absorb_draw",A,Battle.Zone.PLAY_AREA);f.run(shield,"tobattle_catalog:absorption",null);
            hit(f,hero(f,A),2);equal(30,f.e.card(hero(f,A)).health);equal(5,weapon.attack);
            hit(f,hero(f,A),3);equal(28,f.e.card(hero(f,A)).health);equal(6,weapon.attack);
            hit(f,hero(f,A),0);equal(6,weapon.attack);
        });
        checks.run("berserk: simultaneous hits reserve absorption independently and each grow weapon",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);f.card("energy",A,Battle.Zone.DRAW);
            var shield=f.card("absorb_draw",A,Battle.Zone.PLAY_AREA);f.run(shield,"tobattle_catalog:absorption",null);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(hero(f,A),2,hero(f,B)),new EffectRuntime.Hit(hero(f,A),2,hero(f,B))),null);f.e.drain();
            equal(29,f.e.card(hero(f,A)).health);equal(6,weapon.attack);
        });
        checks.run("berserk: rage survives two lethal retaliations and reuses growth for second attack",()->{
            var f=new CardDesignAcceptance(content);f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);f.card("training_blade",B,Battle.Zone.PLAY_AREA);
            f.e.modifiers.add(hero(f,B),hero(f,B),EffectRuntime.Property.RETALIATION_ALLOWED,EffectRuntime.Operation.SET,true,EffectRuntime.Term.permanent(),false);f.e.settle();
            check(f.e.combat.canRetaliate(f.e.card(hero(f,B))),"Tavern did not enable retaliation");f.e.card(hero(f,A)).health=2;
            var rage=f.card("rage",A,Battle.Zone.PLAY_AREA);f.run(rage,"tobattle_catalog:rage",null);
            equal(1,f.e.card(hero(f,A)).health);equal(21,f.e.card(hero(f,B)).health);check(!f.e.finished(),"Protected attacker died");
        });
        checks.run("berserk: direct health loss is not received damage",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);
            var bonds=f.card("blood_bonds",A,Battle.Zone.PLAY_AREA);f.run(bonds,"tobattle_catalog:blood_bonds",null);
            equal(15,f.e.card(hero(f,A)).health);equal(4,weapon.attack);
        });
        checks.run("berserk: tavern enables hero retaliation",()->{
            var f=new CardDesignAcceptance(content);f.card("training_blade",A,Battle.Zone.PLAY_AREA);
            check(!f.e.combat.canRetaliate(f.e.card(hero(f,A))),"Hero retaliates without tavern");
            f.card("berserk_tavern",A,Battle.Zone.PLAY_AREA);check(f.e.combat.canRetaliate(f.e.card(hero(f,A))),"Tavern did not enable retaliation");
        });
        checks.run("berserk: rage attacks same sole enemy twice and spends both durability",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);
            var rage=f.card("rage",A,Battle.Zone.PLAY_AREA);f.run(rage,"tobattle_catalog:rage",null);
            equal(22,f.e.card(hero(f,B)).health);equal(Battle.Zone.VOID,weapon.zone);equal(0,weapon.durability);
        });
        checks.run("berserk: rage with one durability cannot invent a second armed attack",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);
            f.e.modifiers.add(weapon.id,weapon.id,EffectRuntime.Property.DURABILITY,EffectRuntime.Operation.ADD,-1,EffectRuntime.Term.permanent(),false);f.e.settle();
            var rage=f.card("rage",A,Battle.Zone.PLAY_AREA);f.run(rage,"tobattle_catalog:rage",null);
            equal(26,f.e.card(hero(f,B)).health);equal(Battle.Zone.VOID,weapon.zone);
        });
        checks.run("berserk: rage prevents lethal damage and direct loss only until own turn ends",()->{
            var f=new CardDesignAcceptance(content);f.e.card(hero(f,A)).health=2;
            var rage=f.card("rage",A,Battle.Zone.PLAY_AREA);f.run(rage,"tobattle_catalog:rage",null);
            hit(f,hero(f,A),100);equal(1,f.e.card(hero(f,A)).health);check(!f.e.finished(),"Protected hero died");
            var bonds=f.card("blood_bonds",A,Battle.Zone.PLAY_AREA);f.run(bonds,"tobattle_catalog:blood_bonds",null);equal(1,f.e.card(hero(f,A)).health);
            f.e.expireTurnModifiers();f.e.drain();equal(0,f.e.card(hero(f,A)).minimumHealth);
            hit(f,hero(f,A),1);check(f.e.finished(),"Immortality did not expire");
        });
        checks.run("berserk: enemy piglets have speed and respect enemy creature slots",()->{
            var f=new CardDesignAcceptance(content);var piglin=f.card("piglin_brawler",A,Battle.Zone.PLAY_AREA);f.run(piglin,"tobattle_catalog:enemy_pigs",null);
            var pigs=f.e.state.cards.values().stream().filter(c->c.controller.equals(B)&&c.definition.id().equals("tobattle_catalog:angry_pig")).toList();equal(2,pigs.size());
            f.e.state.active=B;
            for(var pig:pigs){equal(1,pig.attack);equal(1,pig.maximumHealth);check(pig.entryAttackAllowed,"Piglet has no speed");check(f.e.combat.readyToAttack(pig),"Piglet not ready on opponent turn");}
            var blocked=new CardDesignAcceptance(content);for(int i=0;i<3;i++)blocked.card("club",B,Battle.Zone.PLAY_AREA);
            var source=blocked.card("piglin_brawler",A,Battle.Zone.PLAY_AREA);blocked.run(source,"tobattle_catalog:enemy_pigs",null);
            equal(4L,blocked.e.state.cards.values().stream().filter(c->c.controller.equals(B)&&c.zone==Battle.Zone.PLAY_AREA&&c.type()==CardDefinition.Type.CREATURE).count());
        });
        checks.run("berserk: squire draws actual weapon without discount",()->{
            var f=new CardDesignAcceptance(content);var weapon=f.card("rage_weapon",A,Battle.Zone.DRAW);f.card("club",A,Battle.Zone.DRAW);
            var squire=f.card("weapon_squire",A,Battle.Zone.PLAY_AREA);f.run(squire,"tobattle_catalog:tutor",null);
            equal(Battle.Zone.HAND,weapon.zone);equal(4,weapon.cost);equal(1,squire.attack);equal(1,squire.maximumHealth);
        });
        checks.run("berserk: wolf death grants four persistent absorption",()->{
            var f=new CardDesignAcceptance(content);var wolf=f.card("shield_wolf",A,Battle.Zone.PLAY_AREA);hit(f,wolf.id,2);
            equal(Battle.Zone.VOID,wolf.zone);hit(f,hero(f,A),4);equal(30,f.e.card(hero(f,A)).health);
            hit(f,hero(f,A),1);equal(29,f.e.card(hero(f,A)).health);
        });
        checks.run("berserk: retaliation reduction has floor one and precedes absorption",()->{
            var f=new CardDesignAcceptance(content);f.card("husic_house",A,Battle.Zone.PLAY_AREA);
            f.card("energy",A,Battle.Zone.DRAW);var shield=f.card("absorb_draw",A,Battle.Zone.PLAY_AREA);f.run(shield,"tobattle_catalog:absorption",null);
            var weapon=f.card("rage_weapon",A,Battle.Zone.PLAY_AREA);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(hero(f,A),4,hero(f,B),Map.of("origin","retaliation"),B)),null);f.e.drain();
            equal(30,f.e.card(hero(f,A)).health);equal(5,weapon.attack);
            f.e.applyDamage(List.of(new EffectRuntime.Hit(hero(f,A),1,hero(f,B),Map.of("origin","retaliation"),B)),null);f.e.drain();equal(29,f.e.card(hero(f,A)).health);
        });
        checks.run("berserk: provoke and its five absorption expire at next own start",()->{
            var f=new CardDesignAcceptance(content);var shield=f.card("forced_opponents",A,Battle.Zone.PLAY_AREA);f.run(shield,"tobattle_catalog:forced_opponents",null);
            hit(f,hero(f,A),5);equal(30,f.e.card(hero(f,A)).health);check(f.e.card(hero(f,A)).targetPriority>0,"No provoke");
            f.e.startTurnModifiers();f.e.turnStep("start_effects",true);f.e.drain();equal(0,f.e.card(hero(f,A)).targetPriority);
            var fresh=new CardDesignAcceptance(content);var unused=fresh.card("forced_opponents",A,Battle.Zone.PLAY_AREA);fresh.run(unused,"tobattle_catalog:forced_opponents",null);
            fresh.e.startTurnModifiers();fresh.e.turnStep("start_effects",true);fresh.e.drain();hit(fresh,hero(fresh,A),1);equal(29,fresh.e.card(hero(fresh,A)).health);
        });
        checks.run("berserk: beast and monster are independent explicit tags",()->{
            check(content.card("tobattle_catalog:shield_wolf").tags().contains("tobattle:beast"),"Wolf is not a beast");
            var tags=content.card("tobattle_catalog:piglin_brawler").tags();check(tags.contains("tobattle:monster")&&!tags.contains("tobattle:undead"),"Piglin categories incorrect");
        });
    }
}
