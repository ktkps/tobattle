package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Drives the isolated numeric model and supplies receipts for operations not implemented yet. */
final class LuaBehaviorTranscript {
    private final List<LuaBehaviorScope> scopes = new ArrayList<>();
    private final long limit;
    private final LuaReferences references;
    private final LuaPropertyModel properties;
    private final LuaFactQueue queue;
    private final LuaHealthActionExecutor healthActions;
    private LuaBehaviorScope.Replies currentReplies;
    private JsonObject view;
    private long nextBindingOrder;
    private int nesting;

    private LuaBehaviorTranscript(String resource, String source, JsonObject input, long limit) {
        this.limit = limit;
        references = new LuaReferences(input.get("battle").getAsString());
        queue = new LuaFactQueue(scopes, references);
        properties = new LuaPropertyModel(references, System.out::println, () -> ++nextBindingOrder,
                (name, fact, budget) -> queue.generated(name, fact, currentReplies, budget));
        healthActions = new LuaHealthActionExecutor(scopes, properties);
        view = properties.importView(input.getAsJsonObject("view"), new LuaBudget(limit));
        JsonArray contexts = input.getAsJsonArray("contexts");
        if (contexts == null) {
            contexts = new JsonArray();
            contexts.add(input.getAsJsonObject("context"));
        }
        if (contexts.isEmpty() || contexts.size() > 256) throw new IllegalArgumentException("Invalid program count");
        for (JsonElement context : contexts) {
            references.importTrusted(context);
            scopes.add(new LuaBehaviorScope("program-" + (scopes.size() + 1), resource, source,
                    context.getAsJsonObject(), System.out::println, () -> ++nextBindingOrder, references, this::checkpoint));
        }
    }

    static void play(String resource, String source, JsonObject input, long limit) {
        LuaBehaviorTranscript transcript = new LuaBehaviorTranscript(resource, source, input, limit);
        try {
            LuaBudget activation = new LuaBudget(limit);
            transcript.queue.beginRoot();
            LuaBehaviorScope.Replies replies = transcript.replies(input.getAsJsonArray("initial_replies"));
            transcript.currentReplies = replies;
            for (LuaBehaviorScope scope : transcript.scopes) scope.activate(() -> transcript.view, replies, activation);
            transcript.checkpoint(activation, replies);
            report("ACTIVATION", activation);
            JsonArray frames = input.getAsJsonArray("frames");
            if (frames == null) frames = new JsonArray();
            for (JsonElement frame : frames) {
                LuaBudget budget = new LuaBudget(limit);
                transcript.queue.beginRoot();
                transcript.frame(frame.getAsJsonObject(), budget);
                report("FRAME", budget);
            }
        } finally {
            LuaBudget cleanup = new LuaBudget(Math.max(limit, 100_000));
            for (LuaBehaviorScope scope : transcript.scopes) scope.end(cleanup);
        }
    }

