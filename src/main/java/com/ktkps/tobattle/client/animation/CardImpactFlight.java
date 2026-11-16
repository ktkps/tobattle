package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.BoardGeometry;

/** Deterministic, damped visual flight. The seed comes from shared battle/action/card identities. */
public record CardImpactFlight(BoardGeometry.Pose origin,double dx,double dy,double speed,double spin) {
    public static final double DURATION=.68;
    public record Sample(BoardGeometry.Pose pose,float lift){}
    public static CardImpactFlight create(BoardGeometry.Pose from,double x,double y,long seed){
        double length=Math.hypot(x,y);if(length<1e-6){double a=Math.toRadians(from.angle());x=-Math.sin(a);y=Math.cos(a);length=1;}
        double scatter=(unit(seed)-.5)*.38,c=Math.cos(scatter),s=Math.sin(scatter),nx=x/length,ny=y/length;
        double speed=72+24*unit(seed+1),spin=(unit(seed+2)<.5?-1:1)*(120+140*unit(seed+3));
        return new CardImpactFlight(from,nx*c-ny*s,nx*s+ny*c,speed,spin);
    }
    public Sample sample(double seconds){
        double t=Math.clamp(seconds-CardClash.CONTACT_HOLD,0,.46),air=Math.min(.34,t),slide=Math.max(0,t-.34);
        double travel=speed*integral(6,air)+speed*Math.exp(-6*.34)*integral(20,slide);
        double turn=spin*integral(6,air)+spin*Math.exp(-6*.34)*integral(18,slide);
        float lift=t<.34?(float)((4.0/7)*(1-t/.34)+.55*Math.sin(Math.PI*t/.34)):0;
        return new Sample(new BoardGeometry.Pose(origin.x()+dx*travel,origin.y()+dy*travel,origin.angle()+turn),lift);
    }
    private static double integral(double damping,double time){return -Math.expm1(-damping*time)/damping;}
    private static double unit(long value){value=(value^(value>>>30))*0xbf58476d1ce4e5b9L;value=(value^(value>>>27))*0x94d049bb133111ebL;value^=value>>>31;return (value>>>11)*0x1.0p-53;}
}
