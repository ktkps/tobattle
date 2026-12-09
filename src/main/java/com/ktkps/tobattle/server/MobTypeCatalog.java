package com.ktkps.tobattle.server;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import java.util.*;

/** Registry membership alone does not make an entity a mob. Probe unspawned instances once per server. */
public final class MobTypeCatalog {
    private static final Map<MinecraftServer,Set<EntityType<?>>> TYPES=new WeakHashMap<>();
    private MobTypeCatalog(){}
    public static Set<EntityType<?>> types(MinecraftServer server){return TYPES.computeIfAbsent(server,key->{
        var result=new LinkedHashSet<EntityType<?>>();
        for(var type:BuiltInRegistries.ENTITY_TYPE){
            if(type==EntityType.PLAYER)continue;
            try{if(type.create(server.overworld()) instanceof Mob)result.add(type);}
            catch(RuntimeException unavailable){com.mojang.logging.LogUtils.getLogger().debug("Mob catalogue could not inspect {}",BuiltInRegistries.ENTITY_TYPE.getKey(type),unavailable);}
        }
        return Collections.unmodifiableSet(result);
    });}
    public static boolean contains(MinecraftServer server,EntityType<?> type){return types(server).contains(type);}
    static void clear(MinecraftServer server){TYPES.remove(server);}
}
