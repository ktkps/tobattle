package com.ktkps.tobattle.content;

import com.google.gson.*;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.server.packs.resources.ResourceManager;
import java.util.*;
import java.io.IOException;

/** Datapack glossary/marker metadata. It adds no rule, modifier or executable condition. */
final class CardVisualCatalog {
    static void decorate(ResourceManager manager,Map<String,CardDefinition> cards)throws IOException{
        var glossary=new ArrayList<Map<String,Object>>();
        var resources=manager.listResources("tobattle/visuals",id->id.getPath().endsWith(".json"));
        if(resources.size()>32)throw new IllegalArgumentException("Too many visual catalogs");
        for(var entry:resources.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList())try(var reader=entry.getValue().openAsReader()){
            var text=new StringBuilder();var buffer=new char[4096];int count;while((count=reader.read(buffer))!=-1){text.append(buffer,0,count);if(text.length()>65536)throw new IllegalArgumentException("Visual catalog too large");}
            var array=JsonParser.parseString(text.toString()).getAsJsonArray();if(array.size()>32)throw new IllegalArgumentException("Visual catalog too large");
            for(var element:array){var fields=element.getAsJsonObject();if(!Set.of("title","description","symbol","tag","field","color").containsAll(fields.keySet()))throw new IllegalArgumentException("Unknown marker field");
                var data=new LinkedHashMap<String,Object>();for(var field:fields.entrySet())data.put(field.getKey(),field.getKey().equals("color")?field.getValue().getAsInt():field.getValue().getAsString());
                glossary.add(Map.copyOf(data));}
        }
        if(glossary.size()>32)throw new IllegalArgumentException("Too many visual definitions");
        if(glossary.isEmpty())return;
        cards.replaceAll((id,d)->{
            var data=new LinkedHashMap<>(d.data());var appearance=new LinkedHashMap<String,Object>();
            if(data.get("tobattle:appearance") instanceof Map<?,?> existing)existing.forEach((key,value)->appearance.put((String)key,value));
            var keywords=new ArrayList<Object>();if(appearance.get("keywords") instanceof List<?> own)keywords.addAll(own);
            var titles=new HashSet<Object>();for(var own:keywords)if(own instanceof Map<?,?> fields)titles.add(fields.get("title"));
            var previews=data.get("tobattle:preview_markers") instanceof List<?> list?list:List.of();
            for(var definition:glossary)if(titles.add(definition.get("title"))){var marker=new LinkedHashMap<>(definition);if(previews.contains(definition.getOrDefault("tag","")))marker.put("preview",true);keywords.add(marker);}
            appearance.put("keywords",keywords);data.put("tobattle:appearance",appearance);
            return new CardDefinition(d.id(),d.type(),d.cost(),d.attack(),d.maxHealth(),d.durability(),d.departure(),d.tags(),d.name(),d.description(),d.programs(),d.listeners(),data,d.properties(),d.concealed(),d.cleanup(),d.continuousAccess(),d.collectible());
        });
    }
}
