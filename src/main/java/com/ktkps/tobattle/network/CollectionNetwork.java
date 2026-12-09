package com.ktkps.tobattle.network;

import com.google.gson.Gson;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import com.ktkps.tobattle.server.CollectionService;
import java.util.*;
import java.util.function.Consumer;

/** Bounded commands and ordered snapshot fragments. The receiver is installed only on the physical client. */
public final class CollectionNetwork {
    public static final Gson JSON = new Gson();
    private static Consumer<Part> receiver;
    private CollectionNetwork() {}
    public static void install(Consumer<Part> value) { receiver = Objects.requireNonNull(value); }
    public record Input(CollectionProtocol.Command value) implements CustomPacketPayload {
        public static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "collection_command"));
        public static final StreamCodec<FriendlyByteBuf, Input> CODEC = new StreamCodec<>() {
            public Input decode(FriendlyByteBuf b) { return new Input(JSON.fromJson(b.readUtf(28_000), CollectionProtocol.Command.class)); }
            public void encode(FriendlyByteBuf b, Input p) { b.writeUtf(JSON.toJson(p.value()), 28_000); }
        };
        public Input { Objects.requireNonNull(value); }
        public Type<Input> type() { return TYPE; }
    }
    public record Part(UUID transfer, int index, int count, String text) implements CustomPacketPayload {
        public static final Type<Part> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "collection_snapshot"));
        public static final StreamCodec<FriendlyByteBuf, Part> CODEC = new StreamCodec<>() {
            public Part decode(FriendlyByteBuf b) { return new Part(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readUtf(24_000)); }
            public void encode(FriendlyByteBuf b, Part p) { b.writeUUID(p.transfer()); b.writeVarInt(p.index()); b.writeVarInt(p.count()); b.writeUtf(p.text(), 24_000); }
        };
        public Part {
            Objects.requireNonNull(transfer); Objects.requireNonNull(text);
            if (count < 1 || count > 1024 || index < 0 || index >= count || text.length() > 24_000) throw new IllegalArgumentException("Invalid collection fragment");
        }
        public Type<Part> type() { return TYPE; }
    }
    public static void send(ServerPlayer player, CollectionProtocol.Update update) {
        List<String> chunks = fragments(JSON.toJson(update)); int count = chunks.size();
        UUID transfer = UUID.randomUUID();
        for (int index = 0; index < count; index++) PacketDistributor.sendToPlayer(player,
                new Part(transfer, index, count, chunks.get(index)));
    }
    public static List<String> fragments(String text) {
        List<String> parts = new ArrayList<>();
        for (int start = 0; start < text.length();) {
            int end = Math.min(text.length(), start + 24_000);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            parts.add(text.substring(start, end)); start = end;
            if (parts.size() > 1024) throw new IllegalArgumentException("Collection snapshot too large");
        }
        return parts.isEmpty() ? List.of("") : List.copyOf(parts);
    }
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("collection-20").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN);
        registrar.playToServer(Input.TYPE, Input.CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer player) CollectionService.submit(player, packet.value());
        });
        registrar.playToClient(Part.TYPE, Part.CODEC, (packet, context) -> { if (receiver != null) receiver.accept(packet); });
    }
}
