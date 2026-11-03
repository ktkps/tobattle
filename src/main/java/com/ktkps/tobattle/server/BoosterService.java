package com.ktkps.tobattle.server;

import com.ktkps.tobattle.content.MinecraftBoosters;
import com.ktkps.tobattle.network.BoosterNetwork;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;

/** Publishes booster definitions from the server's single validated content generation. */
public final class BoosterService {
    private BoosterService() {}
    public static MinecraftBoosters.Catalog catalog(MinecraftServer server) { return ServerContent.current(server).boosters(); }
    public static void sync(OnDatapackSyncEvent event) {
        var packets=BoosterNetwork.packets(catalog(event.getPlayerList().getServer()).definitions().values());
        event.getRelevantPlayers().forEach(player->packets.forEach(packet->PacketDistributor.sendToPlayer(player,packet)));
    }
}
