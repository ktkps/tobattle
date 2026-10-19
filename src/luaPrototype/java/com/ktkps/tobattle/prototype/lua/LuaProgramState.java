package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Set;

/** Schema and current values belong to exactly one program instance, independently of Lua VMs. */
final class LuaProgramState {
    private final LuaReferences references;
    private JsonObject schema;
    private JsonObject values;
    private long revision;

    LuaProgramState(LuaReferences references) { this.references = references; }

    void initialize(JsonObject declaration) {
        if (schema != null) throw new IllegalStateException("State already initialized");
        JsonObject candidate = declaration.deepCopy();
        if (!Set.of("version", "fields").containsAll(candidate.keySet())) throw new IllegalArgumentException("Unknown state schema root attribute");
        if (integer(candidate.get("version"), "schema version") != 1) throw new IllegalArgumentException("Unsupported state schema version");
        JsonObject fields = candidate.getAsJsonObject("fields");
        if (fields == null || fields.size() > 128) throw new IllegalArgumentException("Invalid state fields");
        JsonObject defaults = defaults(fields, 0);
        checkTotal(defaults, 0, new int[]{0});
        schema = candidate;
        values = defaults;
    }

    JsonObject snapshot() { requireInitialized(); return values.deepCopy(); }
    long revision() { requireInitialized(); return revision; }

    /** Private working state for one action plan; uses the same schema/patch validator as live state. */
    final class Draft {
        private final long expected = LuaProgramState.this.revision();
        private final LuaProgramState working = new LuaProgramState(references);
        private boolean committed;

        private Draft() {
            working.schema = schema;
            working.values = values.deepCopy();
            working.revision = expected;
        }

        JsonObject snapshot() { return working.snapshot(); }
        long revision() { return working.revision(); }

        void reserve(JsonObject patch) {
            if (committed) throw new IllegalStateException("State draft already committed");
            JsonObject receipt = working.patch(patch);
            if (!receipt.get("status").getAsString().equals("applied")) {
                throw new IllegalStateException("Conflicting state reservation; action was not committed");
            }
        }

        boolean changed() { return working.revision != expected; }
        long originalRevision() { return expected; }

        void verify() {
            requireInitialized();
            if (committed || LuaProgramState.this.revision != expected) {
                throw new IllegalStateException("Stale action state draft; action was not committed");
            }
        }

        // Called only after every participant in the plan has passed verification. No Lua/budget hooks.
        void commit() {
            values = working.values;
            LuaProgramState.this.revision = working.revision;
            committed = true;
        }
    }

    Draft draft() { requireInitialized(); return new Draft(); }

    JsonObject patch(JsonObject request) {
        requireInitialized();
        if (!Set.of("revision", "set", "clear").containsAll(request.keySet())) throw new IllegalArgumentException("Unknown state patch attribute");
        long expected = integer(request.get("revision"), "expected revision");
        if (expected != revision) return receipt("conflict");
        JsonObject candidate = values.deepCopy();
        JsonObject fields = schema.getAsJsonObject("fields");
        JsonObject set = request.getAsJsonObject("set");
        JsonArray clear = request.getAsJsonArray("clear");
        Set<String> changed = new HashSet<>();
        if (set != null) {
            for (var entry : set.entrySet()) {
                JsonObject field = field(fields, entry.getKey());
                validate(entry.getValue(), field, 0);
                candidate.add(entry.getKey(), normalize(entry.getValue(), field));
                changed.add(entry.getKey());
            }
        }
        if (clear != null) {
            for (JsonElement item : clear) {
                if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Clear requires field names");
                String name = item.getAsString();
                if (!changed.add(name)) throw new IllegalArgumentException("Repeated patch field: " + name);
                JsonObject field = field(fields, name);
                validate(JsonNull.INSTANCE, field, 0);
                candidate.add(name, JsonNull.INSTANCE);
            }
        }
        if (changed.isEmpty()) throw new IllegalArgumentException("Empty state patch");
        checkTotal(candidate, 0, new int[]{0});
        if (revision >= 9_007_199_254_740_991L) throw new IllegalStateException("State revision limit exhausted");
        // Commit only after every requested replacement and clear has passed validation.
        values = candidate;
        revision++;
        return receipt("applied");
    }

