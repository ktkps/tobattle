package com.ktkps.tobattle;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import com.ktkps.tobattle.server.DevelopmentCommands;
import com.ktkps.tobattle.server.BattleSessions;
import com.ktkps.tobattle.network.BattleNetwork;
import com.ktkps.tobattle.content.StandardDatapack;

/**
 * Entry point for ToBattle.
 *
 * Game content and mechanics should be data-driven; this class only wires
 * platform integration as the mod grows.
 */
@Mod(ToBattleMod.MOD_ID)
public final class ToBattleMod {
    public static final String MOD_ID = "tobattle";

    public ToBattleMod(IEventBus modEventBus) {
        modEventBus.addListener(BattleNetwork::register);
        modEventBus.addListener(StandardDatapack::register);
        NeoForge.EVENT_BUS.addListener(DevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(BattleSessions::tick);
        NeoForge.EVENT_BUS.addListener(BattleSessions::stopped);
        NeoForge.EVENT_BUS.addListener(BattleSessions::loggedIn);
        NeoForge.EVENT_BUS.addListener(BattleSessions::loggedOut);
    }
}
