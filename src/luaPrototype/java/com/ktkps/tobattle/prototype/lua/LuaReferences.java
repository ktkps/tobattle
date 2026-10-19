package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaUserdata;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;

import java.util.LinkedHashSet;
import java.util.Set;

/** Trusted transcript imports issue identities; Lua receives opaque values, without constructors. */
final class LuaReferences {
    static final String TAG = "$ref";
    private static final Set<String> KINDS = Set.of("card", "participant", "execution", "program", "registration", "definition");
    record Ref(String battle, String kind, String id) {}

    private final String battle;
    private final Set<Ref> issued = new LinkedHashSet<>();

    LuaReferences(String battle) {
        if (battle == null || battle.isBlank() || battle.length() > 128) throw new IllegalArgumentException("Invalid battle ID");
        this.battle = battle;
    }

    JsonObject issue(String kind, String id) {
        Ref ref = checked(new Ref(battle, kind, id));
        issued.add(ref);
        return encode(ref);
    }

    /** Only the trusted host may call this on newly supplied snapshots, facts and action receipts. */
    void importTrusted(JsonElement value) {
        importTrusted(value, 0, new int[]{0});
    }

    private void importTrusted(JsonElement value, int depth, int[] nodes) {
        if (depth > 20 || ++nodes[0] > 16_384) throw new IllegalArgumentException("Reference import budget exhausted");
        if (value == null || value.isJsonNull() || value.isJsonPrimitive()) return;
        if (isReference(value)) {
            issued.add(decode(value));
        } else if (value.isJsonArray()) {
            for (JsonElement item : value.getAsJsonArray()) importTrusted(item, depth + 1, nodes);
        } else {
            for (JsonElement item : value.getAsJsonObject().asMap().values()) importTrusted(item, depth + 1, nodes);
        }
    }

    static boolean isReference(JsonElement value) {
        return value != null && value.isJsonObject() && value.getAsJsonObject().has(TAG);
    }

    static boolean isKind(String kind) { return KINDS.contains(kind); }

    void importView(JsonObject view) {
        importTrusted(view);
        for (String kind : new String[]{"card", "participant", "execution"}) {
            String collection = switch (kind) {
                case "card" -> "objects";
                case "participant" -> "participants";
                default -> "executions";
            };
            JsonArray rows = view.getAsJsonArray(collection);
            if (rows == null) throw new IllegalArgumentException("Missing snapshot collection: " + collection);
            Set<Ref> unique = new LinkedHashSet<>();
            for (JsonElement item : rows) {
                JsonObject row = item.getAsJsonObject();
                if (!unique.add(require(row.get("ref"), kind))) throw new IllegalArgumentException("Duplicate snapshot reference");
                if (row.has("controller")) require(row.get("controller"), "participant");
            }
        }
    }

    Ref require(JsonElement value, String kind) {
        Ref ref = decode(value);
        if (!ref.kind.equals(kind)) throw new IllegalArgumentException("Expected " + kind + " reference, got " + ref.kind);
        if (!issued.contains(ref)) throw new IllegalArgumentException("Reference was not issued by this host: " + ref);
        return ref;
    }

    boolean available(Ref ref, JsonObject view) {
        String collection = switch (ref.kind) {
            case "card" -> "objects";
            case "participant" -> "participants";
            case "execution" -> "executions";
            default -> throw new IllegalArgumentException("No live snapshot collection for " + ref.kind);
        };
        JsonArray items = view.getAsJsonArray(collection);
        if (items == null) return false;
        for (JsonElement item : items) {
            JsonObject row = item.getAsJsonObject();
            if (!ref.equals(require(row.get("ref"), ref.kind))) continue;
            if (ref.kind.equals("execution")) return row.has("status") && row.get("status").getAsString().equals("pending");
            if (ref.kind.equals("card")) return !row.has("zone") || !row.get("zone").getAsString().equals("void");
            return true;
        }
        return false;
    }

    LuaValue toLua(JsonElement value) {
        Ref ref = decode(value);
        require(value, ref.kind);
        return new Value(ref);
    }

    JsonObject fromLua(LuaValue value) {
        if (!(value instanceof Value opaque)) throw new LuaError("Only host-issued references may cross the boundary");
        Ref ref = opaque.ref;
        JsonObject encoded = encode(ref);
        require(encoded, ref.kind);
        return encoded;
    }

    LuaTable library() {
        LuaTable library = new LuaTable();
        library.set("same", new TwoArgFunction() {
            @Override public LuaValue call(LuaValue left, LuaValue right) {
                if (left.isnil() || right.isnil()) return FALSE;
                if (!(left instanceof Value a) || !(right instanceof Value b)) throw new LuaError("refs.same expects references");
                return valueOf(a.ref.equals(b.ref));
            }
        });
        library.set("kind", new OneArgFunction() {
            @Override public LuaValue call(LuaValue value) {
                if (!(value instanceof Value opaque)) throw new LuaError("refs.kind expects a reference");
                return valueOf(opaque.ref.kind);
            }
        });
        return library;
    }

    private Ref decode(JsonElement value) {
        if (!isReference(value) || value.getAsJsonObject().size() != 1) throw new IllegalArgumentException("Expected an encoded reference");
        JsonObject data = value.getAsJsonObject().getAsJsonObject(TAG);
        if (data == null || data.size() != 3) throw new IllegalArgumentException("Malformed reference");
        Ref ref = checked(new Ref(string(data, "battle"), string(data, "kind"), string(data, "id")));
        if (!battle.equals(ref.battle)) throw new IllegalArgumentException("Reference belongs to a different battle");
        return ref;
    }

    private static Ref checked(Ref ref) {
        if (!isKind(ref.kind) || ref.id == null || ref.id.isBlank() || ref.id.length() > 128) {
            throw new IllegalArgumentException("Invalid reference kind or ID");
        }
        return ref;
    }

    private static String string(JsonObject object, String field) {
        JsonElement value = object.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Malformed reference field: " + field);
        }
        return value.getAsString();
    }

    static JsonObject encode(Ref ref) {
        JsonObject body = new JsonObject();
        body.addProperty("battle", ref.battle);
        body.addProperty("kind", ref.kind);
        body.addProperty("id", ref.id);
        JsonObject result = new JsonObject();
        result.add(TAG, body);
        return result;
    }

    private static final class Value extends LuaUserdata {
        final Ref ref;
        Value(Ref ref) { super(ref); this.ref = ref; }
    }
}
