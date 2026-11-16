package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Server session time policy, independent of rendering and of authored card mechanics. */
final class BattleTurnClock {
    private static final int DURATION = 75 * 20;
    private static final int WARNING = 15 * 20;
    private final Set<UUID> timedOut=new HashSet<>();
    private long turn = -1, deadline, normalDeadline, lastTick;
    private boolean paused;
    void update(Battle.View view, long tick) {
        boolean waiting = view.stage() != Battle.Stage.ACTIVE;
        if (turn != view.turn()) {
            turn = view.turn();normalDeadline=tick+DURATION;
            deadline=timedOut.contains(view.activePlayer())?tick+WARNING:normalDeadline;
        }else if(paused){
            long elapsed=Math.max(0,tick-lastTick);deadline+=elapsed;normalDeadline+=elapsed;
        }
        lastTick = tick; paused = waiting;
    }
    boolean expired(Battle.View view, long tick) { return view.stage() == Battle.Stage.ACTIVE && tick >= deadline; }
    void timedOut(UUID participant){timedOut.add(participant);}
    /** Only admitted participant input reaches this method; network retries and physics do not. */
    boolean activity(Battle.View view,UUID actor,long tick){
        if(view.stage()!=Battle.Stage.ACTIVE && view.stage()!=Battle.Stage.WAITING)return false;
        update(view,tick);
        if(!actor.equals(view.activePlayer())||!paused&&tick>=deadline)return false;
        if(!timedOut.remove(actor))return false;
        // Wake once, returning to the deadline established at turn start, never now + 75s.
        deadline=normalDeadline;
        return true;
    }
    BattleProtocol.SessionInfo project(Battle.View view, long tick, List<BattleProtocol.ParticipantInfo> participants) {
        update(view, tick);
        return new BattleProtocol.SessionInfo((int)Math.clamp(deadline - tick, 0, DURATION), DURATION, paused, participants);
    }
}