    JsonObject receipt(String status) {
        JsonObject result = new JsonObject();
        result.addProperty("status", status);
        result.addProperty("revision", revision());
        result.add("state", snapshot());
        return result;
    }

    void end() { schema = null; values = null; }

    private JsonObject defaults(JsonObject fields, int depth) {
        if (depth > 12 || fields.size() > 128) throw new IllegalArgumentException("State schema is too deep or large");
        JsonObject result = new JsonObject();
        for (var entry : fields.entrySet()) {
            if (!entry.getKey().matches("[A-Za-z_][A-Za-z0-9_]{0,63}")) throw new IllegalArgumentException("Invalid state field name");
            JsonObject field = entry.getValue().getAsJsonObject();
            validateSchema(field, depth);
            JsonElement value = field.has("default") ? field.get("default") : JsonNull.INSTANCE;
            validate(value, field, depth);
            result.add(entry.getKey(), normalize(value, field));
        }
        return result;
    }

    private void validateSchema(JsonObject field, int depth) {
        if (depth > 12) throw new IllegalArgumentException("State schema is too deep");
        String type = field.get("type").getAsString();
        Set<String> allowed = new HashSet<>(Set.of("type", "nullable", "default"));
        switch (type) {
            case "integer", "number" -> { allowed.add("min"); allowed.add("max"); }
            case "string" -> allowed.add("max_length");
            case "ref" -> allowed.add("kind");
            case "list" -> { allowed.add("items"); allowed.add("max_items"); }
            case "record" -> allowed.add("fields");
            default -> { }
        }
        if (!allowed.containsAll(field.keySet())) throw new IllegalArgumentException("Unknown state schema attribute");
        if (field.has("nullable") && (!field.get("nullable").isJsonPrimitive()
                || !field.get("nullable").getAsJsonPrimitive().isBoolean())) throw new IllegalArgumentException("nullable must be boolean");
        switch (type) {
            case "integer", "number" -> {
                double min = bound(field, "min", -9_007_199_254_740_991D);
                double max = bound(field, "max", 9_007_199_254_740_991D);
                if (min > max) throw new IllegalArgumentException("Invalid number bounds");
            }
            case "string" -> sizeLimit(field, "max_length", 4096);
            case "boolean" -> { }
            case "ref" -> {
                if (!LuaReferences.isKind(field.get("kind").getAsString())) throw new IllegalArgumentException("Invalid reference kind");
            }
            case "list" -> {
                sizeLimit(field, "max_items", 256);
                JsonObject items = field.getAsJsonObject("items");
                if (items.has("nullable") && items.get("nullable").getAsBoolean()) throw new IllegalArgumentException("Nullable list items are not supported");
                validateSchema(items, depth + 1);
            }
            case "record" -> defaults(field.getAsJsonObject("fields"), depth + 1);
            default -> throw new IllegalArgumentException("Unknown state type: " + type);
        }
    }

