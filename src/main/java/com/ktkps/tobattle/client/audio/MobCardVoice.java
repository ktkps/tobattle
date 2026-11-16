package com.ktkps.tobattle.client.audio;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Uses registered ambient voices of the entity on the permitted face; never spawns a mob. */
public final class MobCardVoice {
    private MobCardVoice(){}
    static ResourceLocation ambientId(String entity){
        if(entity==null||entity.isBlank())return null;
        var id=ResourceLocation.tryParse(entity);
        return id==null?null:ResourceLocation.fromNamespaceAndPath(id.getNamespace(),"entity."+id.getPath().replace('/','.')+".ambient");
    }
    public static SoundEvent find(String entity){
        var ambient=ambientId(entity);if(ambient==null)return null;
        var id=ResourceLocation.tryParse(entity);
        if(id==null||BuiltInRegistries.ENTITY_TYPE.getOptional(id).isEmpty())return null;
        return BuiltInRegistries.SOUND_EVENT.getOptional(ambient).orElse(null);
    }
    static ResourceLocation deathId(String entity){var ambient=ambientId(entity);return ambient==null?null:ResourceLocation.fromNamespaceAndPath(ambient.getNamespace(),ambient.getPath().replaceFirst("\\.ambient$",".death"));}
    public static SoundEvent findDeath(String entity){
        var death=deathId(entity);if(death==null)return null;var id=ResourceLocation.tryParse(entity);
        return id==null||BuiltInRegistries.ENTITY_TYPE.getOptional(id).isEmpty()?null:BuiltInRegistries.SOUND_EVENT.getOptional(death).orElse(null);
    }
}
