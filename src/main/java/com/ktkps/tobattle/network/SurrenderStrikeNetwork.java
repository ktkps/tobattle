package com.ktkps.tobattle.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.function.Consumer;

/** Public visual cue only; damage has already been applied by the authoritative terminal outcome. */
public final class SurrenderStrikeNetwork {
    private static Consumer<Visual> receiver=v->{};
    public record Visual(Vec3 from,Vec3 to,int kind) implements CustomPacketPayload {
        public static final Type<Visual> TYPE=new Type<>(ResourceLocation.parse("tobattle:surrender_strike"));
        public static final StreamCodec<FriendlyByteBuf,Visual> CODEC=StreamCodec.of((b,v)->{b.writeDouble(v.from.x);b.writeDouble(v.from.y);b.writeDouble(v.from.z);b.writeDouble(v.to.x);b.writeDouble(v.to.y);b.writeDouble(v.to.z);b.writeVarInt(v.kind);},b->new Visual(new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),new Vec3(b.readDouble(),b.readDouble(),b.readDouble()),b.readVarInt()));
        public Visual{if(kind<1||kind>5||!Double.isFinite(from.x+from.y+from.z+to.x+to.y+to.z))throw new IllegalArgumentException("Invalid strike visual");}
        @Override public Type<Visual> type(){return TYPE;}
    }
    public static void install(Consumer<Visual> sink){receiver=sink;}
    public static void register(RegisterPayloadHandlersEvent event){event.registrar("surrender-strike-1").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN).playToClient(Visual.TYPE,Visual.CODEC,(packet,context)->receiver.accept(packet));}
    private SurrenderStrikeNetwork(){}
}
