package com.ktkps.tobattle.network;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import com.ktkps.tobattle.core.BoardGeometry;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Bounded wire codecs. Large server messages are transferred as ordered parts and applied atomically. */
public final class BattlePayloads {
    public static final int PART_BYTES = 24 * 1024;
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    public static final int MAX_PARTS = (MAX_BYTES + PART_BYTES - 1) / PART_BYTES;
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private BattlePayloads() {}

    public record Command(BattleProtocol.Request value) implements CustomPacketPayload {
        public static final Type<Command> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "command"));
        public static final StreamCodec<FriendlyByteBuf, Command> CODEC = new StreamCodec<>() {
            @Override public Command decode(FriendlyByteBuf buffer) {
                UUID battle = buffer.readUUID(), request = buffer.readUUID();
                long revision = buffer.readVarLong();
                BattleProtocol.Action action = buffer.readEnum(BattleProtocol.Action.class);
                long card = buffer.readVarLong();
                BoardGeometry.Pose pose = buffer.readBoolean()
                        ? new BoardGeometry.Pose(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()) : null;
                UUID choice = buffer.readBoolean() ? buffer.readUUID() : null;
                int count = buffer.readVarInt(); if (count < 0 || count > 256) throw new IllegalArgumentException("Choice response too large");
                List<Integer> selected = new ArrayList<>(); for (int i = 0; i < count; i++) selected.add(buffer.readVarInt());
                boolean cancel = buffer.readBoolean();
                SceneProtocol.Lease lease = buffer.readBoolean() ? new SceneProtocol.Lease(buffer.readUUID(), buffer.readVarLong()) : null;
                return new Command(new BattleProtocol.Request(battle, request, revision, action, card, pose, choice, selected, cancel, lease));
            }
            @Override public void encode(FriendlyByteBuf buffer, Command payload) {
                BattleProtocol.Request request = payload.value;
                buffer.writeUUID(request.battle()); buffer.writeUUID(request.request()); buffer.writeVarLong(request.revision());
                buffer.writeEnum(request.action()); buffer.writeVarLong(request.card());
                buffer.writeBoolean(request.pose() != null);
                if (request.pose() != null) {
                    buffer.writeDouble(request.pose().x()); buffer.writeDouble(request.pose().y()); buffer.writeDouble(request.pose().angle());
                }
                buffer.writeBoolean(request.choice() != null); if (request.choice() != null) buffer.writeUUID(request.choice());
                buffer.writeVarInt(request.selected().size()); for (int index : request.selected()) buffer.writeVarInt(index);
                buffer.writeBoolean(request.cancel());
                buffer.writeBoolean(request.lease() != null);
                if (request.lease() != null) { buffer.writeUUID(request.lease().gesture()); buffer.writeVarLong(request.lease().generation()); }
            }
        };
        public Command { Objects.requireNonNull(value); }
        @Override public Type<Command> type() { return TYPE; }
    }
    private static com.ktkps.tobattle.scene.SceneMotion.State readMotion(FriendlyByteBuf b) {
        return new com.ktkps.tobattle.scene.SceneMotion.State(new BoardGeometry.Pose(b.readDouble(), b.readDouble(), b.readDouble()), b.readDouble(), b.readDouble(), b.readDouble(),b.readDouble());
    }
    private static void writeMotion(FriendlyByteBuf b, com.ktkps.tobattle.scene.SceneMotion.State s) {
        b.writeDouble(s.pose().x()); b.writeDouble(s.pose().y()); b.writeDouble(s.pose().angle());
        b.writeDouble(s.vx()); b.writeDouble(s.vy()); b.writeDouble(s.spin());b.writeDouble(s.rotationPhase());
    }
    public record MotionCommand(SceneProtocol.Command value) implements CustomPacketPayload {
        public static final Type<MotionCommand> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "motion_command"));
        public static final StreamCodec<FriendlyByteBuf, MotionCommand> CODEC = new StreamCodec<>() {
            public MotionCommand decode(FriendlyByteBuf b) { return new MotionCommand(new SceneProtocol.Command(b.readUUID(), b.readVarLong(), b.readUUID(), b.readVarLong(), b.readVarLong(), b.readEnum(SceneProtocol.Operation.class), readMotion(b),new com.ktkps.tobattle.scene.SceneMotion.Bounds(b.readDouble(),b.readDouble()),b.readBoolean())); }
            public void encode(FriendlyByteBuf b, MotionCommand p) {
                var v=p.value; b.writeUUID(v.battle()); b.writeVarLong(v.object()); b.writeUUID(v.gesture()); b.writeVarLong(v.generation()); b.writeVarLong(v.sequence()); b.writeEnum(v.operation()); writeMotion(b,v.state()); b.writeDouble(v.bounds().halfWidth()); b.writeDouble(v.bounds().halfHeight()); b.writeBoolean(v.docked());
            }
        };
        public MotionCommand { Objects.requireNonNull(value); }
        public Type<MotionCommand> type() { return TYPE; }
    }
    public record MotionUpdate(SceneProtocol.Update value) implements CustomPacketPayload {
        public static final Type<MotionUpdate> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "motion_update"));
        public static final StreamCodec<FriendlyByteBuf, MotionUpdate> CODEC = new StreamCodec<>() {
            public MotionUpdate decode(FriendlyByteBuf b) { return new MotionUpdate(new SceneProtocol.Update(b.readUUID(), b.readVarLong(), b.readUUID(), b.readUUID(), b.readVarLong(), b.readVarLong(), b.readVarLong(), b.readEnum(SceneProtocol.Status.class), b.readBoolean()?b.readUUID():null, readMotion(b),new com.ktkps.tobattle.scene.SceneMotion.Bounds(b.readDouble(),b.readDouble()),b.readBoolean(),b.readVarLong())); }
            public void encode(FriendlyByteBuf b, MotionUpdate p) {
                var v=p.value; b.writeUUID(v.battle()); b.writeVarLong(v.object()); b.writeUUID(v.gesture()); b.writeUUID(v.owner()); b.writeVarLong(v.generation()); b.writeVarLong(v.sequence()); b.writeVarLong(v.tick()); b.writeEnum(v.status()); b.writeBoolean(v.request()!=null); if(v.request()!=null)b.writeUUID(v.request()); writeMotion(b,v.state()); b.writeDouble(v.bounds().halfWidth()); b.writeDouble(v.bounds().halfHeight()); b.writeBoolean(v.docked()); b.writeVarLong(v.order());
            }
        };
        public MotionUpdate { Objects.requireNonNull(value); }
        public Type<MotionUpdate> type() { return TYPE; }
    }
    public record Part(UUID transfer, int index, int count, byte[] bytes) implements CustomPacketPayload {
        public static final Type<Part> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle", "state_part"));
        public static final StreamCodec<FriendlyByteBuf, Part> CODEC = new StreamCodec<>() {
            @Override public Part decode(FriendlyByteBuf buffer) {
                return new Part(buffer.readUUID(), buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray(PART_BYTES));
            }
            @Override public void encode(FriendlyByteBuf buffer, Part part) {
                buffer.writeUUID(part.transfer); buffer.writeVarInt(part.index); buffer.writeVarInt(part.count); buffer.writeByteArray(part.bytes);
            }
        };
        public Part {
            Objects.requireNonNull(transfer); Objects.requireNonNull(bytes);
            if (count < 1 || count > MAX_PARTS || index < 0 || index >= count || bytes.length < 1 || bytes.length > PART_BYTES) {
                throw new IllegalArgumentException("Invalid snapshot part");
            }
            bytes = bytes.clone();
        }
        @Override public byte[] bytes() { return bytes.clone(); }
        @Override public Type<Part> type() { return TYPE; }
    }

    public record TargetUpdate(SceneProtocol.Targets value) implements CustomPacketPayload{
        public static final Type<TargetUpdate> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","attack_targets"));
        public static final StreamCodec<FriendlyByteBuf,TargetUpdate> CODEC=new StreamCodec<>(){
            public TargetUpdate decode(FriendlyByteBuf b){
                var battle=b.readUUID();long sequence=b.readVarLong();int count=b.readVarInt();
                if(count<0||count>8192)throw new IllegalArgumentException("Too many attack sources");
                var result=new java.util.LinkedHashMap<Long,java.util.List<com.ktkps.tobattle.core.Battle.AttackRay>>();
                for(int n=0;n<count;n++){long id=b.readVarLong();int length=b.readVarInt();if(length<0||length>4)throw new IllegalArgumentException("Too many rays");
                    var rays=new java.util.ArrayList<com.ktkps.tobattle.core.Battle.AttackRay>();
                    for(int r=0;r<length;r++)rays.add(new com.ktkps.tobattle.core.Battle.AttackRay(b.readEnum(com.ktkps.tobattle.core.CardSide.class),b.readVarLong(),b.readEnum(com.ktkps.tobattle.core.CardSide.class)));
                    if(result.put(id,rays)!=null)throw new IllegalArgumentException("Repeated source");
                }
                int skipCount=b.readVarInt();if(skipCount<0||skipCount>8192)throw new IllegalArgumentException("Too many skipped attacks");var skipped=new java.util.LinkedHashSet<Long>();
                for(int n=0;n<skipCount;n++)if(!skipped.add(b.readVarLong()))throw new IllegalArgumentException("Repeated skipped card");
                int damageCount=b.readVarInt();if(damageCount<0||damageCount>8192)throw new IllegalArgumentException("Too many forecast cards");var damage=new java.util.LinkedHashMap<Long,com.ktkps.tobattle.core.Battle.IncomingDamage>();
                for(int n=0;n<damageCount;n++)if(damage.put(b.readVarLong(),new com.ktkps.tobattle.core.Battle.IncomingDamage(b.readVarInt(),b.readBoolean()))!=null)throw new IllegalArgumentException("Repeated forecast card");
                return new TargetUpdate(new SceneProtocol.Targets(battle,sequence,result,skipped,damage));
            }
            public void encode(FriendlyByteBuf b,TargetUpdate payload){
                var v=payload.value();b.writeUUID(v.battle());b.writeVarLong(v.sequence());b.writeVarInt(v.attacks().size());
                v.attacks().forEach((id,rays)->{b.writeVarLong(id);b.writeVarInt(rays.size());for(var ray:rays){
                    b.writeEnum(ray.side());b.writeVarLong(ray.target());b.writeEnum(ray.incoming());
                }});
                b.writeVarInt(v.skipped().size());v.skipped().forEach(b::writeVarLong);b.writeVarInt(v.damage().size());v.damage().forEach((id,damage)->{b.writeVarLong(id);b.writeVarInt(damage.amount());b.writeBoolean(damage.lethal());});
            }
        };
        public Type<TargetUpdate> type(){return TYPE;}
    }
    public static List<Part> encode(BattleProtocol.Message message) {
        ByteArrayOutputStream output = new ByteArrayOutputStream() {
            @Override public synchronized void write(byte[] bytes, int offset, int length) {
                if (length > MAX_BYTES - count) throw new IllegalArgumentException("Battle message exceeds transport limit");
                super.write(bytes, offset, length);
            }
            @Override public synchronized void write(int value) {
                if (count == MAX_BYTES) throw new IllegalArgumentException("Battle message exceeds transport limit");
                super.write(value);
            }
        };
        try (OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            JSON.toJson(message, writer);
        } catch (IOException failure) { throw new IllegalStateException("Cannot encode battle message", failure); }
        byte[] bytes = output.toByteArray();
        UUID transfer = UUID.randomUUID();
        int count = (bytes.length + PART_BYTES - 1) / PART_BYTES;
        List<Part> parts = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            parts.add(new Part(transfer, index, count, Arrays.copyOfRange(bytes, index * PART_BYTES, Math.min(bytes.length, (index + 1) * PART_BYTES))));
        }
        return parts;
    }
    public static BattleProtocol.Message decode(byte[] bytes) {
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Snapshot exceeds transport limit");
        return Objects.requireNonNull(JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), BattleProtocol.Message.class));
    }
}
