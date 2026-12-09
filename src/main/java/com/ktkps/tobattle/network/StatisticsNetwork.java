package com.ktkps.tobattle.network;

import com.ktkps.tobattle.statistics.BattleStatistics;
import com.ktkps.tobattle.server.BattleAnalytics;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;
import java.util.function.Consumer;

/** Administrative aggregates only. No raw battle history or ongoing hidden card data crosses this boundary. */
public final class StatisticsNetwork {
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    private static Consumer<Reply> receiver;
    private static final Map<UUID,Long> REQUESTS=new HashMap<>();
    public static void install(Consumer<Reply> value){receiver=value;}
    public record Request(UUID id,BattleStatistics.Query query) implements CustomPacketPayload{
        public static final Type<Request> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","statistics_request"));
        public static final StreamCodec<FriendlyByteBuf,Request> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.id);b.writeUtf(JSON.toJson(p.query),2048);},b->new Request(b.readUUID(),JSON.fromJson(b.readUtf(2048),BattleStatistics.Query.class)));
        public Type<Request> type(){return TYPE;}
    }
    public record Reply(UUID id,int index,int count,String json) implements CustomPacketPayload{
        public static final Type<Reply> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","statistics_report"));
        public static final StreamCodec<FriendlyByteBuf,Reply> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.id);b.writeVarInt(p.index);b.writeVarInt(p.count);b.writeUtf(p.json,24_000);},b->new Reply(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readUtf(24_000)));
        public Type<Reply> type(){return TYPE;}
        public Reply{if(count<1||count>128||index<0||index>=count||json.length()>24_000)throw new IllegalArgumentException("Invalid statistics fragment");}
    }
    public static void register(RegisterPayloadHandlersEvent event){var registrar=event.registrar("statistics-4").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN);
        registrar.playToServer(Request.TYPE,Request.CODEC,(packet,context)->{if(!(context.player() instanceof ServerPlayer player)||!player.hasPermissions(2))return;
            long now=System.currentTimeMillis();if(now-REQUESTS.getOrDefault(player.getUUID(),0L)<200)return;REQUESTS.put(player.getUUID(),now);
            var query=packet.query;String version=query.version().equals("current")?BattleAnalytics.currentVersion(player.server):query.version();
            var resolved=new BattleStatistics.Query(query.tab(),query.owner(),query.opponent(),query.entity(),query.days(),version,query.condition(),query.minimum(),query.offset(),query.hero(),query.card(),query.sort(),query.from(),query.until(),query.player());
            var report=BattleAnalytics.report(player.server,resolved,now);var parts=CollectionNetwork.fragments(JSON.toJson(report));if(parts.size()>128)return;for(int i=0;i<parts.size();i++)PacketDistributor.sendToPlayer(player,new Reply(packet.id,i,parts.size(),parts.get(i)));
        });registrar.playToClient(Reply.TYPE,Reply.CODEC,(packet,context)->{if(receiver!=null)receiver.accept(packet);});
    }
    public static void logout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event){REQUESTS.remove(event.getEntity().getUUID());}
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event){REQUESTS.clear();}
}
