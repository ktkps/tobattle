package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import java.util.Collection;

/** Recipient-visible equipment relationship and its single presentation anchor. */
public final class WeaponAttachment {
    public static final float X=124,Y=20,DIAMETER=28;
    private WeaponAttachment(){}
    public static Battle.CardView hero(Battle.CardView weapon,Collection<Battle.CardView> cards){
        if(weapon==null||weapon.zone()!=Battle.Zone.PLAY_AREA||weapon.visibleStats()==null
                ||weapon.visibleStats().type()!=CardDefinition.Type.ITEM)return null;
        return cards.stream().filter(c->c.zone()==Battle.Zone.PLAY_AREA&&c.visibleStats()!=null
                &&c.visibleStats().type()==CardDefinition.Type.HERO&&c.visibleStats().weapon()==weapon.id()
                &&c.controller().equals(weapon.controller())).findFirst().orElse(null);
    }
    public static BattleFrame.Geometry geometry(BattleFrame.Geometry hero,boolean enemy){
        double angle=Math.toRadians(hero.angle()+(enemy?180:0));
        float dx=(X-72)*hero.width()/144,dy=(Y-100)*hero.height()/200;
        float size=DIAMETER*hero.width()/144;
        return new BattleFrame.Geometry(hero.x()+(float)(dx*Math.cos(angle)-dy*Math.sin(angle)),
                hero.y()+(float)(dx*Math.sin(angle)+dy*Math.cos(angle)),hero.angle(),size,size);
    }
    public static boolean hit(BattleFrame.Card weapon,float x,float y){
        double a=Math.toRadians(-weapon.angle()),dx=x-weapon.x(),dy=y-weapon.y();
        double px=Math.abs(dx*Math.cos(a)-dy*Math.sin(a)),py=Math.abs(dx*Math.sin(a)+dy*Math.cos(a));
        double half=weapon.width()/2,r=half*4/14;
        if(px>half||py>half)return false;
        double cx=Math.max(0,px-(half-r)),cy=Math.max(0,py-(half-r));return cx*cx+cy*cy<=r*r;
    }
}
