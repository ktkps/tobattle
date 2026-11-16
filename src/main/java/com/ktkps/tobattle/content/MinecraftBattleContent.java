package com.ktkps.tobattle.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.EffectRuntime;
import com.ktkps.tobattle.core.ProgramData;
import com.ktkps.tobattle.core.Battle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.Reader;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads the winning Minecraft datapack resources into one immutable content snapshot. */
public final class MinecraftBattleContent {
    private static final String CARDS="tobattle/cards/";
    private MinecraftBattleContent() {}

    public static BattleContent load(ResourceManager manager) throws IOException {
        Map<String, CardDefinition> cards = new LinkedHashMap<>();
        Map<String, BattleContent.Program> programs = new LinkedHashMap<>();
        Map<ResourceLocation, Resource> resources = manager.listResources("tobattle/cards", id -> id.getPath().endsWith(".json"));
        if (resources.size() > 2048) throw new IllegalArgumentException("Too many card definitions");
        int[] remaining = {4_194_304};
        var scripts = manager.listResources("tobattle/scripts", location -> location.getPath().endsWith(".lua"));
        if (scripts.size() > 4096) throw new IllegalArgumentException("Too many Lua programs");
        for (var location : scripts.keySet().stream().sorted().toList()) {
            String path = location.getPath();
            loadProgram(manager, programs, location.getNamespace() + ":" + path.substring("tobattle/scripts/".length(), path.length() - 4), remaining);
        }
        for (var entry : resources.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            ResourceLocation location = entry.getKey();
            String path = location.getPath();
            String id = location.getNamespace() + ":" + path.substring(CARDS.length(), path.length() - 5);
            try {
                JsonObject json = JsonParser.parseString(read(entry.getValue(), 16_384, remaining)).getAsJsonObject();
                if (!Set.of("schema", "api", "type", "cost", "attack", "durability", "max_health", "departure", "tags", "name", "description", "programs", "listeners", "data", "properties", "concealed", "cleanup", "continuous_access", "uncollectible").containsAll(json.keySet())) {
                    throw new IllegalArgumentException("Unknown card definition field");
                }
                if (integer(json, "schema") != 4) throw new IllegalArgumentException("Unsupported card schema");
                if (json.has("api") && integer(json, "api") != EffectRuntime.API_VERSION) throw new IllegalArgumentException("Unsupported author API version");
                Map<CardDefinition.Hook, String> hooks = new EnumMap<>(CardDefinition.Hook.class);
                JsonObject declarations = json.getAsJsonObject("programs");
                if (declarations != null) {
                    for (var declaration : declarations.entrySet()) {
                        CardDefinition.Hook hook = CardDefinition.Hook.valueOf(declaration.getKey().toUpperCase(Locale.ROOT));
                        String program = string(declaration.getValue());
                        CardDefinition.requireId(program);
                        hooks.put(hook, program);
                        loadProgram(manager, programs, program, remaining);
                    }
                }
                Map<String, CardDefinition.Listener> listeners = new LinkedHashMap<>();
                JsonObject subscriptions = json.getAsJsonObject("listeners");
                if (subscriptions != null) {
                    for (var subscription : subscriptions.entrySet()) {
                        String kind = subscription.getKey(); EffectRuntime.requireSubscriptionEvent(kind);
                        JsonElement value = subscription.getValue();
                        CardDefinition.Listener listener;
                        if (value.isJsonPrimitive()) {
                            listener = new CardDefinition.Listener(string(value), "run", "", "", Set.of(Battle.Zone.PLAY_AREA), false, false, 0);
                        } else {
                            JsonObject fields = value.getAsJsonObject();
                            if (!Set.of("program", "handler", "condition", "active", "zones", "once", "last_known", "priority", "per_level").containsAll(fields.keySet())) throw new IllegalArgumentException("Unknown listener field");
                            Set<Battle.Zone> zones = new java.util.LinkedHashSet<>();
                            if (fields.has("zones")) for (JsonElement zone : fields.getAsJsonArray("zones")) zones.add(Battle.Zone.valueOf(string(zone).toUpperCase(Locale.ROOT)));
                            else zones.add(Battle.Zone.PLAY_AREA);
                            listener = new CardDefinition.Listener(string(fields.get("program")),
                                    fields.has("handler") ? string(fields.get("handler")) : "run",
                                    fields.has("condition") ? string(fields.get("condition")) : "",
                                    fields.has("active") ? string(fields.get("active")) : "", zones,
                                    bool(fields, "once"), bool(fields, "last_known"), fields.has("priority") ? signedInteger(fields.get("priority")) : 0, !fields.has("per_level") || bool(fields,"per_level"));
                        }
                        listeners.put(kind, listener);
                        loadProgram(manager, programs, listener.program(), remaining);
                    }
                }
                cards.put(id, new CardDefinition(id, CardDefinition.Type.valueOf(string(json.get("type")).toUpperCase(Locale.ROOT)),
                        integer(json, "cost"), integer(json,"attack"), integer(json, "max_health"), integer(json,"durability"),
                        CardDefinition.Departure.valueOf(string(json.get("departure")).toUpperCase(Locale.ROOT)),
                        tags(json),
                        json.has("name") ? string(json.get("name")) : id,
                        json.has("description") ? string(json.get("description")) : "", hooks, listeners,
                        json.has("data") ? data(json.getAsJsonObject("data")) : Map.of(), properties(json.getAsJsonObject("properties")), bool(json, "concealed"), !json.has("cleanup") || bool(json, "cleanup"),
                        json.has("continuous_access")?EffectRuntime.Access.valueOf(string(json.get("continuous_access")).toUpperCase(Locale.ROOT)):EffectRuntime.Access.OWN, !bool(json,"uncollectible")));
            } catch (RuntimeException failure) {
                throw new IllegalArgumentException(location + ": " + failure.getMessage(), failure);
            }
        }
        CardVisualCatalog.decorate(manager,cards);
        return new BattleContent(cards, programs);
    }

