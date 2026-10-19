package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Shared shape/type/availability preparation; individual models own committed changes. */
final class LuaActionContract {
    record Prepared(LuaSession.Request request, JsonObject skipped) {}

    private LuaActionContract() {}

    static Prepared prepare(LuaSession.Request request, LuaReferences refs, JsonObject view) {
        JsonObject data = request.payload().getAsJsonObject().deepCopy();
        switch (request.operation()) {
            case "damage", "heal" -> {
                for (String key : data.keySet()) {
                    if (!java.util.List.of("source", "actor", "targets").contains(key)) {
                        throw new IllegalArgumentException("Unsupported health action request field: " + key);
                    }
                }
                refs.require(data.get("source"), "card");
                live(refs, data.get("actor"), "participant", view);
                JsonArray targets = data.getAsJsonArray("targets");
                if (targets == null || targets.isEmpty() || targets.size() > 256) {
                    throw new IllegalArgumentException("Expected 1..256 health action targets");
                }
                JsonArray eligible = new JsonArray();
                java.util.Set<LuaReferences.Ref> unique = new java.util.HashSet<>();
                for (JsonElement element : targets) {
                    JsonObject item = element.getAsJsonObject();
                    if (item.size() != 2 || !item.has("target") || !item.has("amount")) {
                        throw new IllegalArgumentException("Health action target needs target and amount only");
                    }
                    LuaReferences.Ref target = refs.require(item.get("target"), "card");
                    if (!unique.add(target)) throw new IllegalArgumentException("Duplicate requested health target");
                    number(item.get("amount"), false);
                    if (item.get("amount").getAsDouble() < 0) throw new IllegalArgumentException("Negative health action magnitude");
                    for (JsonElement object : view.getAsJsonArray("objects")) {
                        JsonObject row = object.getAsJsonObject();
                        if (target.equals(refs.require(row.get("ref"), "card"))
                                && row.has("zone") && row.get("zone").getAsString().equals("board")
                                && row.has("alive") && row.get("alive").getAsBoolean()) eligible.add(item);
                    }
                }
                if (eligible.isEmpty()) return skipped(request, "targets_unavailable");
                data.add("targets", eligible);
            }
            case "draw" -> {
                live(refs, data.get("player"), "participant", view);
                number(data.get("count"), true);
                if (data.get("count").getAsDouble() < 1 || data.get("count").getAsDouble() > 256) throw new IllegalArgumentException("Draw count outside prototype bounds");
            }
            case "reveal", "destroy" -> {
                LuaReferences.Ref target = refs.require(data.get("target"), "card");
                if (!refs.available(target, view)) return unavailable(request, data, "target_unavailable");
            }
            case "stop_execution" -> {
                LuaReferences.Ref execution = refs.require(data.get("execution"), "execution");
                if (!refs.available(execution, view)) return unavailable(request, data, "execution_unavailable");
            }
            case "change_property" -> {
                JsonArray targets = data.getAsJsonArray("targets");
                if (targets == null || targets.isEmpty()) throw new IllegalArgumentException("Expected card targets");
                JsonObject scope = data.getAsJsonObject("scope");
                if (scope == null) throw new IllegalArgumentException("Expected target scope");
                LuaReferences.Ref controller = refs.require(scope.get("controller"), "participant");
                String zone = string(scope.get("zone"));
                JsonArray eligible = new JsonArray();
                java.util.Set<LuaReferences.Ref> unique = new java.util.HashSet<>();
                for (JsonElement target : targets) {
                    LuaReferences.Ref ref = refs.require(target, "card");
                    if (!unique.add(ref)) throw new IllegalArgumentException("Duplicate action target");
                    if (!refs.available(ref, view)) continue;
                    for (JsonElement object : view.getAsJsonArray("objects")) {
                        JsonObject row = object.getAsJsonObject();
                        if (refs.require(row.get("ref"), "card").equals(ref)
                                && row.has("zone") && row.get("zone").getAsString().equals(zone)
                                && controller.equals(refs.require(row.get("controller"), "participant"))) eligible.add(target);
                    }
                }
                string(data.get("property"));
                String operation = string(data.get("operation"));
                if (!operation.equals("add") && !operation.equals("set")) throw new IllegalArgumentException("Unknown property operation");
                number(data.get("value"), false);
                string(data.get("until_event"));
                if (eligible.isEmpty()) return skipped(request, "targets_outside_scope");
                data.add("targets", eligible);
            }
            default -> throw new IllegalArgumentException("No prototype action contract: " + request.operation());
        }
        return new Prepared(new LuaSession.Request(request.id(), request.kind(), request.operation(), data), null);
    }

    static void choiceReply(JsonElement reply, LuaReferences refs, JsonObject view) {
        live(refs, reply, "card", view);
    }

