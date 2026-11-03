package com.ktkps.tobattle.server;


import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.*;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Publishes only public card faces/stats; no DSL, scripts or private battle state. */
public final class ItemCardDisplays {
    private static final Map<MinecraftServer,List<CardDisplayNetwork.Part>> CATALOGS=new IdentityHashMap<>();
    private ItemCardDisplays(){}
    public static List<CardDisplayNetwork.Part> packets(com.ktkps.tobattle.core.BattleContent content) {
        return CardDisplayNetwork.packets(content.cards().values().stream().map(d->new CardDisplayNetwork.Entry(d.id(),
            new CollectionProtocol.Display(Battle.face(d,d.cost()),new Battle.Stats(d.type(),d.attack(),d.maxHealth(),d.maxHealth(),d.durability(),false,false,0,false,false)))).toList());
    }
    public static void sync(OnDatapackSyncEvent event){
        var server=event.getPlayerList().getServer();
        if(event.getPlayer()==null||!CATALOGS.containsKey(server))CATALOGS.put(server,packets(ServerContent.current(server).collection().battle()));
        // A new transfer identity per recipient is unnecessary: clients clear assembly on disconnect.
        event.getRelevantPlayers().forEach(p->CATALOGS.get(server).forEach(packet->PacketDistributor.sendToPlayer(p,packet)));
    }
    public static void stopped(ServerStoppedEvent event){CATALOGS.remove(event.getServer());}
}
