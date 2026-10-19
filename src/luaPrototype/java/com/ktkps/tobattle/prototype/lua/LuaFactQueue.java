package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Immutable facts and frozen reaction candidates; nested boundaries finish before suspended siblings. */
final class LuaFactQueue {
    private record Candidate(LuaBehaviorScope scope, String registration) {}
    private record Pending(JsonObject event, List<Candidate> candidates, LuaBehaviorScope.Replies replies) {}

    private final List<LuaBehaviorScope> scopes;
    private final LuaReferences references;
    private final Map<String, JsonObject> accepted = new LinkedHashMap<>();
    private List<Pending> pending = new ArrayList<>();
    private long sequence;
    private long root;
    private String parent;
    private int depth;

    LuaFactQueue(List<LuaBehaviorScope> scopes, LuaReferences references) {
        this.scopes = scopes;
        this.references = references;
    }

    void beginRoot() {
        if (depth != 0 || !pending.isEmpty()) throw new IllegalStateException("Previous fact root has not finished");
        root++;
    }

    void generated(String name, JsonObject fact, LuaBehaviorScope.Replies replies, LuaBudget budget) {
        JsonObject event = new JsonObject();
        event.addProperty("id", "@fact:" + (sequence + 1));
        event.addProperty("name", name);
        event.add("fact", fact.deepCopy());
        enqueue(event, replies, budget);
    }

    void external(JsonObject event, LuaBehaviorScope.Replies replies, LuaBudget budget) {
        if (!event.has("id") || event.get("id").getAsString().startsWith("@fact:")
                || !event.has("name") || !event.has("fact") || !event.get("fact").isJsonObject()
                || event.has("sequence") || event.has("root") || event.has("parent")) {
            throw new IllegalArgumentException("Invalid external fact envelope");
        }
        enqueue(event, replies, budget);
    }

    private void enqueue(JsonObject input, LuaBehaviorScope.Replies replies, LuaBudget budget) {
        budget.hostStep();
        for (String field : List.of("id", "name")) {
            var value = input.get(field);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                    || value.getAsString().isBlank() || value.getAsString().length() > 128) {
                throw new IllegalArgumentException("Invalid fact " + field);
            }
        }
        String id = input.get("id").getAsString();
        JsonObject old = accepted.get(id);
        if (old != null) {
            if (!old.equals(input)) throw new IllegalArgumentException("Conflicting immutable event: " + id);
            System.out.println("DUPLICATE_EVENT " + id + " ignored");
            return;
        }
        references.importTrusted(input);
        JsonObject event = input.deepCopy();
        event.addProperty("sequence", ++sequence);
        event.addProperty("root", root);
        if (parent != null) event.addProperty("parent", parent);
        List<Candidate> candidates = new ArrayList<>();
        for (LuaBehaviorScope scope : scopes) {
            budget.hostStep();
            for (String registration : scope.candidates(event.get("name").getAsString(), budget)) {
                candidates.add(new Candidate(scope, registration));
            }
        }
        accepted.put(id, input.deepCopy());
        pending.add(new Pending(event, List.copyOf(candidates), replies));
        System.out.println("FACT " + event);
    }

    void drain(Supplier<JsonObject> view, LuaBudget budget) {
        if (pending.isEmpty()) return;
        if (depth >= 32) throw new IllegalStateException("Nested reaction boundary limit reached");
        depth++;
        String previous = parent;
        try {
            // Siblings stay in this frame. Nested calls take only newly produced facts.
            // A single shared FIFO with a reentrancy guard would resume the parent too early.
            while (!pending.isEmpty()) {
                List<Pending> batch = pending;
                pending = new ArrayList<>();
                for (Pending item : batch) {
                    parent = item.event.get("id").getAsString();
                    for (Candidate candidate : item.candidates) {
                        budget.hostStep();
                        candidate.scope.dispatch(candidate.registration, item.event.deepCopy(), view, item.replies, budget);
                        drain(view, budget);
                    }
                }
            }
        } finally {
            parent = previous;
            depth--;
        }
    }
}
