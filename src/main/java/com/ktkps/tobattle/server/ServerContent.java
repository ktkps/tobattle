package com.ktkps.tobattle.server;

import com.ktkps.tobattle.content.ContentCatalog;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import java.util.*;

/** Prepares without world mutation; publishes at startup or successful datapack sync. */
public final class ServerContent {
    private static final Map<MinecraftServer,ContentCatalog> ACTIVE=new IdentityHashMap<>();
    // New-world creation reuses loaded server resources with a newly opened ResourceManager.
    // The loaded generation owns the snapshot, not the pack-manager instance used to read it.
    private static final Map<ReloadableServerResources,ContentCatalog> PREPARED=Collections.synchronizedMap(new WeakHashMap<>());
    private ServerContent() {}
    public static void reload(AddReloadListenerEvent event){
        var generation=event.getServerResources();
        event.addListener((ResourceManagerReloadListener)manager->PREPARED.put(generation,load(manager)));
    }
    private static ContentCatalog load(ResourceManager manager){
        try{
            var snapshot=ContentCatalog.load(manager);
            com.ktkps.tobattle.network.BoosterNetwork.packets(snapshot.boosters().definitions().values());
            ItemCardDisplays.packets(snapshot.collection().battle());
            com.ktkps.tobattle.network.ContentTextNetwork.packets(snapshot.texts());
            return snapshot;
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    /** Called before worlds start ticking, while the initial validated resource manager is available. */
    public static void starting(ServerAboutToStartEvent event){publishPrepared(event.getServer());}
    private static void publishPrepared(MinecraftServer server){
        // A validated preview can be reused; publication does not consume the generation.
        var prepared=PREPARED.get(server.getServerResources().managers());
        if(prepared==null)throw new IllegalStateException("No prepared ToBattle content for this resource generation");
        ACTIVE.put(server,prepared);
    }
    /** Gameplay never performs I/O, parsing or validation here. */
    public static ContentCatalog current(MinecraftServer server){
        var current=ACTIVE.get(server);
        if(current==null)throw new IllegalStateException("ToBattle content is not initialized; refusing gameplay before server content publication");
        return current;
    }
    public static void sync(OnDatapackSyncEvent event){
        var server=event.getPlayerList().getServer();
        if(event.getPlayer()==null)publishPrepared(server);
        else current(server);
        var packets=com.ktkps.tobattle.network.ContentTextNetwork.packets(current(server).texts());
        event.getRelevantPlayers().forEach(player->packets.forEach(packet->net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,packet)));
    }
    public static void stopped(ServerStoppedEvent event){ACTIVE.remove(event.getServer());}
}
