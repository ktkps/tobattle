package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import java.util.*;

/** Event-only reward assignment. No ticking, entity scans, chunk loading or despawn interception. */
public final class WorldBoosterRewards {
    private static final String CHECKED="tobattle:booster_checked",DENIED="tobattle:booster_spawn_denied";
    private static final String DRAGON_DEATH_REWARD="tobattle:dragon_death_reward";
    private static final TagKey<EntityType<?>> BOSSES=TagKey.create(Registries.ENTITY_TYPE,ResourceLocation.parse("tobattle:bosses"));
    private WorldBoosterRewards(){}
    public static boolean eligible(MobSpawnType origin,boolean boss){
        if(origin==MobSpawnType.SPAWNER||origin==MobSpawnType.TRIAL_SPAWNER||origin==MobSpawnType.BREEDING||origin==MobSpawnType.SPAWN_EGG||origin==MobSpawnType.COMMAND||origin==MobSpawnType.CONVERSION)return false;
        return boss||origin==MobSpawnType.NATURAL||origin==MobSpawnType.CHUNK_GENERATION;
    }
    public static void position(MobSpawnEvent.PositionCheck event){if(!eligible(event.getSpawnType(),true))event.getEntity().getPersistentData().putBoolean(DENIED,true);}
    public static void joined(EntityJoinLevelEvent event){
        if(!(event.getLevel() instanceof ServerLevel level)||!(event.getEntity() instanceof Mob mob)||!WorldBattleConfig.WORLD_BOOSTERS.get())return;
        if(event.loadedFromDisk()&&!(mob instanceof EnderDragon))return;
        if(mob.getPersistentData().contains(DRAGON_DEATH_REWARD))return;
        if(mob.getPersistentData().getBoolean(DENIED))return;
        assign(mob,level,mob.getSpawnType(),level.getServer().overworld().getGameTime());
    }
    static void award(LivingEntity defeated, String id, boolean lethal) {
        if (id.isEmpty()) return;
        if (lethal && defeated instanceof EnderDragon) {
            // The vanilla dying phase flies to the exit portal before removing the dragon.
            defeated.getPersistentData().putString(DRAGON_DEATH_REWARD, id);
        } else {
            defeated.spawnAtLocation(stack((ServerLevel) defeated.level(), id));
        }
    }

    public static void dragonRemoved(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof EnderDragon dragon)
                || dragon.getRemovalReason() != Entity.RemovalReason.KILLED) return;
        var data = dragon.getPersistentData();
        String id = data.getString(DRAGON_DEATH_REWARD);
        if (id.isEmpty()) return;
        data.remove(DRAGON_DEATH_REWARD);
        dragon.spawnAtLocation(stack(level, id));
    }
    /** One spawn transaction; time is explicit so long unloaded intervals never require replay. */
    public static void assign(Mob mob,ServerLevel level,MobSpawnType origin,long now){
        boolean boss=mob.getType().is(BOSSES);if(!eligible(origin,boss)||mob.isBaby()||!WorldBattleConfig.WORLD_BOOSTERS.get())return;
        var tag=mob.getPersistentData();if(tag.getBoolean(CHECKED)||tag.getBoolean(DENIED))return;tag.putBoolean(CHECKED,true);
        // Read the committed generation once; do not consume a right if content is unavailable.
        var id=boss?WorldBattleConfig.BOSS_BOOSTER.get():WorldBattleConfig.WORLD_BOOSTER.get();
        if(!BoosterService.catalog(level.getServer()).definitions().containsKey(id))return;
        if(!boss){int size=WorldBattleConfig.BOOSTER_TERRITORY_CHUNKS.get();var chunk=mob.chunkPosition();long territory=ChunkPos.asLong(Math.floorDiv(chunk.x,size),Math.floorDiv(chunk.z,size));
            long seed=BoosterTerritories.seed(level.getSeed(),level.dimension().location().toString(),territory);
            if(!Data.get(level).claim(territory,seed,now))return;
        }
        mob.setData(BoosterCarriers.BOOSTER,id);
    }
    public static ItemStack stack(ServerLevel level,String id){var stack=new ItemStack(BoosterItems.BOOSTER.get());var definition=BoosterService.catalog(level.getServer()).definitions().get(id);if(definition!=null)BoosterItems.setDefinition(stack,definition);else stack.set(BoosterItems.DEFINITION,id);return stack;}
    public static final class Data extends SavedData {
        private final Map<Long,Long> consumed=new HashMap<>();
        public static Data get(ServerLevel level){return level.getDataStorage().computeIfAbsent(new Factory<>(Data::new,Data::load),"tobattle_booster_territories");}
        public boolean claim(long territory,long seed,long now){long slot=BoosterTerritories.availableSlot(seed,now);if(slot<0||slot<=consumed.getOrDefault(territory,-1L))return false;consumed.put(territory,slot);setDirty();return true;}
        public static Data load(CompoundTag root,HolderLookup.Provider provider){if(root.getInt("schema")!=1)throw new IllegalArgumentException("Unsupported booster territory schema");var data=new Data();for(var raw:root.getList("territories",Tag.TAG_COMPOUND)){var entry=(CompoundTag)raw;data.consumed.put(entry.getLong("position"),entry.getLong("slot"));}return data;}
        @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider provider){root.putInt("schema",1);var entries=new ListTag();new TreeMap<>(consumed).forEach((position,slot)->{var entry=new CompoundTag();entry.putLong("position",position);entry.putLong("slot",slot);entries.add(entry);});root.put("territories",entries);return root;}
    }
}
