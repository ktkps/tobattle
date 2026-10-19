package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol.Request;

/** Provisional pointer state belongs to the client model, never to a second gameplay model. */
final class TableGesture {
    enum Phase { NONE, HAND, TARGET, GRAB, BOARD, RESULT }
    Phase phase = Phase.NONE;
    ClientBattleState.CardObject object;
    Battle.Zone source;
    double x, y, offsetX, offsetY;
    BoardGeometry.Pose pose;
    Request request;
    boolean down, cancelled;
    long sentAt;
    void clear() { phase = Phase.NONE; object = null; source = null; pose = null; request = null; down = cancelled = false; }
    boolean active() { return phase != Phase.NONE; }
}
