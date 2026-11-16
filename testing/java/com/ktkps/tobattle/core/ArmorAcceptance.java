package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.*;
import static com.ktkps.tobattle.core.EffectRuntime.*;

/** Native armor contracts use the real health transaction and modifier lifetime ledger. */
final class ArmorAcceptance {
    private static BattleState.Card hero(CardDesignAcceptance f){return f.e.card(f.e.state.players.get(A).hero);}
    private static void grant(CardDesignAcceptance f,BattleState.Card target,int amount,Term term){
        f.e.modifiers.add(hero(f).id,target.id,Property.ARMOR,Operation.ADD,amount,term,false);f.e.modifiers.refresh();
    }
    private static void hit(CardDesignAcceptance f,BattleState.Card target,BattleState.Card source,int amount){
        f.e.applyDamage(List.of(new Hit(target.id,amount,source.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key()))));f.e.drain();
    }
    private static void magic(CardDesignAcceptance f,BattleState.Card target,BattleState.Card source,int amount){
        f.e.applyDamage(List.of(new Hit(target.id,amount,source.id)));f.e.drain();
    }
    static void run(BattleContent content,Checks checks){
        checks.run("armor: physical damage reduces by current armor and spends one per hit",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var source=f.card("fiend",B,Battle.Zone.PLAY_AREA);
            grant(f,h,3,Term.permanent());hit(f,h,source,5);equal(28,h.health);equal(2,h.armor);
            hit(f,h,source,5);equal(25,h.health);equal(1,h.armor);
            hit(f,h,source,5);equal(21,h.health);equal(0,h.armor);
        });
        checks.run("armor: positive damage floors at one, one and zero never spend armor",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var source=f.card("fiend",B,Battle.Zone.PLAY_AREA);
            grant(f,h,5,Term.permanent());hit(f,h,source,2);equal(29,h.health);equal(4,h.armor);
            hit(f,h,source,1);hit(f,h,source,0);equal(28,h.health);equal(4,h.armor);
        });
        checks.run("armor: spells and direct health changes bypass without spending",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var source=f.card("absorb_draw",B,Battle.Zone.HAND);
            grant(f,h,3,Term.permanent());magic(f,h,source,5);equal(25,h.health);equal(3,h.armor);
            new BattleHealth(f.e).direct(List.of(new HealthAction("add",h.id,-2,source.id,Map.of())));equal(23,h.health);equal(3,h.armor);
        });
        checks.run("armor: creature health takes one scalar physical hit",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("fiend",A,Battle.Zone.PLAY_AREA);var source=f.card("training_blade",B,Battle.Zone.HAND);
            var before=unit.health;grant(f,unit,4,Term.permanent());hit(f,unit,source,3);
            equal(before-1,unit.health);equal(3,unit.armor);
        });
        checks.run("armor: grouped hits use staged armor and invalid arithmetic cannot spend it",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var source=f.card("fiend",B,Battle.Zone.PLAY_AREA);grant(f,h,2,Term.permanent());
            f.e.applyDamage(List.of(new Hit(h.id,4,source.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key())),new Hit(h.id,4,source.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key()))));equal(25,h.health);equal(0,h.armor);
            grant(f,h,3,Term.permanent());int health=h.health;
            try{f.e.applyDamage(List.of(new Hit(h.id,Integer.MAX_VALUE,source.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key())),new Hit(h.id,Integer.MAX_VALUE,source.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key()))));throw new AssertionError("Expected overflow");}
            catch(ArithmeticException expected){equal(health,h.health);equal(3,h.armor);}
        });
        checks.run("armor: expiry removes remaining temporary grant without consuming permanent grant",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var source=f.card("fiend",B,Battle.Zone.PLAY_AREA);
            grant(f,h,5,new Term(Duration.BOUNDARY,Edge.TURN_START,A,1,Set.of()));grant(f,h,3,Term.permanent());hit(f,h,source,4);equal(7,h.armor);
            f.e.modifiers.boundary(Edge.TURN_START);f.e.modifiers.refresh();equal(3,h.armor);
        });
        checks.run("armor: armed hero attacks protect hero health only, spells bypass armor and equipment",()->{
            var f=new CardDesignAcceptance(content);var h=hero(f);var weapon=f.equipped("rage_weapon",A);
            f.equipped("training_blade",B);var attacker=f.e.card(f.e.state.players.get(B).hero);
            grant(f,h,3,Term.permanent());
            var results=f.e.applyDamage(List.of(new Hit(h.id,3,attacker.id,Map.of(DamageType.KEY,DamageType.PHYSICAL.key(),"origin","attack","tobattle:side","front"))));f.e.drain();
            equal(29,h.health);equal(2,h.armor);
            check(results.stream().noneMatch(r->r.target()==weapon.id),"A hero health hit damaged equipped item");
            check(results.stream().anyMatch(r->r.target()==h.id&&r.amount()==1),"Armed hero bypassed armor");
            int strength=weapon.attack;var spell=f.card("absorb_draw",B,Battle.Zone.HAND);magic(f,h,spell,4);
            equal(25,h.health);equal(2,h.armor);equal(strength+1,weapon.attack);
        });
        checks.run("armor: public stats and state copies carry armor, concealed faces do not",()->{
            var f=new CardDesignAcceptance(content);var unit=f.card("fiend",A,Battle.Zone.PLAY_AREA);grant(f,unit,4,Term.permanent());
            equal(4,Battle.cardView(f.e.state,unit,A).visibleStats().armor());equal(4,f.e.state.copy().cards.get(unit.id).armor);
            unit.revealed=false;check(Battle.cardView(f.e.state,unit,B).visibleStats()==null,"Hidden armor leaked");
        });
    }
}
