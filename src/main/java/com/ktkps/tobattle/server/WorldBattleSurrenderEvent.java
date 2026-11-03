package com.ktkps.tobattle.server;

import java.util.UUID;
import net.neoforged.bus.api.Event;

/** Fired once when the loser's surrender outcome is applied; progression penalties are owned by BattleRewards. */
public final class WorldBattleSurrenderEvent extends Event {
    public final UUID battle, loser, winner;
    public WorldBattleSurrenderEvent(UUID battle, UUID loser, UUID winner) {
        this.battle = battle; this.loser = loser; this.winner = winner;
    }
}
