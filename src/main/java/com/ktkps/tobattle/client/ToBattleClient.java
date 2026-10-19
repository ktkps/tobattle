package com.ktkps.tobattle.client;

import com.ktkps.tobattle.ToBattleMod;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;
import java.util.UUID;

/** Physical-client composition root. Dedicated-server code never references these classes. */
@Mod(value = ToBattleMod.MOD_ID, dist = Dist.CLIENT)
public final class ToBattleClient {
    public static final ClientBattleConnection CONNECTION = new ClientBattleConnection();
    public static final TableControls CONTROLS = new TableControls(CONNECTION);
    private static final KeyMapping OPEN = new KeyMapping("key.tobattle.table", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.tobattle");
    private static UUID opened, resultOpened;
    public ToBattleClient(IEventBus modBus) {
        BattleNetwork.installClientReceiver(CONNECTION::receive);
        modBus.addListener(ToBattleClient::keys);
        NeoForge.EVENT_BUS.addListener(ClientDevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(ToBattleClient::tick);
    }
    private static void keys(RegisterKeyMappingsEvent event) { event.register(OPEN); }
    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) { CONNECTION.clear(); opened = resultOpened = null; }
    public static void openTable() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && CONNECTION.state().view() != null && !(minecraft.screen instanceof BattleScreen)) {
            minecraft.setScreen(new BattleScreen(CONNECTION, CONTROLS));
        }
    }
    public static String openKeyLabel() { return OPEN.getTranslatedKeyMessage().getString(); }
    private static void tick(ClientTickEvent.Post event) {
        CONNECTION.tick(); CONNECTION.state().animator().advance(System.nanoTime());
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        if (!minecraft.isWindowActive()) CONTROLS.cancel();
        CONTROLS.tick(minecraft.player.getUUID());
        var view = CONNECTION.state().view();
        if (view == null) opened = resultOpened = null;
        else if (!view.id().equals(opened)) { opened = view.id(); openTable(); }
        if (view != null && (view.stage() == Battle.Stage.FINISHED || view.stage() == Battle.Stage.FAULTED)
                && CONNECTION.state().animator().settled() && !view.id().equals(resultOpened)) {
            resultOpened = view.id(); openTable();
        }
        while (OPEN.consumeClick()) openTable();
    }
}
