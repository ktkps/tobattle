package com.ktkps.tobattle.core;

import java.util.*;
import com.ktkps.tobattle.core.BattleState.Card;
import static com.ktkps.tobattle.core.EffectRuntime.*;
import static com.ktkps.tobattle.core.BattleChange.Kind.*;

/** Atomic scalar health and durability groups. Each logical intent is transformed once. */
final class BattleHealth {
    private final BattleExecution e;
    BattleHealth(BattleExecution execution){e=execution;}
    private record Resource(long card){}
    private List<Resource> resources(Card card,Map<String,Object> data){return List.of(new Resource(card.id));}
    List<HealthResult> apply(List<HealthAction> requested){return apply(requested,null);}
    List<HealthResult> apply(List<HealthAction> requested,Card weaponWear){
        if(requested.size()>2048)throw new IllegalArgumentException("Vital group too large");
        var transaction=e.actions.transaction();var plans=new ArrayList<BattleActions.Resolution>();
        for(var r:requested){
            e.work.step();if(r.amount()<0||!Set.of("damage","heal","repair").contains(r.kind()))throw new IllegalArgumentException("Invalid vital action");
            e.card(r.target());if(r.source()>0)e.card(r.source());
            if(r.actor()!=null&&!e.state.players.containsKey(r.actor()))throw new IllegalArgumentException("Unknown actor");
            if(r.kind().equals("damage")){DamageType.from(r.data());EffectVisual.from(r.data());}
            if(r.data().containsKey("tobattle:damage_weapon")&&!(r.data().get("tobattle:damage_weapon") instanceof Boolean))throw new IllegalArgumentException("damage_weapon must be boolean");
        }
        for(var r:requested){
            long origin=r.source()<0?0:r.source()==0?e.source():r.source();
            var actor=r.actor()!=null?r.actor():origin==0?e.card(r.target()).controller:e.actor(origin);
            var plan=transaction.plan(e.actions.seed(r.kind(),r.target(),r.amount(),origin,actor,r.data()));plans.add(plan);transaction.results.add(plan);
        }
        var staged=new LinkedHashMap<Resource,Integer>();var groups=new ArrayList<List<HealthResult>>();var all=new ArrayList<HealthResult>();
        var armorUses=new LinkedHashMap<Long,Integer>();
        var armorReductions=new ArrayList<Map<Long,Integer>>();
        for(var plan:plans){
            var i=plan.intent();var victim=e.card(i.target());
            var targets=resources(victim,i.data());
            var group=new ArrayList<HealthResult>();
            var reductions=new HashMap<Long,Integer>();
            if(plan.outcome()==Outcome.APPLIED && i.kind().equals("damage") && i.amount()>1 && i.damageType()==DamageType.PHYSICAL) {
                // A physical hit spends one armor only when some damage is prevented.
                for(var key:targets)if(!reductions.containsKey(key.card)) {
                    var card=e.card(key.card);
                    int armor=card.armor-armorUses.getOrDefault(card.id,0);
                    int prevented=Math.min(Math.max(0,armor),i.amount()-1);
                    reductions.put(card.id,prevented);
                    if(prevented>0)armorUses.merge(card.id,1,Math::addExact);
                }
            }
            armorReductions.add(reductions);
            for(var key:targets){
                var card=e.card(key.card);int before=staged.getOrDefault(key,card.value()),after=before;
                if(plan.outcome()==Outcome.APPLIED){
                    int damage=i.amount()-reductions.getOrDefault(card.id,0);
                    after=i.kind().equals("damage")?Math.subtractExact(before,damage):(int)Math.min(card.maximum(),(long)before+i.amount());
                    int floor=card.type()==CardDefinition.Type.ITEM?0:card.minimumHealth;if(floor>0)after=Math.max(floor,after);
                    staged.put(key,after);
                }
                int amount=plan.outcome()!=Outcome.APPLIED?0:i.kind().equals("damage")?Math.subtractExact(before,after):Math.subtractExact(after,before);
                var r=new HealthResult(card.id,amount,before,after,plan.outcome(),i.kind(),i.originalTarget(),i.originalAmount());group.add(r);all.add(r);
            }
            groups.add(group);
        }
        // No state, reservations or author charges are committed until all arithmetic is valid.
        if(weaponWear!=null){var key=new Resource(weaponWear.id);staged.put(key,Math.subtractExact(staged.getOrDefault(key,weaponWear.value()),1));}
        transaction.commit();staged.forEach((key,value)->e.card(key.card).value(value));
        armorUses.forEach((card,units)->{e.modifiers.consumeArmor(card,units);e.change(CARD_UPDATED,card,"ARMOR");});
        long id=plans.isEmpty()?0:++e.state.effectGroup;
        var facts=new ArrayList<BattleTriggers.Delivery>();
        for(int n=0;n<plans.size();n++){
            var plan=plans.get(n);var i=plan.intent();var group=groups.get(n);facts.add(e.actionFact(plan,id));if(plan.outcome()!=Outcome.APPLIED)continue;
            String cause=i.kind().toUpperCase(Locale.ROOT);
            var byCard=new LinkedHashMap<Long,List<HealthResult>>();
            for(var r:group)byCard.computeIfAbsent(r.target(),ignored->new ArrayList<>()).add(r);
            for(var entry:byCard.entrySet()){
                var card=e.card(entry.getKey());var changes=entry.getValue();
                if(changes.stream().anyMatch(r->r.before()!=r.after())){e.healthProvenance(card,i.source(),cause,id);card.healthActor=i.actor();}
                var value=changes.getFirst();
                int amount=changes.stream().mapToInt(HealthResult::amount).max().orElse(0);
                e.change(i.kind().equals("damage")?DAMAGE_APPLIED:HEALTH_RESTORED,card.id,i.source(),id,
                        new BattleChange.Health(value.before(),value.after(),amount,i.kind().equals("damage")?i.damageType():null,i.kind().equals("damage")?EffectVisual.from(i.data()):null),cause);
            }
            int armorPrevented=armorReductions.get(n).getOrDefault(i.target(),0),resolved=i.amount()-armorPrevented;
            var values=new LinkedHashMap<String,Object>();if(i.kind().equals("damage"))values.put("damage_type",i.damageType().key());values.put("amount",resolved);values.put("armor_prevented",armorPrevented);values.put("absorbed",plan.absorbed());values.put("received",Math.addExact(i.amount(),plan.absorbed()));values.put("requested",i.originalAmount());values.put("resolved",resolved);values.put("changes",group.stream().map(this::receipt).toList());if(group.size()==1){values.put("before",group.getFirst().before());values.put("after",group.getFirst().after());}values.put("intent",new ProgramData.Reference(e.id,ProgramData.Kind.INTENT,Long.toString(i.id())));values.put("data",i.data());
            var victim=e.card(i.target());
            facts.add(e.fact(BattleSignal.Kind.HEALTH_CHANGED.key(),victim,null,null,cause,id,values,e.state.players.keySet(),e.snapshots(victim),i.source(),i.actor()));
            facts.add(e.fact((i.kind().equals("damage")?BattleSignal.Kind.DAMAGE_RESOLVED:BattleSignal.Kind.HEALING_RESOLVED).key(),victim,null,null,cause,id,values,e.state.players.keySet(),e.snapshots(victim),i.source(),i.actor()));
        }
        // Show the atomic hit first, then wear and its adjacent hero projection together.
        if(weaponWear!=null)e.change(WEAPON_WORN,weaponWear.id,"DURABILITY");
        BattleEquipment.projectHero(e);
        e.publish(facts.toArray(BattleTriggers.Delivery[]::new));e.settle();return List.copyOf(all);
    }
    private Map<String,Object> receipt(HealthResult r){var m=new LinkedHashMap<String,Object>();m.put("target",new ProgramData.Reference(e.id,ProgramData.Kind.CARD,Long.toString(r.target())));m.put("before",r.before());m.put("after",r.after());m.put("amount",r.amount());return Map.copyOf(m);}
    List<HealthResult> direct(List<HealthAction> changes){
        if(changes.size()>1024)throw new IllegalArgumentException("Direct group too large");
        var staged=new LinkedHashMap<Resource,Integer>();var results=new ArrayList<HealthResult>();
        for(var c:changes){
            if(!Set.of("add","set").contains(c.kind()))throw new IllegalArgumentException("Direct resource requires add/set");
            var card=e.card(c.target());boolean eligible=card.zone==Battle.Zone.PLAY_AREA&&card.alive()&&card.type()!=CardDefinition.Type.SPELL;
            for(var key:resources(card,c.data())){
                int before=staged.getOrDefault(key,card.value());int next=eligible?Math.min(card.maximum(),c.kind().equals("add")?Math.addExact(before,c.amount()):c.amount()):before;
                int floor=card.type()==CardDefinition.Type.ITEM?0:card.minimumHealth;if(eligible&&floor>0)next=Math.max(floor,next);
                if(eligible)staged.put(key,next);results.add(new HealthResult(card.id,next-before,before,next,eligible?Outcome.APPLIED:Outcome.SKIPPED,"direct",card.id,c.amount()));
            }
        }
        staged.forEach((key,value)->e.card(key.card).value(value));
        for(var r:results)if(r.before()!=r.after()){
            var card=e.card(r.target());e.healthProvenance(card,e.source(),"DIRECT");
            e.change(CARD_CHANGED,card.id,e.source(),0,new BattleChange.Health(r.before(),r.after(),r.amount()),"DIRECT");
            e.publish(e.fact(BattleSignal.Kind.HEALTH_CHANGED.key(),card,null,null,"DIRECT",0,receipt(r)));
        }
        BattleEquipment.projectHero(e);e.settle();return List.copyOf(results);
    }

}