    static void result(String operation, JsonElement reply, LuaReferences refs) {
        if (reply == null || !reply.isJsonObject()) throw new IllegalArgumentException("Expected action result object");
        JsonObject data = reply.getAsJsonObject();
        if (data.has("status") && string(data.get("status")).equals("skipped")) {
            string(data.get("reason"));
            return;
        }
        switch (operation) {
            case "damage", "heal" -> {
                if (!data.has("status") || !string(data.get("status")).equals("applied")) {
                    throw new IllegalArgumentException("Expected applied health action receipt");
                }
                refs.require(data.get("source"), "card");
                refs.require(data.get("actor"), "participant");
                if (!operation.equals(string(data.get("requested_action")))) {
                    throw new IllegalArgumentException("Receipt lost the requested action identity");
                }
                JsonArray updates = data.getAsJsonArray("state_updates");
                if (updates == null) throw new IllegalArgumentException("Health action receipt needs state_updates");
                java.util.Set<LuaReferences.Ref> programs = new java.util.HashSet<>();
                for (JsonElement element : updates) {
                    JsonObject update = element.getAsJsonObject();
                    if (!programs.add(refs.require(update.get("program"), "program"))) {
                        throw new IllegalArgumentException("Repeated state update owner");
                    }
                    number(update.get("before_revision"), true);
                    number(update.get("after_revision"), true);
                    if (update.get("before_revision").getAsDouble() < 0
                            || update.get("after_revision").getAsDouble() <= update.get("before_revision").getAsDouble()) {
                        throw new IllegalArgumentException("Invalid state update revisions");
                    }
                }
                JsonArray targets = data.getAsJsonArray("targets");
                if (targets == null || targets.isEmpty()) throw new IllegalArgumentException("Empty health action receipt");
                java.util.Set<Integer> indices = new java.util.HashSet<>();
                for (JsonElement element : targets) {
                    JsonObject target = element.getAsJsonObject();
                    number(target.get("intent_index"), true);
                    double index = target.get("intent_index").getAsDouble();
                    if (index < 1 || index > 256 || !indices.add((int) index)) {
                        throw new IllegalArgumentException("Invalid health intent identity");
                    }
                    refs.require(target.get("target"), "card");
                    refs.require(target.get("original_target"), "card");
                    String resolved = string(target.get("action"));
                    if (!java.util.List.of("damage", "heal").contains(resolved)) throw new IllegalArgumentException("Invalid resolved action");
                    if (resolved.equals("heal")) {
                        number(target.get("restored"), false);
                        if (target.get("restored").getAsDouble() < 0) throw new IllegalArgumentException("Negative healing receipt");
                    }
                    for (String key : new String[]{"base_amount", "amount", "before", "after"}) number(target.get(key), false);
                    if (target.get("amount").getAsDouble() < 0) throw new IllegalArgumentException("Negative resolved magnitude");
                }
            }
            case "draw" -> {
                JsonArray received = data.getAsJsonArray("received");
                if (received == null) throw new IllegalArgumentException("Draw receipt needs received list");
                java.util.Set<LuaReferences.Ref> unique = new java.util.HashSet<>();
                for (JsonElement item : received) {
                    JsonObject card = item.getAsJsonObject();
                    if (!unique.add(refs.require(card.get("ref"), "card"))) throw new IllegalArgumentException("Repeated direct draw receipt");
                    refs.require(card.get("controller"), "participant");
                    string(card.get("zone"));
                }
            }
            case "change_property" -> {
                number(data.get("changed"), true);
                if (data.get("changed").getAsDouble() < 0) throw new IllegalArgumentException("Invalid changed count");
            }
            case "reveal", "destroy", "stop_execution" -> {
                String expected = switch (operation) {
                    case "reveal" -> "revealed";
                    case "destroy" -> "destroyed";
                    default -> "stopped";
                };
                if (!expected.equals(string(data.get("status")))) throw new IllegalArgumentException("Unexpected action status");
            }
            default -> throw new IllegalArgumentException("Unknown action result contract");
        }
    }

    private static Prepared unavailable(LuaSession.Request request, JsonObject data, String reason) {
        if (data.has("if_unavailable") && string(data.get("if_unavailable")).equals("skip")) return skipped(request, reason);
        throw new IllegalArgumentException("Action reference unavailable: " + reason);
    }

    private static Prepared skipped(LuaSession.Request request, String reason) {
        JsonObject result = new JsonObject();
        result.addProperty("status", "skipped");
        result.addProperty("reason", reason);
        return new Prepared(request, result);
    }

    private static void live(LuaReferences refs, JsonElement value, String kind, JsonObject view) {
        if (!refs.available(refs.require(value, kind), view)) throw new IllegalArgumentException("Reference unavailable: " + kind);
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank() || value.getAsString().length() > 128) throw new IllegalArgumentException("Expected action string");
        return value.getAsString();
    }

    private static void number(JsonElement value, boolean integer) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected action number");
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || Math.abs(number) > 9_007_199_254_740_991D || integer && number != Math.rint(number)) throw new IllegalArgumentException("Invalid action number");
    }
}