    private void validate(JsonElement value, JsonObject field, int depth) {
        if (depth > 16) throw new IllegalArgumentException("State value is too deep");
        if (value == null || value.isJsonNull()) {
            if (!field.has("nullable") || !field.get("nullable").getAsBoolean()) throw new IllegalArgumentException("State field is not nullable");
            return;
        }
        switch (field.get("type").getAsString()) {
            case "integer", "number" -> {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected state number");
                double number = value.getAsDouble();
                if (!Double.isFinite(number) || Math.abs(number) > 9_007_199_254_740_991D
                        || number < bound(field, "min", -9_007_199_254_740_991D)
                        || number > bound(field, "max", 9_007_199_254_740_991D)
                        || field.get("type").getAsString().equals("integer") && number != Math.rint(number)) {
                    throw new IllegalArgumentException("State number violates schema");
                }
            }
            case "boolean" -> {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("Expected state boolean");
            }
            case "string" -> {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                        || value.getAsString().length() > sizeLimit(field, "max_length", 4096)) throw new IllegalArgumentException("Invalid state string");
            }
            case "ref" -> references.require(value, field.get("kind").getAsString());
            case "list" -> {
                // The expected schema resolves the otherwise ambiguous empty Lua table.
                if (value.isJsonObject() && value.getAsJsonObject().isEmpty()) return;
                if (!value.isJsonArray() || value.getAsJsonArray().size() > sizeLimit(field, "max_items", 256)) {
                    throw new IllegalArgumentException("Invalid state list");
                }
                for (JsonElement item : value.getAsJsonArray()) validate(item, field.getAsJsonObject("items"), depth + 1);
            }
            case "record" -> {
                if (!value.isJsonObject() || LuaReferences.isReference(value)) throw new IllegalArgumentException("Expected state record");
                JsonObject fields = field.getAsJsonObject("fields");
                JsonObject record = value.getAsJsonObject();
                if (!fields.keySet().containsAll(record.keySet())) throw new IllegalArgumentException("Undeclared state record field");
                for (var entry : fields.entrySet()) validate(record.get(entry.getKey()), entry.getValue().getAsJsonObject(), depth + 1);
            }
            default -> throw new IllegalArgumentException("Unknown state type");
        }
    }

    private static JsonObject field(JsonObject fields, String name) {
        if (!fields.has(name)) throw new IllegalArgumentException("Undeclared state field: " + name);
        return fields.getAsJsonObject(name);
    }

    private JsonElement normalize(JsonElement value, JsonObject field) {
        if (value == null || value.isJsonNull()) return JsonNull.INSTANCE;
        String type = field.get("type").getAsString();
        if (type.equals("list")) {
            JsonArray result = new JsonArray();
            if (value.isJsonArray()) {
                for (JsonElement item : value.getAsJsonArray()) result.add(normalize(item, field.getAsJsonObject("items")));
            }
            return result;
        }
        if (type.equals("record")) {
            JsonObject result = new JsonObject();
            for (var entry : field.getAsJsonObject("fields").entrySet()) {
                result.add(entry.getKey(), normalize(value.getAsJsonObject().get(entry.getKey()), entry.getValue().getAsJsonObject()));
            }
            return result;
        }
        return value.deepCopy();
    }

    private static void checkTotal(JsonElement value, int depth, int[] nodes) {
        if (depth > 16 || ++nodes[0] > 2_048) throw new IllegalArgumentException("Total program state budget exhausted");
        if (value.isJsonArray()) {
            for (JsonElement item : value.getAsJsonArray()) checkTotal(item, depth + 1, nodes);
        } else if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) {
                if (++nodes[0] > 2_048) throw new IllegalArgumentException("Total program state budget exhausted");
                checkTotal(entry.getValue(), depth + 1, nodes);
            }
        }
    }

    private static long integer(JsonElement value, String name) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected integer: " + name);
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number < 0 || number > 9_007_199_254_740_991D || number != Math.rint(number)) throw new IllegalArgumentException("Invalid integer: " + name);
        return (long) number;
    }

    private static int sizeLimit(JsonObject field, String name, int max) {
        long size = field.has(name) ? integer(field.get(name), name) : max;
        if (size > max) throw new IllegalArgumentException("State size limit exceeds prototype maximum");
        return (int) size;
    }

    private static double bound(JsonObject field, String name, double fallback) {
        if (!field.has(name)) return fallback;
        JsonElement value = field.get(name);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !Double.isFinite(value.getAsDouble())) {
            throw new IllegalArgumentException("Invalid numeric constraint");
        }
        return value.getAsDouble();
    }

    private void requireInitialized() {
        if (schema == null) throw new IllegalStateException("Program state is unavailable");
    }
}
