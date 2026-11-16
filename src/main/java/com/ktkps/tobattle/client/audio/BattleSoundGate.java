package com.ktkps.tobattle.client.audio;

import java.util.*;

/** Bounded replay/group admission. Independent attacks are never merged by a short timeout. */
public final class BattleSoundGate {
    private record Key(BattleAudio.Cue cue,long root,long id,boolean group){}
    private final Set<Key> played=new LinkedHashSet<>();
    private long clickAt=Long.MIN_VALUE;
    public boolean accept(BattleSound sound,long now){
        if(sound.cue()==BattleAudio.Cue.CLICK&&clickAt!=Long.MIN_VALUE&&now-clickAt<80_000_000L)return false;
        var key=new Key(sound.cue(),sound.root(),sound.group()>0?sound.group():sound.event(),sound.group()>0);
        if(!played.add(key))return false;
        if(sound.cue()==BattleAudio.Cue.CLICK)clickAt=now;
        if(played.size()>2048)played.remove(played.iterator().next());
        return true;
    }
    public void clear(){played.clear();clickAt=Long.MIN_VALUE;}
}
