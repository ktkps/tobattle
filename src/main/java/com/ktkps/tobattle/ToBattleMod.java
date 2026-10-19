package com.ktkps.tobattle;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import com.ktkps.tobattle.server.DevelopmentCommands;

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
        NeoForge.EVENT_BUS.addListener(DevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(DevelopmentCommands::stopped);
    }
}
