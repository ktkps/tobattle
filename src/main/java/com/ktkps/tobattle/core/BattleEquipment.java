package com.ktkps.tobattle.core;

import java.util.UUID;

/** Owns equipment admission and explicit table-drop equip/unequip. Never replaces another item. */
final class BattleEquipment {
    static boolean active(BattleState.Card card){return card.type()!=CardDefinition.Type.ITEM||card.zone!=Battle.Zone.PLAY_AREA||card.equipped;}
    static String admission(BattleState state,UUID owner,long excluding){
        return state.cards.values().stream().filter(c->c.id!=excluding&&c.controller.equals(owner)&&c.zone==Battle.Zone.PLAY_AREA
                &&c.type()==CardDefinition.Type.ITEM).count()>=state.players.get(owner).itemLimit?"item_limit":null;
    }
    static void activate(BattleState state,BattleState.Card card){
        var used=new java.util.HashSet<Integer>();state.cards.values().stream().filter(c->c.id!=card.id&&c.controller.equals(card.controller)
                &&c.zone==Battle.Zone.PLAY_AREA&&c.type()==CardDefinition.Type.ITEM).forEach(c->used.add(c.itemSlot));
        if(card.itemSlot<0||used.contains(card.itemSlot)){int slot=0;while(used.contains(slot))slot++;card.itemSlot=slot;}
    }
    /** Equipment changes also change the hero's public projection, without mutating the hero. */
    static void projectHero(BattleExecution e){
        for(var participant:e.state.players.values()){
            var hero=e.state.cards.get(participant.hero);if(hero==null)continue;
            boolean changed=e.state.journal.known.entrySet().stream().anyMatch(entry->{
                var before=entry.getValue().get(hero.id);
                var after=Battle.cardView(e.state,hero,entry.getKey());
                if(before==null||before.visibleStats()==null||after.visibleStats()==null)return false;
                var a=before.visibleStats();var b=after.visibleStats();
                return a.weapon()!=b.weapon()||a.attack()!=b.attack()||a.durability()!=b.durability()
                        ||a.maximumDurability()!=b.maximumDurability()||!a.tags().equals(b.tags())
                        ||before.face()!=null&&after.face()!=null&&!before.face().printed().equals(after.face().printed());
            });
            if(changed)e.change(BattleChange.Kind.CARD_UPDATED,hero.id,"EQUIPMENT_UPDATED");
        }
    }
    static void position(BattleExecution e,UUID actor,BattleState.Card card,BoardGeometry.Pose pose){
        card.pose=pose;
        if(card.type()!=CardDefinition.Type.ITEM||!card.controller.equals(actor))return;
        var hero=e.state.cards.get(e.state.players.get(actor).hero);
        double a=Math.toRadians(-hero.pose.angle()),dx=pose.x()-hero.pose.x(),dy=pose.y()-hero.pose.y();
        boolean onHero=Math.abs(dx*Math.cos(a)-dy*Math.sin(a))<=BoardGeometry.WIDTH/2
                &&Math.abs(dx*Math.sin(a)+dy*Math.cos(a))<=BoardGeometry.HEIGHT/2;
        var current=e.combat.weapon(actor);boolean equipped=onHero&&(current==null||current.id==card.id);
        if(card.equipped!=equipped){card.equipped=equipped;e.change(BattleChange.Kind.CARD_UPDATED,hero.id,equipped?"ITEM_EQUIPPED":"ITEM_UNEQUIPPED");e.modifiers.refresh();e.resourceModifiers.refresh();}
    }
}
