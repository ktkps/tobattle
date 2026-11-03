package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterOpening;

/** Pure cosmetic state pinned to a confirmed receipt; cannot issue cards or change ownership. */
public final class OpeningRevealState {
    private final BoosterOpening.Receipt receipt;
    private final long started;
    private final long[] flipped;
    public OpeningRevealState(BoosterOpening.Receipt receipt,long now){this.receipt=receipt;started=now;flipped=new long[receipt.cards().size()];java.util.Arrays.fill(flipped,Long.MIN_VALUE);}
    public double seconds(long now){return Math.max(0,(now-started)/1_000_000_000.0);}
    public boolean fan(){return !receipt.deck()&&flipped.length<=10;}
    public float align(long now){return ease((float)(seconds(now)/.28));}
    public float topFlight(long now){return ease((float)((seconds(now)-.28)/.38));}
    public float slide(long now){return ease((float)((seconds(now)-.82)/.65));}
    public boolean wrapperVisible(long now){return seconds(now)<1.47;}
    public long flippedAt(int index){return flipped[index];}
    public float flip(int index,long now){return flipped[index]==Long.MIN_VALUE?0:Math.clamp((now-flipped[index])/320_000_000f,0,1);}
    public boolean reveal(int index,long now){
        if(receipt.deck()||seconds(now)<2.1||index<0||index>=flipped.length||flipped[index]!=Long.MIN_VALUE)return false;
        flipped[index]=now;return true;
    }
    public boolean ready(long now){
        if(seconds(now)<2.2)return false;
        if(receipt.deck())return true;
        for(int i=0;i<flipped.length;i++)if(flip(i,now)<1)return false;
        return true;
    }
    private static float ease(float t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
}
