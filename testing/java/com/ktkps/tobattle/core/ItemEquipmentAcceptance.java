package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.*;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

public final class ItemEquipmentAcceptance {
    public static void run(Checks checks,BattleContent base){
        checks.run("items: play onto own hero equips immediately, enemy hero and occupied socket do not",()->{
            for(boolean own:List.of(false,true))try(var f=new BattleFixture(base,"tobattle_catalog:training_blade","tobattle_catalog:shooter_weapon")){
                long first=f.find(A,"tobattle_catalog:training_blade",Battle.Zone.HAND),second=f.find(A,"tobattle_catalog:shooter_weapon",Battle.Zone.HAND),hero=f.view(A).hero();
                var target=f.card(A,f.view(own?A:B).hero()).pose();f.applied(f.battle.play(A,first,f.battle.revision(),target));
                equal(own?first:0L,f.card(A,hero).visibleStats().weapon());
                f.applied(f.battle.play(A,second,f.battle.revision(),f.card(A,hero).pose()));
                equal(own?first:second,f.card(A,hero).visibleStats().weapon());equal(Battle.Zone.PLAY_AREA,f.card(A,first).zone());equal(Battle.Zone.PLAY_AREA,f.card(A,second).zone());
                equal(Battle.SlotKind.ITEM,f.card(A,second).slot().kind());
            }
        });
        checks.run("items: two slots, explicit equip, manual swap, no replacement and ownership guards",()->{
            var cards=new HashMap<>(base.cards());var item=new CardDefinition("test:table_item",CardDefinition.Type.ITEM,0,5,0,5,CardDefinition.Departure.DEFAULT,Set.of(),"Table item","",Map.of(),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);cards.put(item.id(),item);
            try(var f=new BattleFixture(new BattleContent(cards,base.programs()),List.of(item.id(),item.id(),item.id()),List.of(),20)){
                equal(2,f.view(A).resources().get("item_limit"));
                f.play(A,item.id());long first=f.find(A,item.id(),Battle.Zone.PLAY_AREA);f.play(A,item.id());
                long second=f.view(A).cards().stream().filter(c->c.zone()==Battle.Zone.PLAY_AREA&&item.id().equals(c.visibleDefinition())&&c.id()!=first).findFirst().orElseThrow().id();
                equal(0L,f.card(A,f.view(A).hero()).visibleStats().weapon());
                long third=f.find(A,item.id(),Battle.Zone.HAND);equal("item_limit",f.battle.play(A,third,f.battle.revision()).reason());equal(Battle.Zone.HAND,f.card(A,third).zone());
                equal(0L,SlotTokens.project(f.view(A),A,f.view(A).cards()).stream().filter(t->t.kind()==Battle.SlotKind.ITEM&&A.equals(t.participant())&&t.available()).count());
                f.equip(A,first);f.applied(f.battle.reposition(A,second,f.battle.revision(),f.card(A,f.view(A).hero()).pose()));equal(first,f.card(A,f.view(A).hero()).visibleStats().weapon());equal(Battle.Zone.PLAY_AREA,f.card(A,second).zone());
                f.applied(f.battle.reposition(A,first,f.battle.revision(),new BoardGeometry.Pose(0,24,0)));equal(0L,f.card(A,f.view(A).hero()).visibleStats().weapon());equal(5,f.card(A,first).visibleStats().durability());
                f.equip(A,second);f.end();
                equal(null,f.battle.movableCard(B,second));equal("foreign_equipment",f.battle.reposition(B,second,f.battle.revision(),new BoardGeometry.Pose(0,0,0)).reason());
                f.applied(f.battle.reposition(B,first,f.battle.revision(),f.card(B,f.view(B).hero()).pose()));equal(0L,f.card(B,f.view(B).hero()).visibleStats().weapon());
                check(f.card(A,second).visibleStats().durability()==4,"Equipped attack did not spend durability");
            }
        });
        checks.run("items: passive effects switch off on table and accumulated state survives unequip",()->{
            var f=new CardDesignAcceptance(base);var item=f.card("double_strike",A,Battle.Zone.PLAY_AREA);var hero=f.e.card(f.e.state.players.get(A).hero);
            f.e.modifiers.refresh();equal(1,hero.attackCount);
            BattleEquipment.position(f.e,A,item,hero.pose);equal(2,hero.attackCount);
            item.durability--;int worn=item.durability;BattleEquipment.position(f.e,A,item,new BoardGeometry.Pose(45,0,0));equal(1,hero.attackCount);equal(worn,item.durability);
            BattleEquipment.position(f.e,A,item,hero.pose);equal(2,hero.attackCount);equal(worn,item.durability);
        });
        checks.run("items: slime destroys exactly equipped item or one random table item",()->{
            for(boolean equip:List.of(false,true)){
                var f=new CardDesignAcceptance(base);var a=f.e.cards.create("tobattle_catalog:training_blade",B,Battle.Zone.PLAY_AREA,false);var b=f.e.cards.create("tobattle_catalog:shooter_weapon",B,Battle.Zone.PLAY_AREA,false);f.e.drain();
                if(equip)BattleEquipment.position(f.e,B,f.e.card(a.card()),f.e.card(f.e.state.players.get(B).hero).pose);
                var slime=f.card("slime",A,Battle.Zone.PLAY_AREA);f.run(slime,"tobattle_catalog:effects",null);
                long alive=List.of(a.card(),b.card()).stream().filter(id->f.e.card(id).zone==Battle.Zone.PLAY_AREA).count();equal(1L,alive);
                if(equip)equal(Battle.Zone.VOID,f.e.card(a.card()).zone);
            }
        });
    }
}
