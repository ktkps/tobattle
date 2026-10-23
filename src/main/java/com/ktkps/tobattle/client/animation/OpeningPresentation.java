package com.ktkps.tobattle.client.animation;

/** Immutable opening-overlay timing on the normal animation clock. */
public record OpeningPresentation(Phase phase,float progress,float secondsRemaining){
    public OpeningPresentation(Phase phase,float progress){this(phase,progress,0);}
    public enum Phase{ENTER,WAIT,EXIT}
    public float strength(){return phase==Phase.EXIT?1-progress:1;}
}