    private static Set<String> tags(JsonObject json){
        var result=new java.util.LinkedHashSet<String>();
        if(json.has("tags")){
            var entries=json.getAsJsonArray("tags");if(entries.size()>64)throw new IllegalArgumentException("Too many card tags");
            for(var entry:entries){String tag=string(entry);CardDefinition.requireId(tag);
                if(!result.add(tag))throw new IllegalArgumentException("Duplicate card tag: "+tag);
            }
        }
        return Set.copyOf(result);
    }
    private static ProgramData.Schema properties(JsonObject json) {
        Map<String, ProgramData.Field> fields = new LinkedHashMap<>();
        if (json != null) for (var entry : json.entrySet()) {
            CardDefinition.requireId(entry.getKey()); var field = entry.getValue().getAsJsonObject();
            if (!Set.of("type", "default", "optional").containsAll(field.keySet())) throw new IllegalArgumentException("Unknown property schema field");
            fields.put(entry.getKey(), new ProgramData.Field(ProgramData.Type.valueOf(string(field.get("type")).toUpperCase(Locale.ROOT)),
                    field.has("default") ? value(field.get("default"), 0) : null, bool(field, "optional"), false));
        }
        return new ProgramData.Schema(fields);
    }
    private static Map<String, Object> data(JsonObject json) {
        @SuppressWarnings("unchecked") Map<String, Object> values = (Map<String, Object>) ProgramData.freeze(value(json, 0));
        return values;
    }
    private static Object value(JsonElement json, int depth) {
        if (depth > 8) throw new IllegalArgumentException("Card data nesting exceeded");
        if (json.isJsonObject()) {
            Map<String, Object> values = new LinkedHashMap<>();
            json.getAsJsonObject().entrySet().forEach(entry -> values.put(entry.getKey(), value(entry.getValue(), depth + 1)));
            return values;
        }
        if (json.isJsonArray()) {
            var values = new java.util.ArrayList<Object>();
            json.getAsJsonArray().forEach(item -> values.add(value(item, depth + 1)));
            return values;
        }
        if (json.isJsonPrimitive()) {
            var primitive = json.getAsJsonPrimitive();
            if (primitive.isString()) return primitive.getAsString();
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            double number = primitive.getAsDouble();
            if (Double.isFinite(number) && number == Math.rint(number) && number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE) return (int) number;
        }
        throw new IllegalArgumentException("Unsupported card data value");
    }

    private static void loadProgram(ResourceManager manager, Map<String, BattleContent.Program> programs, String program, int[] remaining) throws IOException {
        CardDefinition.requireId(program);
        if (programs.containsKey(program)) return;
        ResourceLocation reference = ResourceLocation.parse(program);
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(reference.getNamespace(), "tobattle/scripts/" + reference.getPath() + ".lua");
        Resource script = manager.getResource(file).orElseThrow(() -> new IllegalArgumentException("Missing Lua resource: " + program));
        programs.put(program, new BattleContent.Program(program, read(script, 65_536, remaining)));
    }
    private static boolean bool(JsonObject object, String key) {
        if (!object.has(key)) return false;
        JsonElement value = object.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("Expected boolean " + key);
        return value.getAsBoolean();
    }
    private static int signedInteger(JsonElement value) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected priority integer");
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < -1000000 || number > 1000000) throw new IllegalArgumentException("Priority out of bounds");
        return (int) number;
    }
    private static int integer(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected integer " + field);
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < 0 || number > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid integer " + field);
        return (int) number;
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected string");
        return value.getAsString();
    }

    private static String read(Resource resource, int limit, int[] remaining) throws IOException {
        try (Reader reader = resource.openAsReader()) {
            StringBuilder result = new StringBuilder();
            char[] buffer = new char[2048];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                remaining[0] -= count;
                if (result.length() + count > limit || remaining[0] < 0) throw new IllegalArgumentException("Content size limit exceeded");
                result.append(buffer, 0, count);
            }
            return result.toString();
        }
    }
}
