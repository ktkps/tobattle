package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.*;
import java.util.*;
import java.util.function.Supplier;

/** Typed player attachment and one overworld SavedData shared by all dimensions. No automatic client sync. */
public final class CollectionPersistence {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "tobattle");
    public static final Supplier<AttachmentType<Boolean>> STARTER_BOOSTER_GIVEN = TYPES.register("starter_booster_given", () ->
            AttachmentType.builder(() -> false).serialize(com.mojang.serialization.Codec.BOOL).copyOnDeath().build());
    public static final Supplier<AttachmentType<CardCollection.Snapshot>> PLAYER = TYPES.register("collection", () ->
            AttachmentType.builder(() -> new CardCollection.Snapshot(0, List.of(), null))
                    .serialize(CompoundTag.CODEC.xmap(CollectionStorage::readSnapshot, CollectionStorage::write)).copyOnDeath().build());
    private CollectionPersistence() {}
    public static void register(IEventBus bus) { TYPES.register(bus); }
    public static final class MobCollectionsData extends SavedData {
        private final Map<String,MobCollection> mobs=new HashMap<>();
        private CompoundTag archive;
        /** Presence also records manual disablement; an empty saved table must never be auto-filled. */
        public boolean initialized(String entity){return mobs.containsKey(entity);}
        public boolean initialize(String entity,MobCollection value){if(initialized(entity))return false;commit(entity,value);return true;}
        public MobCollection workspace(String entity){return mobs.getOrDefault(entity,MobCollection.EMPTY);}
        public Map<String,MobCollection> workspaces(){return Map.copyOf(mobs);}
        public void commit(String entity,MobCollection value){com.ktkps.tobattle.core.CardDefinition.requireId(entity);mobs.put(entity,value);setDirty();}
        public static MobCollectionsData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MobCollectionsData::new,MobCollectionsData::load),"tobattle_mob_decks");}
        private static Map<UUID,String> heroes(CompoundTag tag){Map<UUID,String> result=new HashMap<>();tag.getAllKeys().forEach(id->result.put(UUID.fromString(id),tag.getString(id)));return result;}
        public static MobCollectionsData load(CompoundTag tag,HolderLookup.Provider provider){
            var data=new MobCollectionsData();
            if(tag.getInt("schema")==2){
                var stored=tag.getCompound("mobs");
                for(String entity:stored.getAllKeys()){var entry=stored.getCompound(entity);data.mobs.put(entity,new MobCollection(CollectionStorage.readSnapshot(entry.getCompound("table")),heroes(entry.getCompound("heroes"))));}
                if(tag.contains("legacy_archive"))data.archive=tag.getCompound("legacy_archive").copy();
            }else if(tag.getInt("schema")==1){
                data.archive=tag.copy();var table=CollectionStorage.readSnapshot(tag.getCompound("table"));var oldHeroes=heroes(tag.getCompound("heroes"));var assignments=tag.getCompound("assignments");
                for(String entity:assignments.getAllKeys()){
                    Map<UUID,UUID> ids=new HashMap<>();Map<UUID,String> nextHeroes=new HashMap<>();List<CardCollection.Pile> piles=new ArrayList<>();
                    for(var pile:table.piles()){
                        UUID id=UUID.randomUUID();ids.put(pile.id(),id);if(oldHeroes.containsKey(pile.id()))nextHeroes.put(id,oldHeroes.get(pile.id()));
                        piles.add(new CardCollection.Pile(id,pile.cards().stream().map(c->new CardCollection.Copy(UUID.randomUUID(),c.definition(),c.finish(),c.foilSeed())).toList(),pile.name(),pile.pose()));
                    }
                    data.mobs.put(entity,new MobCollection(new CardCollection.Snapshot(tag.getLong("revision"),piles,ids.get(assignments.getUUID(entity)),ids.get(table.inspected())),nextHeroes));
                }data.setDirty();
            }else throw new IllegalArgumentException("Unsupported mob collection storage schema");return data;
        }
        @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider){
            tag.putInt("schema",2);var stored=new CompoundTag();
            mobs.forEach((entity,workspace)->{var entry=new CompoundTag();entry.put("table",CollectionStorage.write(workspace.table()));var heroes=new CompoundTag();workspace.heroes().forEach((id,hero)->heroes.putString(id.toString(),hero));entry.put("heroes",heroes);stored.put(entity,entry);});
            tag.put("mobs",stored);if(archive!=null)tag.put("legacy_archive",archive.copy());return tag;
        }
    }
}
