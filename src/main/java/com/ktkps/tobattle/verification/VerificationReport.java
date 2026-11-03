package com.ktkps.tobattle.verification;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Canonical content archive identifies the exact rules used by a run, even after /reload. */
public final class VerificationReport {
    private VerificationReport() {}
    public static String archive(com.ktkps.tobattle.content.ContentCatalog snapshot){return canonical(new Gson().toJsonTree(snapshot)).toString();}
    private static JsonElement canonical(JsonElement element){
        if(element.isJsonObject()){
            var sorted=new JsonObject();element.getAsJsonObject().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->sorted.add(e.getKey(),canonical(e.getValue())));return sorted;
        }
        if(element.isJsonArray()){var array=new JsonArray();element.getAsJsonArray().forEach(e->array.add(canonical(e)));return array;}
        return element;
    }
    public static String fingerprint(String archive){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(archive.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
