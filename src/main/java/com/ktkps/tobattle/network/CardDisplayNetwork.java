package com.ktkps.tobattle.network;

import com.google.gson.Gson;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.*;
import java.util.function.Consumer;

/** Bounded ordered catalog snapshots; incomplete transfers never replace the visible catalog. */
public final class CardDisplayNetwork {
    private static final Gson JSON=new Gson();
    private static final int CHUNK=24000,MAX_PARTS=96,MAX_TOTAL=2_097_152;
    private static final Assembly ASSEMBLY=new Assembly();
    private static Consumer<Map<String,Entry>> receiver=catalog->{};
    public record Entry(String id,CollectionProtocol.Display display){
        public Entry{CardDefinition.requireId(id);Objects.requireNonNull(display);Objects.requireNonNull(display.face());Objects.requireNonNull(display.stats());}
    }
    private CardDisplayNetwork(){}
    public static void install(Consumer<Map<String,Entry>> sink){receiver=Objects.requireNonNull(sink);ASSEMBLY.clear();}
    public static void clearClient(){ASSEMBLY.clear();}
    public record Part(UUID transfer,int index,int count,String json) implements CustomPacketPayload {
        public static final Type<Part> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("tobattle","card_display_catalog"));
        public static final StreamCodec<FriendlyByteBuf,Part> CODEC=new StreamCodec<>(){
            public Part decode(FriendlyByteBuf b){return new Part(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readUtf(CHUNK));}
            public void encode(FriendlyByteBuf b,Part p){b.writeUUID(p.transfer);b.writeVarInt(p.index);b.writeVarInt(p.count);b.writeUtf(p.json,CHUNK);}
        };
        public Part{Objects.requireNonNull(transfer);Objects.requireNonNull(json);if(count<1||count>MAX_PARTS||index<0||index>=count||json.length()>CHUNK)throw new IllegalArgumentException("Invalid card display catalog fragment");}
        public Type<Part> type(){return TYPE;}
    }
    public static List<Part> packets(Collection<Entry> definitions){
        if(definitions.size()>4096)throw new IllegalArgumentException("Too many card displays");
        String json=JSON.toJson(definitions.stream().sorted(Comparator.comparing(Entry::id)).toList());
        if(json.length()>MAX_TOTAL)throw new IllegalArgumentException("Card display catalog too large");
        var chunks=new ArrayList<String>();
        for(int start=0;start<json.length();){int end=Math.min(json.length(),start+CHUNK);if(end<json.length()&&Character.isHighSurrogate(json.charAt(end-1)))end--;chunks.add(json.substring(start,end));start=end;}
        UUID transfer=UUID.randomUUID();int count=chunks.size();var packets=new ArrayList<Part>();
        for(int i=0;i<count;i++)packets.add(new Part(transfer,i,count,chunks.get(i)));
        return List.copyOf(packets);
    }
    public static final class Assembly {
        private UUID transfer,completed;private int next,count;private long updated;
        private final StringBuilder text=new StringBuilder();
        public void clear(){transfer=null;completed=null;next=count=0;text.setLength(0);updated=0;}
        private void discard(){transfer=null;next=count=0;text.setLength(0);}
        public Optional<Map<String,Entry>> accept(Part part,long now){
            if(part.transfer.equals(completed))return Optional.empty();
            if(transfer!=null&&(now<updated||now-updated>30_000))discard();
            if(part.index==0){discard();transfer=part.transfer;count=part.count;}
            if(!part.transfer.equals(transfer))return Optional.empty();
            if(part.index!=next||part.count!=count){discard();return Optional.empty();}
            if(text.length()+part.json.length()>MAX_TOTAL){discard();throw new IllegalArgumentException("Card display catalog too large");}
            text.append(part.json);next++;updated=now;
            if(next<count)return Optional.empty();
            String value=text.toString();UUID finished=transfer;discard();
            var entries=JSON.fromJson(value,Entry[].class);
            if(entries==null||entries.length>4096)throw new IllegalArgumentException("Invalid card display catalog");
            var catalog=new LinkedHashMap<String,Entry>();
            for(var entry:entries)if(entry==null||catalog.putIfAbsent(entry.id(),entry)!=null)throw new IllegalArgumentException("Duplicate card display definition");
            completed=finished;return Optional.of(Map.copyOf(catalog));
        }
    }
    public static void register(RegisterPayloadHandlersEvent event){
        event.registrar("card-display-10").executesOn(net.neoforged.neoforge.network.registration.HandlerThread.MAIN).playToClient(Part.TYPE,Part.CODEC,(part,context)->{
            try{ASSEMBLY.accept(part,System.currentTimeMillis()).ifPresent(receiver);}
            catch(RuntimeException error){com.mojang.logging.LogUtils.getLogger().warn("Rejected card display catalog; keeping previous definitions",error);}
        });
    }
}