    private void frame(JsonObject frame, LuaBudget budget) {
        budget.hostStep();
        if (++nesting > 32) throw new IllegalStateException("Transcript nesting limit reached");
        LuaBehaviorScope.Replies previous = currentReplies;
        currentReplies = replies(frame.getAsJsonArray("replies"));
        try {
            if (frame.has("label")) System.out.println("FRAME " + frame.get("label").getAsString());
            if (frame.has("view")) {
                view = properties.importView(frame.getAsJsonObject("view"), budget);
                // Imported setup must reach a stable boundary before calculating the next action.
                checkpoint(budget, currentReplies);
            }
            String kind = frame.get("kind").getAsString();
            switch (kind) {
                case "refresh" -> checkpoint(budget, currentReplies);
                case "inspect_properties" -> properties.inspect(view);
                case "damage", "heal" -> {
                    LuaSession.Request request = new LuaSession.Request(0, LuaSession.Kind.ACTION,
                            kind, frame.getAsJsonObject("request"));
                    LuaActionContract.Prepared prepared = LuaActionContract.prepare(request, references, view);
                    JsonObject result = prepared.skipped() != null ? prepared.skipped()
                            : healthActions.execute(kind, prepared.request().payload().getAsJsonObject(), view, budget);
                    LuaActionContract.result(kind, result, references);
                    System.out.println("HEALTH_ACTION_RESULT " + result);
                    checkpoint(budget, currentReplies);
                }
                case "direct_health" -> {
                    properties.health(frame.getAsJsonObject("change"), view, budget);
                    checkpoint(budget, currentReplies);
                }
                case "inspect_state" -> {
                    for (LuaBehaviorScope scope : scopes) {
                        budget.hostStep();
                        if (!frame.has("scope") || scope.id().equals(frame.get("scope").getAsString())) {
                            System.out.println("STATE " + scope.id() + " " + scope.stateSnapshot());
                        }
                    }
                }
                case "scope_end" -> {
                    String id = frame.get("scope").getAsString();
                    LuaBehaviorScope scope = scopes.stream().filter(item -> item.id().equals(id)).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("Unknown program scope: " + id));
                    scope.end(budget);
                    checkpoint(budget, currentReplies);
                }
                case "event" -> {
                    queue.external(frame.getAsJsonObject("event"), currentReplies, budget);
                    checkpoint(budget, currentReplies);
                }
                default -> throw new IllegalArgumentException("Unknown transcript frame: " + kind);
            }
        } finally {
            currentReplies = previous;
            nesting--;
        }
    }

    private LuaBehaviorScope.Replies replies(JsonArray supplied) {
        JsonArray answers = supplied == null ? new JsonArray() : supplied;
        int[] index = {0};
        return new LuaBehaviorScope.Replies() {
            @Override
            public JsonElement answer(String program, LuaSession.Request request, LuaBudget budget) {
                LuaBehaviorScope.Replies previous = currentReplies;
                currentReplies = this;
                try {
                    budget.hostStep();
                    if (request.kind() == LuaSession.Kind.ACTION && request.operation().equals("change_property")) {
                        JsonObject result = properties.change(program, request.payload().getAsJsonObject(), budget);
                        System.out.println("PROPERTY_RESULT " + result);
                        return result;
                    }
                    if (request.kind() == LuaSession.Kind.ACTION && List.of("damage", "heal").contains(request.operation())) {
                        JsonObject result = healthActions.execute(request.operation(), request.payload().getAsJsonObject(), view, budget);
                        System.out.println("HEALTH_ACTION_RESULT " + result);
                        return result;
                    }
                    if (index[0] >= answers.size()) throw new IllegalStateException("Missing supplied reply for " + request.operation());
                    JsonElement answer = answers.get(index[0]++);
                    // Explicit transcript envelope for facts occurring before this operation completes.
                    if (answer.isJsonObject() && answer.getAsJsonObject().has("during")) {
                        JsonObject envelope = answer.getAsJsonObject();
                        for (JsonElement frame : envelope.getAsJsonArray("during")) frame(frame.getAsJsonObject(), budget);
                        answer = envelope.get("reply");
                        if (answer == null) throw new IllegalArgumentException("Nested-event reply envelope needs reply");
                    }
                    System.out.println("REPLY " + answer);
                    return answer;
                } finally {
                    currentReplies = previous;
                }
            }
        };
    }

    private void checkpoint(LuaBudget budget, LuaBehaviorScope.Replies replies) {
        LuaBehaviorScope.Replies previous = currentReplies;
        currentReplies = replies;
        try {
            stabilize(budget);
            queue.drain(() -> view, budget);
        } finally {
            currentReplies = previous;
        }
    }

    private void stabilize(LuaBudget budget) {
        for (int pass = 0; pass < 64; pass++) {
            budget.hostStep();
            view = properties.project(view);
            List<LuaReferences.Ref> dead = properties.markDeaths(view, budget);
            // A dead source is not a universal cancellation signal for executions it created.
            // Ordinary grants/subscriptions use their Lua active predicate; scope_end remains explicit.
            List<LuaPropertyModel.Contribution> contributions = new ArrayList<>();
            // Every query in the pass sees the same projected boundary. Apply all changes together.
            for (LuaBehaviorScope scope : scopes) {
                budget.hostStep();
                scope.reconcile(view, budget);
                contributions.addAll(scope.contributions());
            }
            boolean changed = properties.synchronize(contributions, budget);
            view = properties.project(view);
            if (!changed && dead.isEmpty()) return;
        }
        throw new IllegalStateException("Property stabilization exceeded 64 passes; no stable result reported");
    }

    private static void report(String label, LuaBudget budget) {
        System.out.println(label + " INSTRUCTIONS " + budget.instructions() + " HOST_STEPS " + budget.hostSteps());
    }

}
