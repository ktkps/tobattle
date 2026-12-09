package com.ktkps.tobattle.booster;

/** Stateless territory clock. Adjacent deadlines are 20–60 minutes apart, independently phased by seed. */
public final class BoosterTerritories {
    public static final long PERIOD=40*60*20, JITTER=20*60*20;
    private BoosterTerritories(){}
    public static long mix(long value){value=(value^(value>>>30))*0xbf58476d1ce4e5b9L;value=(value^(value>>>27))*0x94d049bb133111ebL;return value^(value>>>31);}
    public static long seed(long world,String dimension,long territory){return mix(world^mix(dimension.hashCode())^mix(territory));}
    public static long deadline(long seed,long slot){return slot*PERIOD+Math.floorMod(mix(seed),PERIOD)+Math.floorMod(mix(seed+slot*0x9e3779b97f4a7c15L),JITTER+1);}
    public static long availableSlot(long seed,long now){long slot=Math.floorDiv(now-Math.floorMod(mix(seed),PERIOD),PERIOD);if(deadline(seed,slot)>now)slot--;return slot<0?-1:slot;}
}
