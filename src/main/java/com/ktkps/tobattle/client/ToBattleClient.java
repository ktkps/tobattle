package com.ktkps.tobattle.client;

import com.ktkps.tobattle.ToBattleMod;
import com.ktkps.tobattle.network.BattleNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Loaded only on the physical client. Dedicated-server registration never references this class. */
@Mod(value = ToBattleMod.MOD_ID, dist = Dist.CLIENT)
public final class ToBattleClient {
    public static final ClientBattleConnection CONNECTION = new ClientBattleConnection();
    public ToBattleClient() {
        BattleNetwork.installClientReceiver(CONNECTION::receive);
        NeoForge.EVENT_BUS.addListener(ClientDevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::tick);
    }
    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) { CONNECTION.clear(); }
    private static void tick(ClientTickEvent.Post event) { CONNECTION.tick(); }
}
