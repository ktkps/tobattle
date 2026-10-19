package com.ktkps.tobattle.prototype.lua;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Experimental owner of one program instance's registrations and contribution identities.
 * It does not execute battle actions, calculate properties, or infer card-specific rules.
 */
final class LuaBehaviorScope {
    record Transformation(LuaBehaviorScope scope, String id, long order, String action, String stage, JsonObject reference) {}
    interface Replies {
        JsonElement answer(String program, LuaSession.Request request, LuaBudget budget);
    }

    private static final Gson JSON = new Gson();
    private final String id;
    private final String resource;
    private final String source;
    private final JsonObject baseContext;
    private final Consumer<String> trace;
    private final LongSupplier nextBindingOrder;
    private final LuaReferences references;
    private final JsonObject programReference;
    private final LuaProgramState programState;
    private final BiConsumer<LuaBudget, Replies> boundary;
    private final Map<String, Registration> registrations = new LinkedHashMap<>();
    private long nextRegistration;
    private boolean closed;
    private boolean activated;

    LuaBehaviorScope(String id, String resource, String source, JsonObject context,
                     Consumer<String> trace, LongSupplier nextBindingOrder, LuaReferences references,
                     BiConsumer<LuaBudget, Replies> boundary) {
        this.id = id;
        this.resource = resource;
        this.source = source;
        this.baseContext = context.deepCopy();
        this.trace = trace;
        this.nextBindingOrder = nextBindingOrder;
        this.references = references;
        this.programReference = references.issue("program", id);
        this.programState = new LuaProgramState(references);
        this.boundary = boundary;
    }

    String id() { return id; }

    List<Transformation> transformations(LuaBudget budget) {
        List<Transformation> result = new ArrayList<>();
        if (closed) return result;
        for (Registration registration : registrations.values()) {
            budget.hostStep();
            if (registration.kind == LuaSession.Kind.TRANSFORM) {
                result.add(new Transformation(this, registration.id, registration.order,
                        string(registration.descriptor, "action"), string(registration.descriptor, "stage"),
                        references.issue("registration", registration.id)));
            }
        }
        return result;
    }

    LuaProgramState.Draft draftState() {
        requireOpen();
        return programState.draft();
    }

    JsonObject stateReservation(LuaProgramState.Draft draft) {
        JsonObject result = new JsonObject();
        result.add("program", programReference.deepCopy());
        result.addProperty("before_revision", draft.originalRevision());
        result.addProperty("after_revision", draft.revision());
        return result;
    }

    JsonElement transform(String id, JsonObject intent, JsonObject view, LuaProgramState.Draft draft,
                          LuaBudget budget) {
        if (closed) return null;
        Registration registration = registrations.get(id);
        if (registration == null || registration.kind != LuaSession.Kind.TRANSFORM) return null;
        JsonObject context = context(view, null);
        context.add("state", draft.snapshot());
        context.addProperty("state_revision", draft.revision());
        context.add("intent", intent.deepCopy());
        if (!predicate(registration, "active", context, budget)
                || !predicate(registration, "condition", context, budget)) return null;
        return query(string(registration.descriptor, "apply"), context, budget);
    }

    List<LuaPropertyModel.Contribution> contributions() {
        List<LuaPropertyModel.Contribution> result = new ArrayList<>();
        for (Registration registration : registrations.values()) {
            for (var entry : registration.bindings.entrySet()) {
                Binding binding = entry.getValue();
                result.add(new LuaPropertyModel.Contribution(binding.id, binding.order,
                        entry.getKey().target, binding.modifiers.deepCopy()));
            }
        }
        return result;
    }

    void activate(Supplier<JsonObject> view, Replies replies, LuaBudget budget) {
        requireOpen();
        if (activated) throw new IllegalStateException("Program instance already activated");
        activated = true;
        try (LuaSession declaration = new LuaSession(resource, budget, true, references)) {
            programState.initialize(declaration.stateSchema(source));
        }
        run("activate", context(view.get(), null), replies, budget, view);
    }

