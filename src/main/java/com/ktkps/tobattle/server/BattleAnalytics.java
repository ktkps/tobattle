package com.ktkps.tobattle.server;

import com.google.gson.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.statistics.BattleStatistics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** A server observer of committed facts. It cannot execute actions or change a battle result. */
public final class BattleAnalytics {
    private static final Gson JSON=new Gson();
    private static final Map<MinecraftServer,Map<UUID,Tracker>> ACTIVE=new IdentityHashMap<>();
    private static final Map<BattleContent,String> VERSIONS=new WeakHashMap<>();
    private static final class Marks{final Set<String> seen=new HashSet<>(),opening=new HashSet<>(),drawn=new HashSet<>(),played=new HashSet<>(),generated=new HashSet<>(),generatedPlayed=new HashSet<>();}
    private static final class Tracker{
        final UUID id;final long started=System.currentTimeMillis();final String version;final List<BattleStatistics.Side> initial;
        final Map<UUID,Marks> marks=new HashMap<>();long sequence;boolean opening;
        Tracker(Battle battle,LivingEntity first,LivingEntity second){
            var audit=battle.audit();id=audit.id();version=version(battle.contentSnapshot());
            initial=audit.participants().stream().map(p->{LivingEntity actor=p.id().equals(first.getUUID())?first:second;var deck=new TreeMap<String,Integer>();p.cards().forEach(c->deck.merge(c.definition(),1,Integer::sum));marks.put(p.id(),new Marks());
                return new BattleStatistics.Side(p.id(),actor instanceof ServerPlayer,net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType()).toString(),p.hero().definition(),deck,(int)Math.ceil(actor.getHealth()),p.attributes(),p.id().equals(audit.active()),Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),Set.of(),actor instanceof ServerPlayer player?player.getGameProfile().getName():"");}).toList();
        }
        BattleStatistics.Match record(String status,Battle.Audit audit){
            var sides=initial.stream().map(s->{var m=marks.get(s.actor());return new BattleStatistics.Side(s.actor(),s.player(),s.entity(),s.hero(),s.deck(),s.health(),s.attributes(),s.first(),m.seen,m.opening,m.drawn,m.played,m.generated,m.generatedPlayed,s.name());}).toList();
            return new BattleStatistics.Match(id,started,status.equals("PENDING")?0:System.currentTimeMillis(),version,status,audit.reason(),audit.winner(),audit.draw(),audit.turn(),sides);
        }
    }
    private static void begin(MinecraftServer server,Battle battle,LivingEntity first,LivingEntity second){
        var tracker=new Tracker(battle,first,second);ACTIVE.computeIfAbsent(server,s->new HashMap<>()).put(tracker.id,tracker);Data.get(server).put(tracker.record("PENDING",battle.audit()));
    }
    private static void observe(MinecraftServer server,Battle battle,List<Battle.Event> events){
        var active=ACTIVE.get(server);if(active==null)return;var tracker=active.get(battle.audit().id());if(tracker==null)return;var audit=battle.audit();
        if(audit.stage()!=Battle.Stage.MULLIGAN&&!tracker.opening){
            tracker.opening=true;for(var card:audit.cards())if(card.zone()==Battle.Zone.HAND){var m=tracker.marks.get(card.owner());if(m==null)continue;if(card.created())m.generated.add(card.definition());else{m.opening.add(card.definition());m.seen.add(card.definition());}}
        }
        for(var event:events){if(event.sequence()<=tracker.sequence)continue;tracker.sequence=event.sequence();var fact=event.observation();if(fact==null)continue;
            if(fact.controller()!=null&&(fact.created()&&event.kind()==BattleChange.Kind.CARD_CREATED||fact.owner()!=null&&!fact.owner().equals(fact.controller()))){var generated=tracker.marks.get(fact.controller());if(generated!=null)generated.generated.add(fact.definition());}
            if(audit.stage()!=Battle.Stage.MULLIGAN&&fact.zone()==Battle.Zone.HAND&&fact.controller()!=null){var m=tracker.marks.get(fact.controller());if(m!=null){if(fact.created()||!Objects.equals(fact.owner(),fact.controller()))m.generated.add(fact.definition());else{m.seen.add(fact.definition());if(event.kind()==BattleChange.Kind.CARD_DRAWN)m.drawn.add(fact.definition());}}}
            if(fact.actor()!=null&&!fact.played().isEmpty()){var m=tracker.marks.get(fact.actor());if(m!=null){if(fact.playedCreated())m.generatedPlayed.add(fact.played());else m.played.add(fact.played());}}
        }
        if(audit.stage()==Battle.Stage.FINISHED||audit.stage()==Battle.Stage.FAULTED){Data.get(server).put(tracker.record(audit.stage()==Battle.Stage.FINISHED?"COMPLETE":"ERROR",audit));active.remove(tracker.id);}
    }
    private static void interrupted(MinecraftServer server,Battle battle){var active=ACTIVE.get(server);if(active==null)return;var tracker=active.remove(battle.audit().id());if(tracker!=null)Data.get(server).put(tracker.record("ABORTED",battle.audit()));}
    public static void start(MinecraftServer server,Battle battle,LivingEntity first,LivingEntity second){safe(server,battle,()->begin(server,battle,first,second));}
    public static void committed(MinecraftServer server,Battle battle,List<Battle.Event> events){safe(server,battle,()->observe(server,battle,events));}
    public static void abort(MinecraftServer server,Battle battle){safe(server,battle,()->interrupted(server,battle));}
    private static void safe(MinecraftServer server,Battle battle,Runnable observation){try{observation.run();}catch(RuntimeException failure){
        var active=ACTIVE.get(server);if(active!=null)active.remove(battle.audit().id());
        com.mojang.logging.LogUtils.getLogger().error("Statistics capture failed for {}; gameplay continues",battle.audit().id(),failure);
    }}
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event){ACTIVE.remove(event.getServer());}
    public static BattleStatistics.Report report(MinecraftServer server,BattleStatistics.Query query,long now){
        var report=BattleStatistics.report(Data.get(server).records(),query,now);var cache=server.getProfileCache();
        return report.withPlayers(report.players().stream().map(p->new BattleStatistics.Player(p.id(),cache==null?p.name():cache.get(p.id()).map(com.mojang.authlib.GameProfile::getName).orElse(p.name()))).sorted(Comparator.comparing(BattleStatistics.Player::name,String.CASE_INSENSITIVE_ORDER)).toList());
    }
    public static String currentVersion(MinecraftServer server){return version(ServerContent.current(server).collection().battle());}
    private static String version(BattleContent content){return VERSIONS.computeIfAbsent(content,c->{
        var root=new JsonObject();var cards=new JsonObject();new TreeMap<>(c.cards()).forEach((id,definition)->{var value=JSON.toJsonTree(definition).getAsJsonObject();value.remove("name");value.remove("description");var data=value.getAsJsonObject("data");data.remove("tobattle:art");data.remove("tobattle:description_values");cards.add(id,value);});root.add("cards",cards);root.add("programs",JSON.toJsonTree(new TreeMap<>(c.programs())));root.addProperty("rules","statistics-1/kernel-1/ai-1");
        try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(canonical(root).getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0,16);}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    });}
    private static String canonical(JsonElement value){return canonicalValue(value,"").toString();}
    private static JsonElement canonicalValue(JsonElement value,String field){
        if(value.isJsonObject()){var result=new JsonObject();new TreeMap<>(value.getAsJsonObject().asMap()).forEach((key,child)->result.add(key,canonicalValue(child,key)));return result;}
        if(value.isJsonArray()){var entries=new ArrayList<JsonElement>();value.getAsJsonArray().forEach(child->entries.add(canonicalValue(child,"")));if(Set.of("tags","zones").contains(field))entries.sort(Comparator.comparing(JsonElement::toString));var result=new JsonArray();entries.forEach(result::add);return result;}
        return value;
    }
    public static final class Data extends SavedData{
        private final LinkedHashMap<UUID,BattleStatistics.Match> records=new LinkedHashMap<>();
        public static Data get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new,Data::load),"tobattle_battle_statistics");}
        void put(BattleStatistics.Match record){
            var prior=records.get(record.id());if(prior!=null&&!prior.status().equals("PENDING"))return;
            records.put(record.id(),record);while(records.size()>BattleStatistics.RETAIN){var old=records.entrySet().stream().filter(e->!e.getValue().status().equals("PENDING")).findFirst();if(old.isEmpty())break;records.remove(old.get().getKey());}setDirty();
        }
        public Collection<BattleStatistics.Match> records(){return List.copyOf(records.values());}
        public static Data load(CompoundTag tag,HolderLookup.Provider lookup){
            if(tag.getInt("schema")!=1)throw new IllegalArgumentException("Unsupported statistics schema");var data=new Data();
            for(var raw:tag.getList("matches",Tag.TAG_STRING)){var record=JSON.fromJson(raw.getAsString(),BattleStatistics.Match.class);if(record.status().equals("PENDING"))record=new BattleStatistics.Match(record.id(),record.started(),record.started(),record.version(),"ABORTED","SERVER_RESTART",null,false,0,record.sides());data.records.put(record.id(),record);}
            while(data.records.size()>BattleStatistics.RETAIN)data.records.remove(data.records.keySet().iterator().next());data.setDirty();return data;
        }
        @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider lookup){tag.putInt("schema",1);var entries=new ListTag();records.values().forEach(record->entries.add(StringTag.valueOf(JSON.toJson(record))));tag.put("matches",entries);return tag;}
    }
}
