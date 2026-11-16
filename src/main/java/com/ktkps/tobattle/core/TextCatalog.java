package com.ktkps.tobattle.core;

import java.util.*;
import java.util.regex.*;

/** Public presentation data only. Translation never evaluates card rules. */
public record TextCatalog(Map<String,Map<String,String>> languages) {
    public static final TextCatalog EMPTY=new TextCatalog(Map.of());
    private static final Pattern SLOT=Pattern.compile("\\{([a-z][a-z0-9_]*)\\}");
    public TextCatalog {
        if(languages.size()>32)throw new IllegalArgumentException("Too many content languages");
        var copy=new TreeMap<String,Map<String,String>>();int total=0;
        for(var language:languages.entrySet()){
            if(!language.getKey().matches("[a-z]{2,3}_[a-z]{2}"))throw new IllegalArgumentException("Invalid content language");
            if(language.getValue().size()>8192)throw new IllegalArgumentException("Too many translation keys");
            for(var entry:language.getValue().entrySet()){
                if(!entry.getKey().matches("[a-z0-9_.-]+")||entry.getValue().length()>4096)throw new IllegalArgumentException("Invalid translation");
                total=Math.addExact(total,entry.getKey().length()+entry.getValue().length());
            }
            copy.put(language.getKey(),Map.copyOf(language.getValue()));
        }
        if(total>1_000_000)throw new IllegalArgumentException("Content translations too large");
        languages=Map.copyOf(copy);
    }
    public String text(String reference,String language,Map<String,?> values){
        String template=reference;
        if(reference.startsWith("@")){
            String key=reference.substring(1);
            template=languages.getOrDefault(language,Map.of()).get(key);
            if(template==null)template=languages.getOrDefault("en_us",Map.of()).getOrDefault(key,key);
        }
        return format(template,values);
    }
    public void require(String reference,Set<String> parameters){
        if(!reference.startsWith("@"))return;
        String key=reference.substring(1),fallback=languages.getOrDefault("en_us",Map.of()).get(key);
        if(fallback==null)throw new IllegalArgumentException("Missing en_us content translation: "+key);
        for(var language:languages.values()){
            var template=language.get(key);if(template==null)continue;
            var matcher=SLOT.matcher(template);while(matcher.find())if(!parameters.contains(matcher.group(1)))
                throw new IllegalArgumentException("Unbound translation parameter: "+key+"/"+matcher.group(1));
        }
    }
    public static String format(String template,Map<String,?> values){
        var matcher=SLOT.matcher(template);var result=new StringBuffer();
        while(matcher.find())matcher.appendReplacement(result,Matcher.quoteReplacement(values.containsKey(matcher.group(1))?values.get(matcher.group(1)).toString():matcher.group()));
        matcher.appendTail(result);return result.toString();
    }
}
