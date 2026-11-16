package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import java.util.*;

/** Turn deadlines are fixed; activity only wakes an active player's shortened turn once. */
public final class BattleTurnClockAcceptance {
    private static final UUID A=new UUID(0,1),B=new UUID(0,2),BATTLE=new UUID(0,3);
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    private static Battle.View view(long turn,UUID active,Battle.Stage stage){
        return new Battle.View(BATTLE,0,stage,turn,active,1,false,null,false,Map.of(),List.of(),null,Map.of(),null);
    }
    private static int remaining(BattleTurnClock clock,Battle.View view,long tick){return clock.project(view,tick,List.of()).remainingTicks();}
    public static void run(){
        var clock=new BattleTurnClock();var first=view(1,A,Battle.Stage.ACTIVE);clock.update(first,100);
        check(remaining(clock,first,100)==1500,"Normal turn not 75s");
        for(long tick:new long[]{200,700,1300,1599}){
            check(!clock.activity(first,A,tick),"Normal input changed clock policy");
            check(remaining(clock,first,tick)==1600-tick,"Repeated input extended normal turn");
        }
        check(clock.expired(first,1600),"Activity prevented normal timeout");clock.timedOut(A);
        var second=view(2,B,Battle.Stage.ACTIVE);clock.update(second,1600);
        check(remaining(clock,second,1600)==1500,"Opponent inherited AFK penalty");
        check(!clock.activity(second,A,1700),"Off-turn spell activity woke AFK player");
        var third=view(3,A,Battle.Stage.ACTIVE);clock.update(third,2000);
        check(remaining(clock,third,2000)==300,"Next timed-out player's turn not shortened");
        check(clock.activity(third,A,2200),"Shortened player did not wake");
        check(remaining(clock,third,2200)==1300,"Wake gave 75s from activity instead of turn start");
        check(!clock.activity(third,A,2300)&&remaining(clock,third,2300)==1200,"Second wake extended deadline");
        check(clock.expired(third,3500),"Wake changed normal expiry");
        // A manually completed turn is not marked timed out.
        clock.update(view(4,B,Battle.Stage.ACTIVE),3500);
        var fifth=view(5,A,Battle.Stage.ACTIVE);clock.update(fifth,3600);
        check(remaining(clock,fifth,3600)==1500,"Active player retained penalty after waking");
        var afk=new BattleTurnClock();afk.timedOut(A);var shortTurn=view(1,A,Battle.Stage.ACTIVE);afk.update(shortTurn,0);
        check(!afk.activity(shortTurn,A,301)&&afk.expired(shortTurn,301),"Late activity revived expired short turn");
        afk.update(view(2,B,Battle.Stage.ACTIVE),400);afk.update(view(3,A,Battle.Stage.ACTIVE),500);
        check(remaining(afk,view(3,A,Battle.Stage.ACTIVE),500)==300,"AFK penalty disappeared without activity");
        // Waiting pauses both deadlines equally; waking must preserve that pause credit.
        var paused=new BattleTurnClock();paused.timedOut(A);paused.update(shortTurn,0);
        var waiting=view(1,A,Battle.Stage.WAITING);paused.update(waiting,100);paused.update(waiting,300);
        check(paused.activity(waiting,A,400),"Accepted choice input did not wake player");
        check(remaining(paused,waiting,400)==1400,"Wake lost paused time or granted new full turn");
        paused.update(shortTurn,500);
        check(remaining(paused,shortTurn,500)==1400,"Resuming choice changed remaining active time");
        check(!paused.activity(shortTurn,A,600)&&remaining(paused,shortTurn,600)==1300,"Post-choice action extended turn");
        System.out.println("PASS turn clock: fixed 75s, 15s AFK turns, one wake to original deadline, off-turn isolation and waiting pause");
    }
}
