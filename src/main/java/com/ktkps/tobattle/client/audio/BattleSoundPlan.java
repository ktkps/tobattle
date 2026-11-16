package com.ktkps.tobattle.client.audio;

import com.ktkps.tobattle.core.*;
import java.util.*;
import static com.ktkps.tobattle.client.audio.BattleAudio.Cue;

/** Chooses the audible meaning of authorized results, excluding mirrored recalculation noise. */
public final class BattleSoundPlan {
    private record Scope(long root,long action){}
    private static Scope scope(BattleChange fact){return new Scope(fact.root(),fact.action()==null?0:fact.action().id());}
    private final Map<Long,Cue> changes=new HashMap<>();
    public BattleSoundPlan(List<BattleChange> facts){
        var primaryScopes=new HashSet<Scope>();
        for(var fact:facts)if(fact.health()!=null||fact.kind()==BattleChange.Kind.BUILDING_UPGRADED
                ||fact.kind()==BattleChange.Kind.HERO_REPLACED||isBoardEntry(fact))primaryScopes.add(scope(fact));
        for(var fact:facts){
            if(primaryScopes.contains(scope(fact))||fact.kind()!=BattleChange.Kind.CARD_CHANGED&&fact.kind()!=BattleChange.Kind.CARD_RECALCULATED)continue;
            var delta=fact.card();if(delta==null||delta.before()==null||delta.after()==null)continue;
            var a=delta.before().visibleStats();var b=delta.after().visibleStats();
            if(a==null||b==null||a.type()!=b.type()||!Objects.equals(delta.before().visibleDefinition(),delta.after().visibleDefinition()))continue;
            // Equipped hero strength mirrors weapon wear/buffs; the weapon owns that sound.
            boolean strength=b.type()!=CardDefinition.Type.HERO||b.weapon()==0;
            boolean up=b.health()>a.health()||b.maximumHealth()>a.maximumHealth()||b.armor()>a.armor();
            boolean down=b.health()<a.health()||b.maximumHealth()<a.maximumHealth()||b.armor()<a.armor();
            if(strength){up|=b.attack()>a.attack()||b.durability()>a.durability();down|=b.attack()<a.attack()||b.durability()<a.durability();}
            if(delta.before().face()!=null&&delta.after().face()!=null){
                up|=delta.after().face().displayCost()<delta.before().face().displayCost();
                down|=delta.after().face().displayCost()>delta.before().face().displayCost();
            }
            if(up||down)changes.put(fact.sequence(),down&&!up?Cue.WEAKEN:Cue.BOOST);
        }
    }
    public Cue stats(BattleChange change){return changes.get(change.sequence());}
    private static boolean isBoardEntry(BattleChange change){
        return change.kind()==BattleChange.Kind.CARD_MOVED&&change.card()!=null&&change.card().after()!=null
                &&change.card().after().zone()==Battle.Zone.PLAY_AREA;
    }
}
