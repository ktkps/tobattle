package com.ktkps.tobattle.client;

import com.ktkps.tobattle.network.BattleRewardNetwork;
import java.util.*;

/** Client cache for the server's terminal reward preview. */
public final class BattleRewardClient {
    private static final Map<UUID, BattleRewardNetwork.Offer> OFFERS = new LinkedHashMap<>();
    private static final Map<UUID, Long> STARTED = new HashMap<>();
    private static final Map<UUID, Integer> PLAYED_CUES = new HashMap<>();
    private static final long FILL_NANOS = 900_000_000L, MOVE_NANOS = 450_000_000L, FAN_NANOS = 420_000_000L;
    public enum SoundCue { PROGRESS, PENALTY, REWARD, FAN }
    public record Visual(BattleRewardNetwork.Offer offer, float progress, float barAlpha, float iconOffset,
                         float iconScale, float fan, float seconds) {}
    private BattleRewardClient() {}
    public static void receive(BattleRewardNetwork.Offer offer) {
        OFFERS.put(offer.battle(), offer); STARTED.remove(offer.battle()); PLAYED_CUES.remove(offer.battle());
        while (OFFERS.size() > 8) { UUID oldest=OFFERS.keySet().iterator().next();OFFERS.remove(oldest);STARTED.remove(oldest);PLAYED_CUES.remove(oldest); }
    }
    public static BattleRewardNetwork.Offer offer(UUID battle) { return OFFERS.get(battle); }
    public static void start(UUID battle,long now) { if(OFFERS.containsKey(battle))STARTED.putIfAbsent(battle,now); }
    public static Visual visual(UUID battle,long now) {
        var offer=OFFERS.get(battle);if(offer==null)return null;
        long started=STARTED.getOrDefault(battle,now);float seconds=Math.max(0,(now-started)/1_000_000_000f);
        float from=offer.previousProgress()/(float)offer.previousGoal(),to=offer.progress()/(float)offer.goal();
        if(offer.boosters().isEmpty())return new Visual(offer,lerp(from,to,ease(seconds/.9f)),1,158,1,0,seconds);
        float fill=ease(seconds/(FILL_NANOS/1e9f));
        float move=ease((seconds-FILL_NANOS/1e9f)/(MOVE_NANOS/1e9f));
        float fan=ease((seconds-(FILL_NANOS+MOVE_NANOS)/1e9f)/(FAN_NANOS/1e9f));
        return new Visual(offer,lerp(from,1,fill),1-move,158*(1-move),1+.35f*move,fan,seconds);
    }
    public static boolean animationComplete(UUID battle,long now) {
        var offer=OFFERS.get(battle);if(offer==null)return true;
        Long started=STARTED.get(battle);
        long duration=offer.boosters().isEmpty()?FILL_NANOS:FILL_NANOS+MOVE_NANOS+FAN_NANOS;
        return started!=null&&now-started>=duration;
    }
    public static List<SoundCue> advance(UUID battle,long now) {
        var visual=visual(battle,now);if(visual==null)return List.of();
        float seconds=visual.seconds();int bits=PLAYED_CUES.getOrDefault(battle,0);var cues=new ArrayList<SoundCue>();
        if(visual.offer().boosters().isEmpty()){
            if(seconds>=.28f&&(bits&1)==0){cues.add(visual.offer().progress()<visual.offer().previousProgress()?SoundCue.PENALTY:SoundCue.PROGRESS);bits|=1;}
        }else{
            if(seconds>=.45f&&(bits&1)==0){cues.add(SoundCue.PROGRESS);bits|=1;}
            if(seconds>=1.2f&&(bits&2)==0){cues.add(SoundCue.REWARD);bits|=2;}
            if(seconds>=1.55f&&(bits&4)==0){cues.add(SoundCue.FAN);bits|=4;}
        }
        PLAYED_CUES.put(battle,bits);return List.copyOf(cues);
    }
    public static void skip(UUID battle,long now) {
        var offer=OFFERS.get(battle);if(offer!=null){long duration=offer.boosters().isEmpty()?FILL_NANOS:FILL_NANOS+MOVE_NANOS+FAN_NANOS;STARTED.put(battle,now-duration);PLAYED_CUES.put(battle,7);}
    }
    public static void clear() { OFFERS.clear();STARTED.clear();PLAYED_CUES.clear(); }
    private static float lerp(float a,float b,float t){return a+(b-a)*Math.clamp(t,0,1);}
    private static float ease(float t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
}
