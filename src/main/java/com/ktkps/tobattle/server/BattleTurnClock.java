package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.List;

/** Server session time policy, independent of rendering and of authored card mechanics. */
final class BattleTurnClock {
    private static final int DURATION = 75 * 20;
    private long turn = -1, deadline, lastTick;
    private boolean paused;
    void update(Battle.View view, long tick) {
        boolean waiting = view.stage() != Battle.Stage.ACTIVE;
        if (turn != view.turn()) { turn = view.turn(); deadline = tick + DURATION; }
        else if (paused) deadline += Math.max(0, tick - lastTick);
        lastTick = tick; paused = waiting;
    }
    boolean expired(Battle.View view, long tick) { return view.stage() == Battle.Stage.ACTIVE && tick >= deadline; }
    BattleProtocol.SessionInfo project(Battle.View view, long tick, List<BattleProtocol.ParticipantInfo> participants) {
        update(view, tick);
        return new BattleProtocol.SessionInfo((int)Math.clamp(deadline - tick, 0, DURATION), DURATION, paused, participants);
    }
}
