package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One planning/commit path for damage, healing and their replacement chains. */
final class LuaHealthActionExecutor {
    private record Intent(JsonObject value, Set<String> used) {}
    private final List<LuaBehaviorScope> scopes;
    private final LuaPropertyModel properties;

    LuaHealthActionExecutor(List<LuaBehaviorScope> scopes, LuaPropertyModel properties) {
        this.scopes = scopes;
        this.properties = properties;
    }

    JsonObject execute(String action, JsonObject request, JsonObject view, LuaBudget budget) {
        return new Planning(action, request, view, budget).execute();
    }

    private final class Planning {
        private final JsonObject view;
        private final LuaBudget budget;
        private final List<LuaBehaviorScope.Transformation> transformations = new ArrayList<>();
        private final Map<LuaBehaviorScope, LuaProgramState.Draft> drafts = new LinkedHashMap<>();
        private final Map<String, Integer> applications = new LinkedHashMap<>();
        private final List<Intent> intents = new ArrayList<>();
        private final JsonObject plan = new JsonObject();

        Planning(String action, JsonObject request, JsonObject view, LuaBudget budget) {
            if (!List.of("damage", "heal").contains(action)) throw new IllegalArgumentException("Unsupported health action");
            this.view = view;
            this.budget = budget;
            for (LuaBehaviorScope scope : scopes) {
                budget.hostStep();
                transformations.addAll(scope.transformations(budget));
            }
            transformations.sort(Comparator.comparingLong(LuaBehaviorScope.Transformation::order));
            plan.add("source", request.get("source").deepCopy());
            plan.add("actor", request.get("actor").deepCopy());
            plan.addProperty("requested_action", action);
            for (JsonElement element : request.getAsJsonArray("targets")) {
                budget.hostStep();
                JsonObject item = element.getAsJsonObject();
                properties.validateHealthTarget(item.get("target"), view);
                JsonObject intent = new JsonObject();
                intent.add("source", plan.get("source").deepCopy());
                intent.add("actor", plan.get("actor").deepCopy());
                intent.add("target", item.get("target").deepCopy());
                intent.add("original_target", item.get("target").deepCopy());
                intent.addProperty("action", action);
                intent.addProperty("original_action", action);
                intent.addProperty("intent_index", intents.size() + 1);
                intent.add("base_amount", item.get("amount").deepCopy());
                intent.add("amount", item.get("amount").deepCopy());
                JsonObject group = new JsonObject();
                group.add("targets", request.getAsJsonArray("targets").deepCopy());
                group.addProperty("index", intents.size() + 1);
                intent.add("group", group);
                intent.add("applied", new JsonArray());
                intents.add(new Intent(intent, new HashSet<>()));
            }
        }

        JsonObject execute() {
            for (Intent intent : intents) numeric(intent, "outgoing");
            for (Intent intent : intents) replace(intent);
            for (Intent intent : intents) numeric(intent, "incoming");
            JsonArray targets = new JsonArray();
            for (Intent intent : intents) {
                JsonObject item = new JsonObject();
                for (String key : List.of("target", "original_target", "intent_index", "action", "base_amount", "amount")) {
                    item.add(key, intent.value.get(key).deepCopy());
                }
                item.add("transformations", intent.value.getAsJsonArray("applied").deepCopy());
                targets.add(item);
            }
            plan.add("targets", targets);
            JsonArray updates = new JsonArray();
            for (var entry : drafts.entrySet()) {
                budget.hostStep();
                entry.getValue().verify();
                if (entry.getValue().changed()) updates.add(entry.getKey().stateReservation(entry.getValue()));
            }
            plan.add("state_updates", updates);
            LuaPropertyModel.HealthPlan health = properties.prepareHealthActions(plan, view, budget);
            budget.hostStep();
            // All checks finish before these writes. No callbacks, publication or budget checks in between.
            for (LuaProgramState.Draft draft : drafts.values()) if (draft.changed()) draft.commit();
            health.commit();
            for (JsonElement update : updates) System.out.println("STATE_PLAN_COMMIT " + update);
            JsonObject result = health.publish(budget);
            result.addProperty("status", "applied");
            return result;
        }

        private JsonElement evaluate(LuaBehaviorScope.Transformation registration, Intent intent) {
            LuaProgramState.Draft draft = drafts.computeIfAbsent(registration.scope(), scope -> scope.draftState());
            intent.value.addProperty("application_index", applications.getOrDefault(registration.id(), 0));
            return registration.scope().transform(registration.id(), intent.value, view, draft, budget);
        }

        private boolean matches(LuaBehaviorScope.Transformation registration, Intent intent, String stage) {
            return registration.stage().equals(stage) && registration.action().equals(intent.value.get("action").getAsString())
                    && !intent.used.contains(registration.id());
        }

