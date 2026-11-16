package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.BoardGeometry;

/** Classic-style shared wind-up, accelerating edge clash and separated landing. */
public record CardClash(BoardGeometry.Pose sourceHome,BoardGeometry.Pose targetHome,
                        BoardGeometry.Pose sourceContact,BoardGeometry.Pose targetContact,
                        BoardGeometry.Pose sourceAligned) {
    public static final double APPROACH=.44,RECOVERY=.38,CONTACT_HOLD=.05;
    public static final double LANDING=.78;
    public record Frame(BoardGeometry.Pose source,BoardGeometry.Pose target){}
    public static CardClash between(BoardGeometry.Pose source,BoardGeometry.Pose target){
        var aligned=new BoardGeometry.Pose(target.x(),source.y(),source.angle());
        double a=Math.toRadians(source.angle()),fx=Math.sin(a),fy=-Math.cos(a);
        if(!BoardGeometry.separations(aligned,target).isEmpty())return new CardClash(source,target,shift(aligned,fx*1.6,fy*1.6),shift(target,fx*.3,fy*.3),aligned);
        var from=BoardGeometry.edge(aligned,com.ktkps.tobattle.core.CardSide.FRONT);var to=BoardGeometry.edge(target,com.ktkps.tobattle.core.CardSide.FRONT);
        double dx=to.x()-from.x(),dy=to.y()-from.y(),length=Math.hypot(dx,dy),yield=length<1e-6?0:Math.min(.15,2.4/length);
        return new CardClash(source,target,shift(aligned,dx*(1-yield),dy*(1-yield)),shift(target,-dx*yield,-dy*yield),aligned);
    }
    public Frame approach(double progress){
        double alignment=alignmentFraction();
        if(alignment>0&&progress<alignment)return new Frame(mix(sourceHome,sourceAligned,ease(progress/alignment)),targetHome);
        progress=(progress-alignment)/(1-alignment);
        var d=away(false);double windup=overlapping()?.65:6;
        var sourceBack=shift(sourceAligned,-d[0]*windup,-d[1]*windup);
        var targetBack=shift(targetHome,d[0]*windup,d[1]*windup);
        if(progress<.45){double p=ease(progress/.45);return new Frame(mix(sourceAligned,sourceBack,p),mix(targetHome,targetBack,p));}
        if(progress<.72)return new Frame(sourceBack,targetBack);
        double p=Math.clamp((progress-.72)/.28,0,1);p=p*p*p*p;
        return new Frame(mix(sourceBack,sourceContact,p),mix(targetBack,targetContact,p));
    }
    public Frame recover(double progress){
        if(progress<=CONTACT_HOLD/RECOVERY)return new Frame(sourceContact,targetContact);
        double p=(progress-CONTACT_HOLD/RECOVERY)/(1-CONTACT_HOLD/RECOVERY);var d=away(false);
        // Recoil spends its speed immediately, then friction stops the card before it lands.
        var sourceRecoil=shift(sourceAligned,-d[0]*1.2,-d[1]*1.2);var targetRecoil=shift(targetHome,d[0]*1.8,d[1]*1.8);
        double settle=ease((p-.63)/.37);
        var source=p<.63?mix(sourceContact,sourceRecoil,fast(p/.63)):mix(sourceRecoil,sourceHome,settle);
        var target=p<.63?mix(targetContact,targetRecoil,fast(p/.63)):mix(targetRecoil,targetHome,settle);
        double twist=p<.22?fast(p/.22):1-ease((p-.22)/.78);
        return new Frame(turn(source,1.8*twist),turn(target,-2.6*twist));
    }
    public static float approachLift(double p){return (float)(4*ease(p/.25));}
    public static float approachPitch(double p){return (float)(28*ease(p/.3)*(1-.55*ease((p-.72)/.28)));}
    public static float recoveryLift(double p){
        if(p<=CONTACT_HOLD/RECOVERY)return 4;
        double fall=Math.clamp((p-.3)/(LANDING-.3),0,1);return (float)(4*(1-fall*fall));
    }
    public static float recoveryPitch(double p){
        if(p<=CONTACT_HOLD/RECOVERY)return 12.6f;
        if(p<LANDING)return (float)(12.6+7*Math.sin(Math.PI*(p-CONTACT_HOLD/RECOVERY)/(LANDING-CONTACT_HOLD/RECOVERY)));
        double settle=Math.clamp((p-LANDING)/(1-LANDING),0,1);
        return (float)(12.6*(1-settle)*Math.cos(settle*Math.PI));
    }
    public double alignmentFraction(){return Math.abs(sourceAligned.x()-sourceHome.x())<.5?0:.36;}
    public double strikeProgress(double p){return Math.clamp((p-alignmentFraction())/(1-alignmentFraction()),0,1);}
    public boolean overlapping(){return !BoardGeometry.separations(sourceAligned,targetHome).isEmpty();}
    public double[] away(boolean source){double dx=targetHome.x()-sourceAligned.x(),dy=targetHome.y()-sourceAligned.y(),length=Math.hypot(dx,dy);if(length<.01){double a=Math.toRadians(sourceHome.angle());dx=Math.sin(a);dy=-Math.cos(a);length=1;}double sign=source?-1:1;return new double[]{sign*dx/length,sign*dy/length};}
    private static BoardGeometry.Pose shift(BoardGeometry.Pose p,double x,double y){return new BoardGeometry.Pose(p.x()+x,p.y()+y,p.angle());}
    private static BoardGeometry.Pose turn(BoardGeometry.Pose p,double angle){return new BoardGeometry.Pose(p.x(),p.y(),p.angle()+angle);}
    private static BoardGeometry.Pose mix(BoardGeometry.Pose a,BoardGeometry.Pose b,double p){return new BoardGeometry.Pose(a.x()+(b.x()-a.x())*p,a.y()+(b.y()-a.y())*p,a.angle()+Math.IEEEremainder(b.angle()-a.angle(),360)*p);}
    private static double ease(double p){p=Math.clamp(p,0,1);return p*p*(3-2*p);}
    private static double fast(double p){p=Math.clamp(p,0,1);return 1-Math.pow(1-p,3);}
}
