package com.ktkps.tobattle.network;

import com.google.gson.Gson;
import com.ktkps.tobattle.booster.BoosterOpening;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;
import java.util.function.Consumer;

public final class BoosterOpeningNetwork{
    private static final Gson JSON=new Gson();
    public record Begin(UUID token,String definition,net.minecraft.world.InteractionHand hand){}
    public record Reply(UUID token,BoosterOpening.Receipt receipt,String error){public Reply{Objects.requireNonNull(token);Objects.requireNonNull(error);}}
    private static Consumer<Begin> begin=b->{};private static Consumer<Reply> reply=r->{};
    public static void install(Consumer<Begin> onBegin,Consumer<Reply> onReply){begin=onBegin;reply=onReply;}
    public record Start(Begin value)implements CustomPacketPayload{
        public static final Type<Start> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","booster_start"));
        public static final StreamCodec<FriendlyByteBuf,Start> CODEC=new StreamCodec<>(){
            public Start decode(FriendlyByteBuf b){return new Start(new Begin(b.readUUID(),b.readUtf(256),b.readEnum(net.minecraft.world.InteractionHand.class)));}
            public void encode(FriendlyByteBuf b,Start p){b.writeUUID(p.value.token());b.writeUtf(p.value.definition(),256);b.writeEnum(p.value.hand());}
        };public Type<Start> type(){return TYPE;}
    }
    public record Commit(UUID token)implements CustomPacketPayload{
        public static final Type<Commit> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","booster_open"));
        public static final StreamCodec<FriendlyByteBuf,Commit> CODEC=new StreamCodec<>(){
            public Commit decode(FriendlyByteBuf b){return new Commit(b.readUUID());}
            public void encode(FriendlyByteBuf b,Commit p){b.writeUUID(p.token);}
        };public Type<Commit> type(){return TYPE;}
    }
    public record Result(Reply value)implements CustomPacketPayload{
        public static final Type<Result> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","booster_result"));
        public static final StreamCodec<FriendlyByteBuf,Result> CODEC=new StreamCodec<>(){
            public Result decode(FriendlyByteBuf b){return new Result(JSON.fromJson(b.readUtf(240_000),Reply.class));}
            public void encode(FriendlyByteBuf b,Result p){b.writeUtf(JSON.toJson(p.value),240_000);}
        };public Type<Result> type(){return TYPE;}
    }
    public record Finish(UUID token)implements CustomPacketPayload{
        public static final Type<Finish> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","booster_finish"));
        public static final StreamCodec<FriendlyByteBuf,Finish> CODEC=new StreamCodec<>(){
            public Finish decode(FriendlyByteBuf b){return new Finish(b.readUUID());}
            public void encode(FriendlyByteBuf b,Finish p){b.writeUUID(p.token);}
        };public Type<Finish> type(){return TYPE;}
    }
    public static void register(RegisterPayloadHandlersEvent event){
        var r=event.registrar("booster-opening-4").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN);
        r.playToClient(Start.TYPE,Start.CODEC,(p,c)->begin.accept(p.value));
        r.playToClient(Result.TYPE,Result.CODEC,(p,c)->reply.accept(p.value));
        r.playToServer(Commit.TYPE,Commit.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player)com.ktkps.tobattle.server.BoosterOpenings.commit(player,p.token);});
        r.playToServer(Finish.TYPE,Finish.CODEC,(p,c)->{if(c.player() instanceof ServerPlayer player)com.ktkps.tobattle.server.BoosterOpenings.finish(player,p.token);});
    }
}
