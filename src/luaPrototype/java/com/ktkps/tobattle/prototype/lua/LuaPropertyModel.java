package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Numeric state and an ordered modification ledger; no card-specific abilities. */
final class LuaPropertyModel {
    interface Facts {
        void emit(String name, JsonObject fact, LuaBudget budget);
    }
    record Contribution(String id, long order, LuaReferences.Ref target, JsonArray modifiers) {}
    private record Modifier(String id, long order, int index, LuaReferences.Ref target,
                            String property, String operation, double value, boolean provided, String origin) {}
    private static final class Card {
        final Map<String, Double> base;
        final Double initialHealth;
        Map<String, Double> values;
        Double health;
        boolean dead;

        Card(Map<String, Double> base, Double health) {
            this.base = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(base));
            this.initialHealth = health;
            this.values = new LinkedHashMap<>(base);
            this.health = health;
        }
    }

    private final LuaReferences references;
    private final Consumer<String> trace;
    private final LongSupplier nextOrder;
    private final Facts facts;
    private final Map<LuaReferences.Ref, Card> cards = new LinkedHashMap<>();
    private Map<String, Modifier> modifiers = new LinkedHashMap<>();

    LuaPropertyModel(LuaReferences references, Consumer<String> trace, LongSupplier nextOrder, Facts facts) {
        this.references = references;
        this.trace = trace;
        this.nextOrder = nextOrder;
        this.facts = facts;
    }

    JsonObject importView(JsonObject incoming, LuaBudget budget) {
        references.importView(incoming);
        Map<LuaReferences.Ref, Card> additions = new LinkedHashMap<>();
        for (JsonElement element : incoming.getAsJsonArray("objects")) {
            budget.hostStep();
            JsonObject row = element.getAsJsonObject();
            if (row.has("properties") || row.has("current_health")) {
                throw new IllegalArgumentException("Computed properties and health belong to the numeric model");
            }
            LuaReferences.Ref ref = references.require(row.get("ref"), "card");
            Card existing = cards.get(ref);
            if (row.has("base_properties")) {
                Map<String, Double> base = readBase(row.getAsJsonObject("base_properties"));
                if (existing != null && !existing.base.equals(base)) throw new IllegalArgumentException("Base replacement requires an explicit transformation contract");
                if (existing == null) {
                    Double health = null;
                    if (base.containsKey("max_health")) {
                        if (!row.has("category") || !row.get("category").getAsString().equals("creature")) {
                            throw new IllegalArgumentException("Health model currently supports creature instances only");
                        }
                        if (base.get("max_health") < 1) throw new IllegalArgumentException("Initial maximum health must be positive");
                        health = number(row.get("initial_health"));
                        if (health <= 0 || health > base.get("max_health")) throw new IllegalArgumentException("Invalid initial health");
                    } else if (row.has("initial_health")) throw new IllegalArgumentException("Health requires max_health");
                    existing = new Card(base, health);
                    additions.put(ref, existing);
                }
            }
            if (existing != null) {
                if (row.has("initial_health") && !java.util.Objects.equals(existing.initialHealth, number(row.get("initial_health")))) {
                    throw new IllegalArgumentException("Use an explicit health operation instead of replacing initial health");
                }
                if (existing.dead && row.has("alive") && row.get("alive").getAsBoolean()) throw new IllegalArgumentException("Resurrection is not implemented");
            }
        }
        cards.putAll(additions);
        return project(incoming);
    }

    boolean synchronize(List<Contribution> contributions, LuaBudget budget) {
        Map<String, Modifier> desired = new LinkedHashMap<>();
        for (Modifier modifier : modifiers.values()) {
            budget.hostStep();
            if (!modifier.provided) desired.put(modifier.id, modifier);
        }
        for (Contribution contribution : contributions) {
            int index = 0;
            for (JsonElement element : contribution.modifiers) {
                budget.hostStep();
                JsonObject data = element.getAsJsonObject();
                Modifier modifier = new Modifier(contribution.id + "/" + index, contribution.order, index++,
                        contribution.target, data.get("property").getAsString(), data.get("operation").getAsString(),
                        number(data.get("value")), true, contribution.id);
                validate(modifier);
                if (desired.put(modifier.id, modifier) != null) throw new IllegalArgumentException("Duplicate modifier identity");
            }
        }
        if (desired.equals(modifiers)) return false;
        commit(desired, "GRANT_SYNC", budget);
        return true;
    }

    JsonObject change(String origin, JsonObject request, LuaBudget budget) {
        if (!request.get("until_event").getAsString().equals("battle_end")) {
            throw new IllegalArgumentException("Other expiration policies are not implemented");
        }
        Map<String, Modifier> desired = new LinkedHashMap<>(modifiers);
        long order = nextOrder.getAsLong();
        int count = 0;
        for (JsonElement target : request.getAsJsonArray("targets")) {
            budget.hostStep();
            LuaReferences.Ref ref = references.require(target, "card");
            Modifier modifier = new Modifier("change-" + order + "/" + count, order, count++, ref,
                    request.get("property").getAsString(), request.get("operation").getAsString(),
                    number(request.get("value")), false, origin);
            validate(modifier);
            desired.put(modifier.id, modifier);
        }
        commit(desired, "CHANGE_PROPERTY", budget);
        JsonObject result = new JsonObject();
        result.addProperty("changed", count);
        return result;
    }

    void validateHealthTarget(JsonElement target, JsonObject view) {
        healthCard(references.require(target, "card"), view);
    }

    /** Prepared health writes; state and health commit before any publication or Lua callback. */
    final class HealthPlan {
        private final Map<LuaReferences.Ref, Double> resulting;
        private final Map<LuaReferences.Ref, String> actions;
        private final JsonArray changes;
        private final JsonObject fact;

        private HealthPlan(Map<LuaReferences.Ref, Double> resulting, Map<LuaReferences.Ref, String> actions,
                           JsonObject fact, JsonArray changes) {
            this.resulting = resulting;
            this.actions = actions;
            this.fact = fact;
            this.changes = changes;
        }

        void commit() {
            for (var item : resulting.entrySet()) cards.get(item.getKey()).health = item.getValue();
        }

        JsonObject publish(LuaBudget budget) {
            for (var item : resulting.entrySet()) {
                trace.accept("HEALTH_" + actions.get(item.getKey()).toUpperCase(java.util.Locale.ROOT)
                        + " target=" + item.getKey().id() + " current=" + item.getValue());
            }
            for (String action : List.of("damage", "heal")) {
                JsonArray members = new JsonArray();
                for (JsonElement target : fact.getAsJsonArray("targets")) {
                    if (target.getAsJsonObject().get("action").getAsString().equals(action)) members.add(target.deepCopy());
                }
                if (!members.isEmpty()) {
                    JsonObject resolved = fact.deepCopy();
                    resolved.addProperty("action", action);
                    resolved.add("targets", members);
                    facts.emit(action.equals("damage") ? "damage_resolved" : "healing_resolved", resolved, budget);
                }
            }
            for (JsonElement change : changes) emitHealth(change.getAsJsonObject(), budget);
            return fact.deepCopy();
        }
    }

    HealthPlan prepareHealthActions(JsonObject plan, JsonObject view, LuaBudget budget) {
        JsonArray group = plan.getAsJsonArray("targets");
        Map<LuaReferences.Ref, String> actions = new LinkedHashMap<>();
        Map<LuaReferences.Ref, Double> totals = new LinkedHashMap<>();
        Map<LuaReferences.Ref, Double> resulting = new LinkedHashMap<>();
        JsonArray targets = new JsonArray();
        for (JsonElement element : group) {
            budget.hostStep();
            JsonObject item = element.getAsJsonObject();
            LuaReferences.Ref target = references.require(item.get("target"), "card");
            healthCard(target, view);
            double amount = number(item.get("amount"));
            String action = item.get("action").getAsString();
            if (amount < 0 || !List.of("damage", "heal").contains(action)) throw new IllegalArgumentException("Invalid health group");
            String old = actions.putIfAbsent(target, action);
            if (old != null && (!old.equals(action) || action.equals("heal"))) {
                throw new IllegalArgumentException("Colliding healing/mixed intents need a separate allocation contract");
            }
            totals.merge(target, amount, (left, right) -> checked(left + right));
        }
        for (var entry : totals.entrySet()) {
            budget.hostStep();
            Card card = cards.get(entry.getKey());
            double next = actions.get(entry.getKey()).equals("damage") ? checked(card.health - entry.getValue())
                    : Math.min(card.values.get("max_health"), checked(card.health + entry.getValue()));
            resulting.put(entry.getKey(), next);
        }
        for (JsonElement element : group) {
            budget.hostStep();
            JsonObject item = element.getAsJsonObject();
            LuaReferences.Ref target = references.require(item.get("target"), "card");
            Card card = cards.get(target);
            JsonObject result = item.deepCopy();
            result.addProperty("before", card.health);
            result.addProperty("after", resulting.get(target));
            result.addProperty("reason", item.get("action").getAsString());
            if (item.get("action").getAsString().equals("heal")) {
                result.addProperty("restored", resulting.get(target) - card.health);
            }
            targets.add(result);
        }
        JsonObject fact = plan.deepCopy();
        fact.add("targets", targets);
        JsonArray changes = new JsonArray();
        for (var entry : totals.entrySet()) {
            LuaReferences.Ref ref = entry.getKey();
            JsonObject change = healthFact(ref, cards.get(ref).health, resulting.get(ref), actions.get(ref));
            change.addProperty("amount", entry.getValue());
            changes.add(change);
        }
        return new HealthPlan(resulting, actions, fact, changes);
    }

    /** A direct health change is a property write, not a damage event. */
    void health(JsonObject request, JsonObject view, LuaBudget budget) {
        budget.hostStep();
        LuaReferences.Ref target = references.require(request.get("target"), "card");
        Card card = healthCard(target, view);
        double value = number(request.get("value"));
        double next = switch (request.get("operation").getAsString()) {
            case "add" -> checked(card.health + value);
            case "set" -> value;
            default -> throw new IllegalArgumentException("Unknown current health operation");
        };
        double before = card.health;
        card.health = Math.min(card.values.get("max_health"), next);
        trace.accept("HEALTH_DIRECT target=" + target.id() + " current=" + card.health);
        emitHealth(healthFact(target, before, card.health, "direct_health"), budget);
    }

    List<LuaReferences.Ref> markDeaths(JsonObject view, LuaBudget budget) {
        List<LuaReferences.Ref> dead = new ArrayList<>();
        Map<LuaReferences.Ref, JsonObject> deadRows = new LinkedHashMap<>();
        for (JsonElement element : view.getAsJsonArray("objects")) {
            budget.hostStep();
            JsonObject row = element.getAsJsonObject();
            LuaReferences.Ref ref = references.require(row.get("ref"), "card");
            Card card = cards.get(ref);
            if (card == null || card.health == null || card.dead || card.health > 0
                    || !row.has("zone") || !row.get("zone").getAsString().equals("board")) continue;
            dead.add(ref);
            deadRows.put(ref, row);
        }
        JsonArray members = new JsonArray();
        for (LuaReferences.Ref ref : dead) {
            JsonObject member = new JsonObject();
            member.add("target", LuaReferences.encode(ref));
            member.add("last_known", deadRows.get(ref).deepCopy());
            members.add(member);
        }
        // All snapshots are captured before any member is removed; publish after the whole group.
        for (LuaReferences.Ref ref : dead) {
            Card card = cards.get(ref);
            card.dead = true;
            JsonObject row = deadRows.get(ref);
            trace.accept("DEATH_LAST_KNOWN " + row.deepCopy());
            row.addProperty("alive", false);
            row.addProperty("zone", "void");
            trace.accept("CREATURE_DEAD target=" + ref.id());
        }
        if (!members.isEmpty()) {
            JsonObject fact = new JsonObject();
            fact.add("members", members);
            facts.emit("creatures_died", fact, budget);
        }
        return dead;
    }

    JsonObject project(JsonObject view) {
        JsonObject result = view.deepCopy();
        for (JsonElement element : result.getAsJsonArray("objects")) {
            JsonObject row = element.getAsJsonObject();
            Card card = cards.get(references.require(row.get("ref"), "card"));
            if (card == null) continue;
            JsonObject values = new JsonObject();
            card.values.forEach(values::addProperty);
            row.add("properties", values);
            if (card.health != null) row.addProperty("current_health", card.health);
        }
        return result;
    }

    void inspect(JsonObject view) {
        for (JsonElement element : project(view).getAsJsonArray("objects")) {
            JsonObject row = element.getAsJsonObject();
            if (row.has("properties")) trace.accept("PROPERTIES " + row);
        }
    }

    private void commit(Map<String, Modifier> desired, String reason, LuaBudget budget) {
        Map<LuaReferences.Ref, Map<String, Double>> computed = new LinkedHashMap<>();
        Map<LuaReferences.Ref, Double> newHealth = new LinkedHashMap<>();
        for (var entry : cards.entrySet()) {
            budget.hostStep();
            computed.put(entry.getKey(), new LinkedHashMap<>(entry.getValue().base));
        }
        List<Modifier> ordered = new ArrayList<>(desired.values());
        ordered.sort(Comparator.comparingLong(Modifier::order).thenComparingInt(Modifier::index).thenComparing(Modifier::id));
        for (Modifier modifier : ordered) {
            budget.hostStep();
            validate(modifier);
            Map<String, Double> values = computed.get(modifier.target);
            double value = values.get(modifier.property);
            value = modifier.operation.equals("set") ? modifier.value : checked(value + modifier.value);
            // Agreed rule: clamp after each chronological cost operation; there is no discount credit.
            if (modifier.property.equals("cost")) value = Math.max(0, value);
            values.put(modifier.property, value);
            if (modifier.property.equals("max_health") && !modifiers.containsKey(modifier.id)) {
                newHealth.merge(modifier.target, modifier.value, (left, right) -> checked(left + right));
            }
        }
        Map<LuaReferences.Ref, Double> health = new LinkedHashMap<>();
        for (var entry : cards.entrySet()) {
            budget.hostStep();
            Card card = entry.getValue();
            if (card.health != null) {
                health.put(entry.getKey(), Math.min(computed.get(entry.getKey()).get("max_health"),
                        checked(card.health + newHealth.getOrDefault(entry.getKey(), 0D))));
            }
        }
        // No computed property or health value changes before the entire batch passes validation.
        modifiers = desired;
        List<JsonObject> propertyFacts = new ArrayList<>();
        List<JsonObject> healthFacts = new ArrayList<>();
        for (var entry : computed.entrySet()) {
            Card card = cards.get(entry.getKey());
            if (!card.values.equals(entry.getValue())) {
                JsonObject fact = new JsonObject();
                fact.add("target", LuaReferences.encode(entry.getKey()));
                fact.add("before", numericObject(card.values));
                fact.add("after", numericObject(entry.getValue()));
                fact.addProperty("reason", reason);
                propertyFacts.add(fact);
            }
            if (card.health != null) {
                healthFacts.add(healthFact(entry.getKey(), card.health, health.get(entry.getKey()), reason));
            }
            boolean changed = !card.values.equals(entry.getValue())
                    || card.health != null && !card.health.equals(health.get(entry.getKey()));
            card.values = entry.getValue();
            if (card.health != null) card.health = health.get(entry.getKey());
            if (changed) trace.accept("PROPERTY_COMMIT cause=" + reason + " target=" + entry.getKey().id()
                    + " values=" + card.values + " health=" + card.health);
        }
        for (JsonObject fact : propertyFacts) facts.emit("properties_changed", fact, budget);
        for (JsonObject fact : healthFacts) emitHealth(fact, budget);
    }

    private static JsonObject numericObject(Map<String, Double> values) {
        JsonObject object = new JsonObject();
        values.forEach(object::addProperty);
        return object;
    }

    private static JsonObject healthFact(LuaReferences.Ref target, double before, double after, String reason) {
        JsonObject fact = new JsonObject();
        fact.add("target", LuaReferences.encode(target));
        fact.addProperty("before", before);
        fact.addProperty("after", after);
        fact.addProperty("reason", reason);
        return fact;
    }

    private void emitHealth(JsonObject fact, LuaBudget budget) {
        if (fact.get("before").getAsDouble() != fact.get("after").getAsDouble()) {
            facts.emit("health_changed", fact, budget);
        }
    }

    private void validate(Modifier modifier) {
        Card card = cards.get(modifier.target);
        if (card == null || !card.base.containsKey(modifier.property)) throw new IllegalArgumentException("Target has no declared base property: " + modifier.property);
        if (!modifier.operation.equals("add") && !modifier.operation.equals("set")) throw new IllegalArgumentException("Unknown numeric operation");
        checked(modifier.value);
        if (modifier.property.equals("max_health") && (!modifier.operation.equals("add") || modifier.value < 0)) {
            throw new IllegalArgumentException("Maximum health set/decrease semantics are not specified by this prototype");
        }
    }

    private Card healthCard(LuaReferences.Ref ref, JsonObject view) {
        Card card = cards.get(ref);
        if (card == null || card.health == null || card.dead || !references.available(ref, view)) throw new IllegalArgumentException("Health target unavailable");
        for (JsonElement element : view.getAsJsonArray("objects")) {
            JsonObject row = element.getAsJsonObject();
            if (ref.equals(references.require(row.get("ref"), "card"))
                    && row.has("zone") && row.get("zone").getAsString().equals("board")) return card;
        }
        throw new IllegalArgumentException("Health operation requires a board creature");
    }

    private static Map<String, Double> readBase(JsonObject data) {
        Map<String, Double> base = new LinkedHashMap<>();
        if (data.size() > 128) throw new IllegalArgumentException("Too many base properties");
        for (var entry : data.entrySet()) {
            if (!entry.getKey().matches("[a-z_][a-z0-9_]{0,63}")) throw new IllegalArgumentException("Invalid numeric property name");
            double value = number(entry.getValue());
            if (entry.getKey().equals("cost") && value < 0) throw new IllegalArgumentException("Negative base cost");
            base.put(entry.getKey(), value);
        }
        return base;
    }

    private static double number(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected numeric property value");
        return checked(value.getAsDouble());
    }

    private static double checked(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > 9_007_199_254_740_991D) throw new IllegalArgumentException("Numeric property value out of range");
        return value;
    }
}
