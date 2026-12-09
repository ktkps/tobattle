package com.ktkps.tobattle.network;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;
/** Ordered hover-container commands and confirmed snapshots; no screen-opening packets. */
public final class CardInventoryNetwork {
    public record Input(UUID token,int menu,int host,int sequence,int action,int slot,int button,boolean shift,ItemStack cursor,ItemStack expected) implements CustomPacketPayload{
        public static final Type<Input> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","deck_tooltip_input"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Input> CODEC=new StreamCodec<>(){
            public Input decode(RegistryFriendlyByteBuf b){return new Input(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),ItemStack.OPTIONAL_STREAM_CODEC.decode(b),ItemStack.OPTIONAL_STREAM_CODEC.decode(b));}
            public void encode(RegistryFriendlyByteBuf b,Input p){b.writeUUID(p.token);b.writeVarInt(p.menu);b.writeVarInt(p.host);b.writeVarInt(p.sequence);b.writeVarInt(p.action);b.writeVarInt(p.slot);b.writeVarInt(p.button);b.writeBoolean(p.shift);ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.cursor);ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.expected);}
        };public Type<Input> type(){return TYPE;}
    }
    public record Snapshot(UUID token,int sequence,boolean accepted,ItemStack deck,ItemStack cursor) implements CustomPacketPayload{
        public static final Type<Snapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","deck_tooltip_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=new StreamCodec<>(){
            public Snapshot decode(RegistryFriendlyByteBuf b){return new Snapshot(b.readUUID(),b.readVarInt(),b.readBoolean(),ItemStack.OPTIONAL_STREAM_CODEC.decode(b),ItemStack.OPTIONAL_STREAM_CODEC.decode(b));}
            public void encode(RegistryFriendlyByteBuf b,Snapshot p){b.writeUUID(p.token);b.writeVarInt(p.sequence);b.writeBoolean(p.accepted);ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.deck);ItemStack.OPTIONAL_STREAM_CODEC.encode(b,p.cursor);}
        };public Type<Snapshot> type(){return TYPE;}
    }
    private static java.util.function.Consumer<Snapshot> receiver=p->{};
    public static void install(java.util.function.Consumer<Snapshot> sink){receiver=sink;}
    public static void register(RegisterPayloadHandlersEvent e){var r=e.registrar("deck-tooltip-6").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN);
        r.playToServer(Input.TYPE,Input.CODEC,(p,c)->{if(c.player() instanceof net.minecraft.server.level.ServerPlayer player)com.ktkps.tobattle.server.DeckTooltipSessions.submit(player,p);});
        r.playToClient(Snapshot.TYPE,Snapshot.CODEC,(p,c)->receiver.accept(p));
    }
}
