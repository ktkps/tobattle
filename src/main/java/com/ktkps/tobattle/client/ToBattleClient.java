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
    private static final net.minecraft.client.KeyMapping COLLECTION_KEY = new net.minecraft.client.KeyMapping("key.tobattle.collection", org.lwjgl.glfw.GLFW.GLFW_KEY_K, "key.categories.tobattle");
    public static final ClientBattleConnection CONNECTION = new ClientBattleConnection();
    private static ClientBattleSession session;
    public ToBattleClient(IEventBus modBus) {
        modBus.addListener(com.ktkps.tobattle.client.booster.BoosterClient::register);
        modBus.addListener(com.ktkps.tobattle.client.collection.CollectionItemClient::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.client.collection.CollectionItemClient::tooltip);
        modBus.addListener(com.ktkps.tobattle.client.booster.BoosterFoilRenderer::register);
        modBus.addListener(com.ktkps.tobattle.client.booster.BoosterAura::register);
        CONNECTION.onPublication(ToBattleClient::published);
        modBus.addListener(ToBattleClient::reloadListeners);
        modBus.addListener(ToBattleClient::registerKeys);
        modBus.addListener(com.ktkps.tobattle.client.render.CardFoilRenderer::register);
        modBus.addListener(com.ktkps.tobattle.client.render.CardFoilArt::register);
        modBus.addListener(com.ktkps.tobattle.client.render.CardStockRenderer::register);
        modBus.addListener(com.ktkps.tobattle.client.render.CardTextRenderer::register);
        modBus.addListener(com.ktkps.tobattle.client.render.CardRarityEmblem::register);
        BattleNetwork.installClientReceiver(CONNECTION::receive);
        com.ktkps.tobattle.network.BattleRewardNetwork.install(com.ktkps.tobattle.client.BattleRewardClient::receive);
        BattleNetwork.installTargetReceiver(CONNECTION.state()::targets);
        modBus.addListener(com.ktkps.tobattle.client.render.AttackTargetRenderer::register);
        BattleNetwork.installMotionReceiver(update -> {if(session!=null)session.motion(update);});
        com.ktkps.tobattle.network.CollectionNetwork.install(com.ktkps.tobattle.client.collection.ClientCollection.INSTANCE::receive);
        com.ktkps.tobattle.network.ContentTextNetwork.install(ClientCardTexts::install);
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
        com.ktkps.tobattle.client.collection.CollectionItemClient.clear();
        com.ktkps.tobattle.client.BattleRewardClient.clear();
        com.ktkps.tobattle.client.booster.BoosterAppearance.clear();
        com.ktkps.tobattle.network.BoosterNetwork.clearClient();
        com.ktkps.tobattle.network.ContentTextNetwork.clearClient();
        ClientCardTexts.install(com.ktkps.tobattle.core.TextCatalog.EMPTY);
        com.ktkps.tobattle.client.collection.ClientCollection.INSTANCE.clear();
        if (session != null) session.close(); session = null; CONNECTION.clear(); BattleCardRenderer.clear();CardInspectionRenderer.clear();
        com.ktkps.tobattle.client.render.DrawPileRenderer.clear();
    }

    private static void hideHud(RenderGuiEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof BattleScreen) event.setCanceled(true);
    }
    private static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
            com.ktkps.tobattle.client.render.CollectionItemRenderer.clear();
            com.ktkps.tobattle.client.booster.BoosterModel.clear();
            BattleCardRenderer.clear();CardInspectionRenderer.clear();
            com.ktkps.tobattle.client.render.DrawPileRenderer.clear();
        });
    }
    private static void tick(ClientTickEvent.Post event) {
        CONNECTION.tick();
        var mc = Minecraft.getInstance();
        while (COLLECTION_KEY.consumeClick()) if (mc.screen == null && mc.getConnection() != null) mc.getConnection().sendCommand("tobattle collection");
        if (CONNECTION.state().view() == null) {
            if (mc.screen instanceof BattleScreen) mc.setScreen(null);
            return;
        }
        if (session != null && mc.screen instanceof BattleScreen screen && !screen.belongsTo(session)) mc.setScreen(new BattleScreen(session));
        if (session != null && !(mc.screen instanceof BattleScreen)) session.tickWithoutScreen();
        if (session != null && mc.screen == null && mc.player != null) mc.setScreen(new BattleScreen(session));
    }
    private static void registerKeys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) { event.register(COLLECTION_KEY); }
}
