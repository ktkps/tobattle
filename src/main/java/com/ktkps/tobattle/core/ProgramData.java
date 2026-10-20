package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Bounded immutable data crossing the interpreter port. Never contains interpreter objects. */
public final class ProgramData {
    private ProgramData() {}
    public enum Kind { CARD, PARTICIPANT, DEFINITION, ROOT, ACTION, EXECUTION, PROGRAM, REGISTRATION, MODIFIER, INTENT }
    public record Reference(UUID battle, Kind kind, String identity) {
        public Reference {
            Objects.requireNonNull(battle); Objects.requireNonNull(kind); Objects.requireNonNull(identity);
            if (identity.isBlank() || identity.length() > 256) throw new IllegalArgumentException("Invalid reference identity");
        }
    }
    public enum Type { INTEGER, BOOLEAN, STRING, REFERENCE, LIST, RECORD }
    public record Field(Type type, Object initial, boolean optional, boolean retainOnReturn) {
        public Field {
            Objects.requireNonNull(type);
            if (initial != null) { initial = freeze(canonical(type, initial)); check(type, initial); }
            else if (!optional) throw new IllegalArgumentException("Required state field needs a default");
        }
    }
    public static Object remap(Object value, java.util.function.UnaryOperator<Reference> references) {
        if (value instanceof Reference reference) return references.apply(reference);
        if (value instanceof List<?> list) return list.stream().map(child -> remap(child, references)).toList();
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, child) -> result.put((String) key, remap(child, references))); return Map.copyOf(result);
        }
        return value;
    }
    public record Schema(Map<String, Field> fields) {
        public Schema {
            fields = Map.copyOf(fields);
            if (fields.size() > 64) throw new IllegalArgumentException("Too many state fields");
            fields.keySet().forEach(ProgramData::key);
        }
        public Map<String, Object> initial() {
            Map<String, Object> values = new LinkedHashMap<>();
            fields.forEach((name, field) -> { if (field.initial() != null) values.put(name, field.initial()); });
            return record(values);
        }
        public Map<String, Object> update(Map<String, Object> previous, Map<String, Object> patch, List<String> clear) {
            Map<String, Object> next = new LinkedHashMap<>(previous);
            for (String name : clear) {
                Field field = fields.get(name);
                if (field == null || !field.optional() || patch.containsKey(name)) throw new IllegalArgumentException("Invalid cleared state field: " + name);
                next.remove(name);
            }
            patch.forEach((name, value) -> {
                Field field = fields.get(name);
                if (field == null) throw new IllegalArgumentException("Undeclared state field: " + name);
                Object canonical = canonical(field.type(), value);
                check(field.type(), canonical); next.put(name, canonical);
            });
            return record(next);
        }
    }
    private static Object canonical(Type type, Object value) {
        // An empty Lua table has no intrinsic distinction between a list and a record.
        return type == Type.LIST && value instanceof Map<?, ?> map && map.isEmpty() ? List.of() : value;
    }
    public static int weight(Object value) {
        if (value instanceof String text) return 16 + text.length() * 2;
        if (value instanceof Reference reference) return 64 + reference.identity().length() * 2;
        if (value instanceof List<?> list) return 16 + list.stream().mapToInt(ProgramData::weight).sum();
        if (value instanceof Map<?, ?> map) return 16 + map.entrySet().stream()
                .mapToInt(entry -> weight(entry.getKey()) + weight(entry.getValue())).sum();
        return 16;
    }
    private static void check(Type type, Object value) {
        boolean valid = switch (type) {
            case INTEGER -> value instanceof Integer;
            case BOOLEAN -> value instanceof Boolean;
            case STRING -> value instanceof String;
            case REFERENCE -> value instanceof Reference;
            case LIST -> value instanceof List<?>;
            case RECORD -> value instanceof Map<?, ?>;
        };
        if (!valid) throw new IllegalArgumentException("State value requires " + type);
    }
    public static Object freeze(Object value) {
        Object copy = freeze(value, 0, new int[]{0});
        if (weight(copy) > 32_768) throw new IllegalArgumentException("Program data size exceeded");
        return copy;
    }
    public static Map<String, Object> record(Map<String, ?> values) {
        @SuppressWarnings("unchecked") Map<String, Object> result = (Map<String, Object>) freeze(values);
        return result;
    }
    private static Object freeze(Object value, int depth, int[] nodes) {
        if (depth > 8 || ++nodes[0] > 2048) throw new IllegalArgumentException("Program data budget exceeded");
        if (value instanceof Integer || value instanceof Boolean || value instanceof Reference) return value;
        if (value instanceof String text) {
            if (text.length() > 4096) throw new IllegalArgumentException("Program string too long");
            return text;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            for (Object child : list) copy.add(freeze(child, depth + 1, nodes));
            return List.copyOf(copy);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (var entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String name)) throw new IllegalArgumentException("Expected record key");
                key(name); copy.put(name, freeze(entry.getValue(), depth + 1, nodes));
            }
            return Map.copyOf(copy);
        }
        throw new IllegalArgumentException("Unsupported program value");
    }
    private static void key(String value) {
        if (value == null || value.isBlank() || value.length() > 128) throw new IllegalArgumentException("Invalid program data key");
    }
}