    List<String> candidates(String event, LuaBudget budget) {
        List<String> candidates = new ArrayList<>();
        if (closed) return candidates;
        for (Registration registration : registrations.values()) {
            budget.hostStep();
            if (registration.kind == LuaSession.Kind.SUBSCRIBE && !registration.consumed
                    && string(registration.descriptor, "event").equals(event)) {
                candidates.add(registration.id);
            }
        }
        return candidates;
    }

    void dispatch(String registrationId, JsonObject event, Supplier<JsonObject> view,
                  Replies replies, LuaBudget budget) {
        if (closed) return;
        Registration registration = registrations.get(registrationId);
        if (registration == null || registration.consumed) return;
        budget.hostStep();
        JsonObject context = context(view.get(), event);
        if (!predicate(registration, "active", context, budget)
                || !predicate(registration, "condition", context, budget)) {
            trace.accept("SKIP " + registration.id);
            return;
        }
        // Consume before entering Lua or running the first nested operation.
        if (registration.descriptor.get("once").getAsBoolean()) {
            registration.consumed = true;
            trace.accept("CONSUMED " + registration.id);
        }
        trace.accept("REACTION " + registration.id + " event=" + string(event, "id"));
        // Rebuild the state snapshot after condition evaluation and earlier reactions.
        run(string(registration.descriptor, "handler"), context(view.get(), event), replies, budget, view);
    }

    void reconcile(JsonObject view, LuaBudget budget) {
        if (closed || !activated) return;
        for (Registration registration : List.copyOf(registrations.values())) {
            budget.hostStep();
            if (registration.kind != LuaSession.Kind.PROVIDE) continue;
            JsonObject context = context(view, null);
            boolean active = predicate(registration, "active", context, budget);
            JsonArray plan = new JsonArray();
            if (active) {
                JsonElement value = query(string(registration.descriptor, "evaluate"), context, budget);
                // At this typed boundary, an empty Lua table means an empty contribution list.
                if (value.isJsonObject() && value.getAsJsonObject().isEmpty()) value = new JsonArray();
                if (!value.isJsonArray()) throw new IllegalArgumentException("Expected a contribution list");
                plan = value.getAsJsonArray();
            }
            Map<BindingKey, JsonArray> desired = validatePlan(plan, budget, view);
            for (Map.Entry<BindingKey, JsonArray> item : desired.entrySet()) {
                Binding existing = registration.bindings.get(item.getKey());
                if (existing != null && !existing.modifiers.equals(item.getValue())) {
                    throw new IllegalStateException("Dynamic contribution values are not specified by this prototype");
                }
            }
            if (active && !registration.wasActive) registration.episode++;
            registration.wasActive = active;
            for (BindingKey key : List.copyOf(registration.bindings.keySet())) {
                budget.hostStep();
                if (!desired.containsKey(key)) removeBinding(registration, key);
            }
            for (Map.Entry<BindingKey, JsonArray> item : desired.entrySet()) {
                budget.hostStep();
                Binding binding = registration.bindings.get(item.getKey());
                if (binding == null) {
                    long order = nextBindingOrder.getAsLong();
                    binding = new Binding("binding-" + order, order, registration.episode, item.getValue().deepCopy());
                    registration.bindings.put(item.getKey(), binding);
                    traceBinding("ADD", registration, item.getKey(), binding);
                } else {
                    traceBinding("KEEP", registration, item.getKey(), binding);
                }
            }
        }
    }

    void end(LuaBudget budget) {
        if (closed) return;
        closed = true;
        for (Registration registration : registrations.values()) {
            budget.hostStep();
            for (BindingKey key : List.copyOf(registration.bindings.keySet())) {
                budget.hostStep();
                removeBinding(registration, key);
            }
            trace.accept("UNREGISTER " + registration.id);
        }
        registrations.clear();
        programState.end();
        trace.accept("SCOPE_END " + id);
    }

    JsonObject stateSnapshot() {
        requireOpen();
        return programState.receipt("snapshot");
    }