        private void numeric(Intent intent, String stage) {
            intent.value.addProperty("stage", stage);
            for (LuaBehaviorScope.Transformation registration : transformations) {
                budget.hostStep();
                if (!matches(registration, intent, stage)) continue;
                JsonElement answer = evaluate(registration, intent);
                if (answer == null) continue;
                JsonObject response = response(answer, List.of("amount", "state_patch"));
                JsonElement amount = response.get("amount");
                requireAmount(amount);
                JsonObject step = step(registration, stage);
                step.addProperty("action", intent.value.get("action").getAsString());
                step.add("before", intent.value.get("amount").deepCopy());
                step.add("after", amount.deepCopy());
                reserve(registration, response, step);
                intent.value.add("amount", amount.deepCopy());
                accept(registration, intent, step);
            }
        }

        private void replace(Intent intent) {
            for (int depth = 0; depth <= 64; depth++) {
                intent.value.addProperty("stage", "replacement");
                LuaBehaviorScope.Transformation chosen = null;
                JsonObject response = null;
                for (LuaBehaviorScope.Transformation registration : transformations) {
                    budget.hostStep();
                    if (!matches(registration, intent, "replacement")) continue;
                    JsonElement answer = evaluate(registration, intent);
                    if (answer == null) continue;
                    if (chosen != null) throw new IllegalStateException("Ambiguous replacements; no ordering policy selected");
                    chosen = registration;
                    response = response(answer, List.of("action", "target", "amount", "state_patch"));
                }
                if (chosen == null) return;
                if (depth == 64) throw new IllegalStateException("Replacement chain exceeded 64 transitions");
                if (!response.has("action") && !response.has("target") && !response.has("amount")) {
                    throw new IllegalArgumentException("Replacement needs action, target or amount");
                }
                String previousAction = intent.value.get("action").getAsString();
                JsonObject before = resolved(intent.value);
                if (response.has("action")) {
                    JsonElement action = response.get("action");
                    if (!action.isJsonPrimitive() || !action.getAsJsonPrimitive().isString()
                            || !List.of("damage", "heal").contains(action.getAsString())) {
                        throw new IllegalArgumentException("Replacement supports damage/heal only");
                    }
                    intent.value.add("action", action.deepCopy());
                }
                if (response.has("target")) {
                    properties.validateHealthTarget(response.get("target"), view);
                    intent.value.add("target", response.get("target").deepCopy());
                }
                // Omitting amount explicitly preserves the already calculated magnitude.
                if (response.has("amount")) {
                    requireAmount(response.get("amount"));
                    intent.value.add("amount", response.get("amount").deepCopy());
                }
                JsonObject step = step(chosen, "replacement");
                step.add("before", before);
                step.add("after", resolved(intent.value));
                reserve(chosen, response, step);
                accept(chosen, intent, step);
                if (!previousAction.equals(intent.value.get("action").getAsString())) numeric(intent, "outgoing");
            }
        }

        private void reserve(LuaBehaviorScope.Transformation registration, JsonObject response, JsonObject step) {
            if (!response.has("state_patch")) return;
            LuaProgramState.Draft draft = drafts.get(registration.scope());
            step.addProperty("state_revision_before", draft.revision());
            draft.reserve(response.getAsJsonObject("state_patch"));
            step.addProperty("state_revision_after", draft.revision());
        }

        private void accept(LuaBehaviorScope.Transformation registration, Intent intent, JsonObject step) {
            intent.used.add(registration.id());
            applications.merge(registration.id(), 1, Integer::sum);
            intent.value.getAsJsonArray("applied").add(step);
            System.out.println("HEALTH_PLAN_STEP " + step);
        }
    }

    private static JsonObject step(LuaBehaviorScope.Transformation registration, String stage) {
        JsonObject step = new JsonObject();
        step.add("registration", registration.reference().deepCopy());
        step.addProperty("stage", stage);
        return step;
    }

    private static JsonObject resolved(JsonObject intent) {
        JsonObject result = new JsonObject();
        for (String key : List.of("action", "target", "amount")) result.add(key, intent.get(key).deepCopy());
        return result;
    }

    private static JsonObject response(JsonElement answer, List<String> allowed) {
        if (!answer.isJsonObject() || !allowed.containsAll(answer.getAsJsonObject().keySet())) {
            throw new IllegalArgumentException("Invalid transformation response fields");
        }
        return answer.getAsJsonObject();
    }

    private static void requireAmount(JsonElement amount) {
        if (amount == null || !amount.isJsonPrimitive() || !amount.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(amount.getAsDouble()) || amount.getAsDouble() < 0
                || amount.getAsDouble() > 9_007_199_254_740_991D) {
            throw new IllegalArgumentException("Invalid health action amount");
        }
    }
}
