package com.ktkps.tobattle.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** A server-selected battle reward preview; it carries no authority to grant or change rewards. */
public final class BattleRewardNetwork {
    private static Consumer<Offer> receiver = offer -> {};
    private BattleRewardNetwork() {}

    public record Offer(UUID battle, int previousProgress, int previousGoal, int progress, int goal, int surcharge,
                        String nextBooster, List<String> boosters) implements CustomPacketPayload {
        public static final Type<Offer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "battle_reward"));
        public static final StreamCodec<FriendlyByteBuf, Offer> CODEC = new StreamCodec<>() {
            @Override public Offer decode(FriendlyByteBuf buffer) {
                var battle = buffer.readUUID(); int previousProgress = buffer.readVarInt(), previousGoal = buffer.readVarInt();
                int progress = buffer.readVarInt(), goal = buffer.readVarInt(), surcharge = buffer.readVarInt();String next=buffer.readUtf(256);
                int count = buffer.readVarInt(); if (count < 0 || count > 3) throw new IllegalArgumentException("Invalid battle reward count");
                var boosters = new java.util.ArrayList<String>(count);
                for (int i = 0; i < count; i++) boosters.add(buffer.readUtf(256));
                return new Offer(battle, previousProgress, previousGoal, progress, goal, surcharge, next, boosters);
            }
            @Override public void encode(FriendlyByteBuf buffer, Offer value) {
                buffer.writeUUID(value.battle); buffer.writeVarInt(value.previousProgress); buffer.writeVarInt(value.previousGoal);
                buffer.writeVarInt(value.progress); buffer.writeVarInt(value.goal); buffer.writeVarInt(value.surcharge);
                buffer.writeUtf(value.nextBooster,256);
                buffer.writeVarInt(value.boosters.size()); value.boosters.forEach(id -> buffer.writeUtf(id, 256));
            }
        };
        public Offer {
            Objects.requireNonNull(battle);Objects.requireNonNull(nextBooster); boosters = List.copyOf(boosters);
            if (previousProgress < 0 || previousGoal < 1 || previousProgress >= previousGoal
                    || goal < 1 || progress < 0 || progress >= goal || surcharge < 0 || boosters.size() > 3
                    || nextBooster.length()>256 || boosters.stream().anyMatch(id -> id.length() > 256)) throw new IllegalArgumentException("Invalid battle reward offer");
        }
        @Override public Type<Offer> type() { return TYPE; }
    }

    public static void install(Consumer<Offer> sink) { receiver = Objects.requireNonNull(sink); }
    public static void send(net.minecraft.server.level.ServerPlayer player, Offer offer) { PacketDistributor.sendToPlayer(player, offer); }
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("battle-reward-3").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN)
                .playToClient(Offer.TYPE, Offer.CODEC, (offer, context) -> receiver.accept(offer));
    }
}
