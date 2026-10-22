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
import com.ktkps.tobattle.client.table.BattlePresentation;
import com.ktkps.tobattle.client.table.BattleScreen;
import com.ktkps.tobattle.client.render.BattleCardArt;
import com.ktkps.tobattle.network.BattleProtocol;

/** Client-only lifecycle. One presentation consumes the connection's accepted publications. */
@Mod(value = ToBattleMod.MOD_ID, dist = Dist.CLIENT)
public final class ToBattleClient {
    public static final ClientBattleConnection CONNECTION = new ClientBattleConnection();
    private static BattlePresentation presentation;
    public ToBattleClient(IEventBus modBus) {
        CONNECTION.onPublication(ToBattleClient::published);
        modBus.addListener(ToBattleClient::reloadListeners);
        BattleNetwork.installClientReceiver(CONNECTION::receive);
        NeoForge.EVENT_BUS.addListener(ClientDevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::tick);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::hideHud);
    }
    private static void published(BattleProtocol.Message message) {
        if (presentation == null && message.snapshot() != null) presentation = new BattlePresentation(CONNECTION.state(), message.viewer());
        if (presentation != null) presentation.accept(message);
    }
    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CONNECTION.clear(); if (presentation != null) presentation.clear(); presentation = null; BattleCardArt.clear();
    }
    private static void hideHud(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof BattleScreen) event.setCanceled(true);
    }
    private static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> BattleCardArt.clear());
    }
    private static void tick(ClientTickEvent.Post event) {
        CONNECTION.tick();
        var mc = Minecraft.getInstance();
        if (CONNECTION.state().view() == null) {
            if (mc.screen instanceof BattleScreen) mc.setScreen(null);
            return;
        }
        if (presentation != null && mc.screen == null && mc.player != null) mc.setScreen(new BattleScreen(CONNECTION, presentation));
    }
}