    private void run(String export, JsonObject context, Replies replies, LuaBudget budget, Supplier<JsonObject> view) {
        try (LuaSession session = new LuaSession(resource, budget, false, references)) {
            LuaSession.Step step = session.start(source, export, context);
            while (step instanceof LuaSession.Request request) {
                budget.hostStep();
                trace.accept("REQUEST " + id + " #" + request.id() + " " + request.kind()
                        + " " + request.operation() + " " + JSON.toJson(request.payload()));
                JsonElement reply;
                if (request.kind() == LuaSession.Kind.SUBSCRIBE || request.kind() == LuaSession.Kind.PROVIDE
                        || request.kind() == LuaSession.Kind.TRANSFORM) {
                    reply = register(request, session);
                } else if (request.kind() == LuaSession.Kind.STATE_READ) {
                    reply = programState.receipt("snapshot");
                    trace.accept("STATE_READ " + id + " " + JSON.toJson(reply));
                } else if (request.kind() == LuaSession.Kind.STATE_PATCH) {
                    reply = programState.patch(request.payload().getAsJsonObject());
                    trace.accept("STATE_PATCH " + id + " " + JSON.toJson(reply));
                } else {
                    LuaSession.Request prepared = request;
                    JsonObject skipped = null;
                    if (request.kind() == LuaSession.Kind.ACTION) {
                        LuaActionContract.Prepared result = LuaActionContract.prepare(request, references, view.get());
                        prepared = result.request();
                        skipped = result.skipped();
                        if (!prepared.payload().equals(request.payload())) trace.accept("PREPARED " + id + " " + prepared.payload());
                    }
                    if (skipped != null) {
                        reply = skipped;
                        trace.accept("PRECHECK_SKIP " + id + " " + reply);
                    } else {
                        reply = replies.answer(id, prepared, budget);
                        if (request.kind() == LuaSession.Kind.ACTION) {
                            references.importTrusted(reply);
                            LuaActionContract.result(request.operation(), reply, references);
                        }
                        if (request.kind() == LuaSession.Kind.CHOICE) LuaActionContract.choiceReply(reply, references, view.get());
                    }
                }
                if (request.kind() != LuaSession.Kind.CHOICE && request.kind() != LuaSession.Kind.STATE_READ) {
                    boundary.accept(budget, replies);
                }
                if (closed) {
                    trace.accept("CANCELLED " + id + " pending continuation discarded");
                    return;
                }
                step = session.resume(request.id(), reply);
            }
            trace.accept("DONE " + id + " " + JSON.toJson(((LuaSession.Completed) step).value()));
        }
    }

    private JsonObject register(LuaSession.Request request, LuaSession session) {
        requireOpen();
        JsonObject descriptor = request.payload().getAsJsonObject().deepCopy();
        String slot = string(descriptor, "slot");
        String active = string(descriptor, "active");
        requireExport(session, active);
        if (request.kind() == LuaSession.Kind.SUBSCRIBE) {
            string(descriptor, "event");
            if (!descriptor.has("once") || !descriptor.get("once").isJsonPrimitive()
                    || !descriptor.get("once").getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("Subscription requires boolean once");
            }
            requireExport(session, string(descriptor, "condition"));
            requireExport(session, string(descriptor, "handler"));
        } else if (request.kind() == LuaSession.Kind.TRANSFORM) {
            for (String key : descriptor.keySet()) {
                if (!List.of("slot", "action", "stage", "active", "condition", "apply").contains(key)) {
                    throw new IllegalArgumentException("Unsupported transformation field: " + key);
                }
            }
            if (!List.of("damage", "heal").contains(string(descriptor, "action"))) {
                throw new IllegalArgumentException("Only damage/heal transformations are implemented");
            }
            String stage = string(descriptor, "stage");
            if (!List.of("outgoing", "replacement", "incoming").contains(stage)) {
                throw new IllegalArgumentException("Unknown health calculation stage");
            }
            requireExport(session, string(descriptor, "condition"));
            requireExport(session, string(descriptor, "apply"));
        } else {
            requireExport(session, string(descriptor, "evaluate"));
        }
        if (registrations.size() >= 256) throw new IllegalStateException("Registration limit reached");
        for (Registration registration : registrations.values()) {
            if (registration.kind == request.kind() && string(registration.descriptor, "slot").equals(slot)) {
                throw new IllegalArgumentException("Duplicate declaration slot: " + slot);
            }
        }
        String registrationId = id + ":registration-" + (++nextRegistration);
        registrations.put(registrationId, new Registration(registrationId, request.kind(), descriptor,
                nextBindingOrder.getAsLong()));
        trace.accept("REGISTER " + registrationId + " slot=" + slot);
        JsonObject reply = new JsonObject();
        reply.add("registration", references.issue("registration", registrationId));
        return reply;
    }

