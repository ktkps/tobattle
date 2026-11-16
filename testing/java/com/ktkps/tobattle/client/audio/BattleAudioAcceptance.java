package com.ktkps.tobattle.client.audio;

import com.ktkps.tobattle.acceptance.Checks;
import com.ktkps.tobattle.core.*;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.client.audio.BattleAudio.Cue;

public final class BattleAudioAcceptance {
    public static void run(Checks checks){
        checks.run("audio: exact groups suppress replays but preserve separate simultaneous impacts",()->{
            var gate=new BattleSoundGate();
            var first=new BattleSound(Cue.DAMAGE,1,10,8,null);
            check(gate.accept(first,0),"First impact rejected");
            check(!gate.accept(first,1_000_000_000L),"Delayed replay repeated impact");
            check(!gate.accept(new BattleSound(Cue.DAMAGE,1,11,8,null),2_000_000_000L),"Grouped target repeated impact");
            check(gate.accept(new BattleSound(Cue.DAMAGE,1,12,9,null),0),"Independent simultaneous impact lost");
            check(gate.accept(new BattleSound(Cue.DAMAGE,2,13,8,null),0),"Different action root was muted");
            gate.clear();check(gate.accept(first,0),"Recovery did not reset admission");
        });
        checks.run("audio: ambient sound candidates derive only from entity IDs and reject empty/invalid art",()->{
            equal("minecraft:entity.pig.ambient",MobCardVoice.ambientId("minecraft:pig").toString());
            equal("minecraft:entity.skeleton.ambient",MobCardVoice.ambientId("minecraft:skeleton").toString());
            equal("example:entity.custom.mob.ambient",MobCardVoice.ambientId("example:custom/mob").toString());
            equal(null,MobCardVoice.ambientId("invalid id"));equal(null,MobCardVoice.ambientId(""));
        });
        checks.run("audio: death sound follows entity identity without an item-break palette",()->{
            equal("minecraft:entity.pig.death",MobCardVoice.deathId("minecraft:pig").toString());
            equal("minecraft:entity.skeleton.death",MobCardVoice.deathId("minecraft:skeleton").toString());
            equal(null,MobCardVoice.deathId("invalid id"));equal(null,MobCardVoice.deathId(null));
        });
        checks.run("audio: cost polarity, hero weapon mirrors and primary effect suppress recalculation noise",()->{
            var before=card(1,4,5,CardDefinition.Type.CREATURE,0);
            var discount=change(1,1,before,card(1,2,5,CardDefinition.Type.CREATURE,0));
            var increase=change(2,2,before,card(1,6,5,CardDefinition.Type.CREATURE,0));
            var hero=change(3,3,card(2,0,5,CardDefinition.Type.HERO,7),card(2,0,7,CardDefinition.Type.HERO,7));
            var plan=new BattleSoundPlan(List.of(discount,increase,hero));
            equal(Cue.BOOST,plan.stats(discount));equal(Cue.WEAKEN,plan.stats(increase));equal(null,plan.stats(hero));
            var damage=new BattleChange(4,1,null,1,BattleChange.Kind.DAMAGE_APPLIED,new BattleChange.CardDelta(before,before),null,
                    new BattleChange.Health(5,3,2,DamageType.MAGICAL),null,null,null,null,"TEST");
            plan=new BattleSoundPlan(List.of(damage,discount,increase));
            equal(null,plan.stats(discount));equal(Cue.WEAKEN,plan.stats(increase));
        });
    }
    private static BattleChange change(long sequence,long root,Battle.CardView before,Battle.CardView after){
        return new BattleChange(sequence,root,null,0,BattleChange.Kind.CARD_RECALCULATED,new BattleChange.CardDelta(before,after),null,null,null,null,null,null,"TEST");
    }
    private static Battle.CardView card(long id,int cost,int strength,CardDefinition.Type type,long weapon){
        var stats=new Battle.Stats(type,strength,type==CardDefinition.Type.HERO?30:0,type==CardDefinition.Type.HERO?30:0,(type==CardDefinition.Type.ITEM?Math.max(1,strength):0),(type==CardDefinition.Type.ITEM?Math.max(1,strength):0),true,false,0,true,1,Battle.BuildingSlot.NONE,false,Set.of(),weapon,0);
        return new Battle.CardView(id,new UUID(0,1),Battle.Zone.PLAY_AREA,"test:unit",stats,new BoardGeometry.Pose(0,0,0),new Battle.Face("Unit","",cost),null,1,null);
    }
}
