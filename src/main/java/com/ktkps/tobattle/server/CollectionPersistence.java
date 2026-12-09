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
    public static final Supplier<AttachmentType<String>> ADMIN_MOB = TYPES.register("admin_selected_mob", () ->
            AttachmentType.builder(() -> "").serialize(com.mojang.serialization.Codec.STRING).copyOnDeath().build());
    public static final Supplier<AttachmentType<CardCollection.Snapshot>> PLAYER = TYPES.register("collection", () ->
            AttachmentType.builder(() -> new CardCollection.Snapshot(0, List.of(), null))
                    .serialize(CompoundTag.CODEC.xmap(CollectionStorage::readSnapshot, CollectionStorage::write)).copyOnDeath().build());
    private CollectionPersistence() {}
    public static void register(IEventBus bus) { TYPES.register(bus); }
    public static final class MobCollectionsData extends SavedData {
        private final Map<String,MobCollection> mobs=new HashMap<>();
        /** Presence also records manual disablement; an empty saved table must never be auto-filled. */
        public boolean initialized(String entity){return mobs.containsKey(entity);}
        public boolean initialize(String entity,MobCollection value){if(initialized(entity))return false;commit(entity,value);return true;}
        public MobCollection workspace(String entity){return mobs.getOrDefault(entity,MobCollection.EMPTY);}
        public Map<String,MobCollection> workspaces(){return Map.copyOf(mobs);}
        public void commit(String entity,MobCollection value){com.ktkps.tobattle.core.CardDefinition.requireId(entity);mobs.put(entity,value);setDirty();}
        public static MobCollectionsData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(MobCollectionsData::new,MobCollectionsData::load),"tobattle_mob_decks");}
        public static MobCollectionsData load(CompoundTag tag,HolderLookup.Provider provider){
            if(tag.getInt("schema")!=3)throw new IllegalArgumentException("Unsupported mob collection storage schema");
            var data=new MobCollectionsData();var stored=tag.getCompound("mobs");
            for(String entity:stored.getAllKeys())data.mobs.put(entity,new MobCollection(CollectionStorage.readSnapshot(stored.getCompound(entity))));
            return data;
        }
        @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider){
            tag.putInt("schema",3);var stored=new CompoundTag();
            mobs.forEach((entity,workspace)->stored.put(entity,CollectionStorage.write(workspace.table())));
            tag.put("mobs",stored);return tag;
        }
    }
}