    private boolean predicate(Registration registration, String field, JsonObject context, LuaBudget budget) {
        JsonElement value = query(string(registration.descriptor, field), context, budget);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Predicate must return a boolean: " + field);
        }
        return value.getAsBoolean();
    }

    private JsonElement query(String export, JsonObject context, LuaBudget budget) {
        budget.hostStep();
        // A fresh environment has no api and cannot alter another callback's captured state.
        try (LuaSession session = new LuaSession(resource, budget, true, references)) {
            return session.evaluate(source, export, context);
        }
    }

    private JsonObject context(JsonObject view, JsonObject event) {
        JsonObject context = baseContext.deepCopy();
        context.add("view", view.deepCopy());
        context.add("program", programReference.deepCopy());
        context.add("state", programState.snapshot());
        context.addProperty("state_revision", programState.revision());
        if (event != null) context.add("event", event.deepCopy());
        return context;
    }

    private Map<BindingKey, JsonArray> validatePlan(JsonArray plan, LuaBudget budget, JsonObject view) {
        Map<BindingKey, JsonArray> desired = new LinkedHashMap<>();
        for (JsonElement element : plan) {
            budget.hostStep();
            JsonObject item = element.getAsJsonObject();
            LuaReferences.Ref target = references.require(item.get("target"), "card");
            if (!references.available(target, view)) throw new IllegalArgumentException("Contribution target is unavailable");
            BindingKey key = new BindingKey(string(item, "slot"), target);
            JsonArray modifiers = item.getAsJsonArray("modifiers");
            if (modifiers == null || modifiers.isEmpty()) throw new IllegalArgumentException("Empty modifier list");
            for (JsonElement modifier : modifiers) {
                budget.hostStep();
                JsonObject data = modifier.getAsJsonObject();
                string(data, "property");
                String operation = string(data, "operation");
                if (!operation.equals("add") && !operation.equals("set")) {
                    throw new IllegalArgumentException("Unknown property operation: " + operation);
                }
                if (!data.has("value") || !data.get("value").isJsonPrimitive()
                        || !data.get("value").getAsJsonPrimitive().isNumber()) {
                    throw new IllegalArgumentException("Modifier value must be a number");
                }
            }
            if (desired.put(key, modifiers) != null) throw new IllegalArgumentException("Duplicate contribution: " + key);
        }
        return desired;
    }

    private void removeBinding(Registration registration, BindingKey key) {
        Binding binding = registration.bindings.remove(key);
        traceBinding("REMOVE", registration, key, binding);
    }

    private void traceBinding(String verb, Registration registration, BindingKey key, Binding binding) {
        trace.accept("BINDING_" + verb + " " + binding.id + " order=" + binding.order
                + " episode=" + binding.episode + " origin=" + registration.id
                + "/" + key.slot + " target=" + key.target.id() + " " + JSON.toJson(binding.modifiers));
    }

    private static void requireExport(LuaSession session, String name) {
        if (!name.matches("[A-Za-z_][A-Za-z0-9_]*") || !session.hasExport(name)) {
            throw new IllegalArgumentException("Unknown Lua export: " + name);
        }
    }

    private static String string(JsonObject object, String name) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank() || value.getAsString().length() > 128) {
            throw new IllegalArgumentException("Expected nonempty string: " + name);
        }
        return value.getAsString();
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Program scope has ended: " + id);
    }

    private static final class Registration {
        final String id;
        final LuaSession.Kind kind;
        final JsonObject descriptor;
        final long order;
        final Map<BindingKey, Binding> bindings = new LinkedHashMap<>();
        boolean consumed;
        boolean wasActive;
        long episode;

        Registration(String id, LuaSession.Kind kind, JsonObject descriptor, long order) {
            this.id = id;
            this.kind = kind;
            this.descriptor = descriptor;
            this.order = order;
        }
    }

    private record BindingKey(String slot, LuaReferences.Ref target) {}
    private record Binding(String id, long order, long episode, JsonArray modifiers) {}
}
