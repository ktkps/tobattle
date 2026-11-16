package com.ktkps.tobattle.content;

import com.google.gson.JsonParser;
import com.ktkps.tobattle.core.*;
import net.minecraft.server.packs.resources.ResourceManager;
import java.util.*;
import java.io.IOException;

/** Winning datapack language resources, not resource-pack or mod language assets. */
public final class MinecraftContentTexts {
    private MinecraftContentTexts(){}
    public static TextCatalog load(ResourceManager resources,BattleContent content)throws IOException{
        var languages=new TreeMap<String,Map<String,String>>();
        var files=resources.listResources("tobattle/lang",id->id.getPath().endsWith(".json"));
        if(files.size()>256)throw new IllegalArgumentException("Too many content translation files");
        for(var id:files.keySet().stream().sorted().toList())try(var reader=files.get(id).openAsReader()){
            char[] buffer=new char[262145];int size=0,n;while(size<buffer.length&&(n=reader.read(buffer,size,buffer.length-size))>0)size+=n;
            if(size>=buffer.length)throw new IllegalArgumentException("Translation file too large: "+id);
            String language=id.getPath().substring("tobattle/lang/".length(),id.getPath().length()-5);
            var target=languages.computeIfAbsent(language,ignored->new TreeMap<>());
            var json=JsonParser.parseString(new String(buffer,0,size)).getAsJsonObject();
            for(var entry:json.entrySet()){
                if(!entry.getKey().startsWith(id.getNamespace()+".")||!entry.getValue().isJsonPrimitive()||!entry.getValue().getAsJsonPrimitive().isString())throw new IllegalArgumentException("Invalid translation entry: "+id+"/"+entry.getKey());
                if(target.putIfAbsent(entry.getKey(),entry.getValue().getAsString())!=null)throw new IllegalArgumentException("Duplicate translation key: "+entry.getKey());
            }
        }
        var catalog=new TextCatalog(languages);
        for(var card:content.cards().values()){
            catalog.require(card.name(),Set.of("participant_name"));
            var bindings=card.data().get("tobattle:description_values");
            var parameters=new HashSet<String>();if(bindings instanceof Map<?,?> map)map.keySet().forEach(k->parameters.add((String)k));
            catalog.require(card.description(),parameters);
            var face=Battle.face(card,card.cost());
            for(var keyword:face.keywords()){catalog.require(keyword.title(),Set.of());catalog.require(keyword.description(),parameters);}
            if(!card.subtype().isEmpty())catalog.require(card.typeLabel(),Set.of());
        }
        return catalog;
    }
}
