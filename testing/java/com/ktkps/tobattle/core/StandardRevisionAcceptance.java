package com.ktkps.tobattle.core;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.content.ContentCatalog;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.core.CardDesignAcceptance.A;
import static com.ktkps.tobattle.core.CardDesignAcceptance.B;

final class StandardRevisionAcceptance {
    static void run(Checks checks,ContentCatalog catalog){
        var content=catalog.collection().battle();
        checks.run("revision: deleted cards have no release definitions or deck references",()->{
            var deleted=Set.of("tobattle_catalog:creature_limit","tobattle_catalog:double_strike","tobattle_catalog:healing_house");
            for(String id:deleted)check(!content.cards().containsKey(id),"Deleted card remains "+id);
            for(var deck:catalog.collection().decks().values())check(Collections.disjoint(deck.cards(),deleted),"Deleted card in deck");
        });
        checks.run("revision: key word inflections and armor are highlighted from datapack metadata",()->{
            for(var pair:List.of(List.of("harvest","поглощаете"),List.of("purification","Очищает"),List.of("absorb_draw","Броня"),List.of("angry_pig","Бодрость"),List.of("night_ray","Бодрость"))){
                var c=content.card("tobattle_catalog:"+pair.get(0));var face=Battle.face(c,c.cost());var terms=new HashMap<String,String>();
                for(var keyword:face.keywords())terms.put(catalog.texts().text(keyword.title(),"ru_ru",face.values()),keyword.title());
                var text=catalog.texts().text(face.description(),"ru_ru",face.values());var marked=new ArrayList<String>();
                com.ktkps.tobattle.client.render.CardTextLayout.highlight(text,terms).visit((style,part)->{if(style.getInsertion()!=null)marked.add(part.toLowerCase(Locale.ROOT));return Optional.empty();},net.minecraft.network.chat.Style.EMPTY);
                check(marked.contains(pair.get(1).toLowerCase(Locale.ROOT)),"Unhighlighted keyword "+pair);
            }
            for(var c:content.cards().values()){
                var text=catalog.texts().text(c.description(),"ru_ru",Battle.face(c,c.cost()).values());
                check(!text.toLowerCase(Locale.ROOT).contains("рывок")&&!text.toLowerCase(Locale.ROOT).contains("скорость"),"Old keyword "+c.id());
            }
        });
        checks.run("revision: slime destroys every enemy board item and leaves hands and own items alone",()->{
            var f=new CardDesignAcceptance(content);var own=f.card("training_blade",A,Battle.Zone.PLAY_AREA);var first=f.card("training_blade",B,Battle.Zone.PLAY_AREA);var second=f.card("shooter_weapon",B,Battle.Zone.PLAY_AREA);var hand=f.card("training_blade",B,Battle.Zone.HAND);
            var slime=f.card("slime",A,Battle.Zone.PLAY_AREA);f.e.hook(slime,CardDefinition.Hook.PLAY,null);f.e.drain();
            equal(Battle.Zone.VOID,first.zone);equal(Battle.Zone.VOID,second.zone);equal(Battle.Zone.PLAY_AREA,own.zone);equal(Battle.Zone.HAND,hand.zone);
        });
        checks.run("revision: sharpening selects an unequipped own weapon and adds 3 attack and 1 durability",()->{
            var f=new CardDesignAcceptance(content);var selected=f.card("training_blade",A,Battle.Zone.PLAY_AREA);var enemy=f.card("training_blade",B,Battle.Zone.PLAY_AREA);var spell=f.card("weapon_buff",A,Battle.Zone.PLAY_AREA);
            var choice=BattleTargeting.query(f.e,spell);check(choice.options().stream().anyMatch(r->r.identity().equals(Long.toString(selected.id))),"Own weapon missing");check(choice.options().stream().noneMatch(r->r.identity().equals(Long.toString(enemy.id))),"Enemy weapon offered");
            f.run(spell,"tobattle_catalog:weapon_buff",selected.id);equal(6,selected.attack);equal(3,selected.durability);equal(3,enemy.attack);
            var pig=f.card("battle_pig",A,Battle.Zone.PLAY_AREA);f.equipped("shooter_weapon",A);f.e.hook(pig,CardDefinition.Hook.PLAY,null);f.e.drain();
        });
        checks.run("revision: visual metadata survives wire transfer without gameplay armor",()->{
            var pig=content.card("tobattle_catalog:battle_pig");var face=Battle.face(pig,pig.cost());check(face.art().entityVisual().saddled(),"No saddle");
            var skeleton=content.card("tobattle_catalog:skeleton_archer");var visual=Battle.face(skeleton,skeleton.cost()).art().entityVisual();equal("toot_horn",visual.armPose());equal("minecraft:goat_horn",visual.equipment().get("mainhand"));
            var fan=content.card("tobattle_catalog:pigstep_fan");var armor=Battle.face(fan,fan.cost()).art().entityVisual().equipment();for(String slot:List.of("head","chest","legs","feet"))check(armor.get(slot).startsWith("minecraft:chainmail_"),"Missing chainmail "+slot);equal(0,fan.initialArmor());
            var gson=new com.google.gson.Gson();equal(face,gson.fromJson(gson.toJson(face),Battle.Face.class));
            for(var pose:net.minecraft.world.entity.Pose.values())new Battle.EntityVisual("",Map.of(),225,false,pose.name().toLowerCase(Locale.ROOT),"");
            for(var pose:net.minecraft.client.model.HumanoidModel.ArmPose.values())try(var scope=com.ktkps.tobattle.client.render.PortraitPose.use(pose.name().toLowerCase(Locale.ROOT))){new Battle.EntityVisual("",Map.of(),225,false,"",pose.name().toLowerCase(Locale.ROOT));}
        });
        checks.run("revision: generic native arm poses nest and restore shared model state",()->{
            var mesh=net.minecraft.client.model.HumanoidModel.createMesh(net.minecraft.client.model.geom.builders.CubeDeformation.NONE,0);
            var model=new net.minecraft.client.model.HumanoidModel<>(net.minecraft.client.model.geom.builders.LayerDefinition.create(mesh,64,64).bakeRoot());
            model.rightArmPose=net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK;model.leftArmPose=net.minecraft.client.model.HumanoidModel.ArmPose.ITEM;
            try(var outer=com.ktkps.tobattle.client.render.PortraitPose.use("toot_horn")){
                com.ktkps.tobattle.client.render.PortraitPose.apply(model,net.minecraft.world.entity.HumanoidArm.RIGHT);equal(net.minecraft.client.model.HumanoidModel.ArmPose.TOOT_HORN,model.rightArmPose);
                try(var inner=com.ktkps.tobattle.client.render.PortraitPose.use("spyglass")){
                    com.ktkps.tobattle.client.render.PortraitPose.apply(model,net.minecraft.world.entity.HumanoidArm.LEFT);equal(net.minecraft.client.model.HumanoidModel.ArmPose.SPYGLASS,model.leftArmPose);
                }
                equal(net.minecraft.client.model.HumanoidModel.ArmPose.ITEM,model.leftArmPose);equal(net.minecraft.client.model.HumanoidModel.ArmPose.TOOT_HORN,model.rightArmPose);
            }
            equal(net.minecraft.client.model.HumanoidModel.ArmPose.BLOCK,model.rightArmPose);equal(net.minecraft.client.model.HumanoidModel.ArmPose.ITEM,model.leftArmPose);
        });
    }
}
