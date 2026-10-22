package com.ktkps.tobattle.client;

import com.ktkps.tobattle.ToBattleMod;
import com.ktkps.tobattle.network.BattleNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.minecraft.client.Minecraft;
import com.ktkps.tobattle.client.table.BattleScreen;
import com.ktkps.tobattle.client.render.BattleCardRenderer;
import com.ktkps.tobattle.client.render.CardInspectionRenderer;
import com.ktkps.tobattle.network.BattleProtocol;

/** Client-only lifecycle. One presentation consumes the connection's accepted publications. */
@Mod(value = ToBattleMod.MOD_ID, dist = Dist.CLIENT)
public final class ToBattleClient {
    public static final ClientBattleConnection CONNECTION = new ClientBattleConnection();
    private static ClientBattleSession session;
    public ToBattleClient(IEventBus modBus) {
        CONNECTION.onPublication(ToBattleClient::published);
        modBus.addListener(ToBattleClient::reloadListeners);
        BattleNetwork.installClientReceiver(CONNECTION::receive);
        BattleNetwork.installMotionReceiver(update -> {if(session!=null)session.motion(update);});
        NeoForge.EVENT_BUS.addListener(ClientDevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::tick);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::hideHud);
    }
    private static void published(BattleProtocol.Message message) {
        if (message.snapshot() != null && (session == null || !session.battle().equals(message.battle()))) {
            if (session != null) session.close();
            session = new ClientBattleSession(CONNECTION, message.battle(), message.viewer());
        }
        if (session != null) session.accept(message);
        if (message.kind() == BattleProtocol.Kind.CLOSED) { if (session != null) session.close(); session = null; }
    }
    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (session != null) session.close(); session = null; CONNECTION.clear(); BattleCardRenderer.clear();CardInspectionRenderer.clear();
    }

    private static void hideHud(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof BattleScreen) event.setCanceled(true);
    }
    private static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
            BattleCardRenderer.clear();CardInspectionRenderer.clear();
        });
    }
    private static void tick(ClientTickEvent.Post event) {
        CONNECTION.tick();
        var mc = Minecraft.getInstance();
        if (CONNECTION.state().view() == null) {
            if (mc.screen instanceof BattleScreen) mc.setScreen(null);
            return;
        }
        if (session != null && mc.screen instanceof BattleScreen screen && !screen.belongsTo(session)) mc.setScreen(new BattleScreen(session));
        if (session != null && !(mc.screen instanceof BattleScreen)) session.tickWithoutScreen();
        if (session != null && mc.screen == null && mc.player != null) mc.setScreen(new BattleScreen(session));
    }
}
