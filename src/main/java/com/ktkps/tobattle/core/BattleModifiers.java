package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.EffectRuntime.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Authoritative property ledger. Card fields are derived caches; current health is a separate resource. */
final class BattleModifiers {
    record Boundary(UUID participant, Edge edge) {}
    record Expiry(Boundary boundary, long occurrence) {}
    record Modifier(long sequence, long order, long source, long target, Property property, Operation operation,
                    Object value, Expiry expiry, String key, boolean onBoard, boolean retainOnReturn,
                    Set<Battle.Zone> sourceZones, long sourceForm, UUID sourceController) {
        Modifier { sourceZones = Set.copyOf(sourceZones); }
    }
    private record Key(long source, long target, Property property, String key) {}
    private final UUID battle;
    private final BattleState state;
    private final BattleContent content;
    private final EffectRuntime runtime;
    private final Work work;
    private final BiConsumer<Card, Map<String, Object>> changed;
    private final Map<String, ProgramData.Field> fields = new LinkedHashMap<>();
    /** Execution-local reuse of pure programs, only when every exposed input is identical. */
    private record ContinuousResult(BattleContent.Program program,Context context,List<Continuous> effects){}
    private final Map<Long,ContinuousResult> continuousResults=new HashMap<>();

    BattleModifiers(UUID battle, BattleState state, BattleContent content, EffectRuntime runtime, Work work,
                    BiConsumer<Card, Map<String, Object>> changed) {
        this.battle = battle; this.state = state; this.content = content; this.runtime = runtime; this.work = work; this.changed = changed;
        content.cards().values().forEach(card -> fields.putAll(card.properties().fields()));
    }
    record Prepared(ModifierResult result, Modifier modifier) {}
    ModifierResult add(long source, long target, Property property, Operation operation, Object value, Term term, boolean retain) {
        var prepared = prepare(source, target, property, operation, value, term, retain); commit(prepared); return prepared.result();
    }
    void commit(Prepared prepared) {
        if (prepared.modifier() != null) state.modifiers.put(prepared.modifier().sequence(), prepared.modifier());
    }
    Prepared prepare(long source, long target, Property property, Operation operation, Object value, Term term, boolean retain) {
        work.step(); var card = requireCard(target); var origin = requireCard(source);
        if (!eligible(card, property)) return new Prepared(new ModifierResult(Outcome.SKIPPED, 0), null);
        Object checked = check(property, operation, value);
        Expiry expiry = null;
        if (term.kind() == Duration.TURN_END) {
            if (state.modifierExpiryTurn >= state.turn) return new Prepared(new ModifierResult(Outcome.SKIPPED, 0), null);
            var boundary = new Boundary(state.active, Edge.TURN_END);
            expiry = new Expiry(boundary, Math.incrementExact(state.boundaries.getOrDefault(boundary, 0L)));
        } else if (term.kind() == Duration.BOUNDARY) {
            if (!state.players.containsKey(term.participant())) throw new IllegalArgumentException("Unknown duration participant");
            var boundary = new Boundary(term.participant(), term.edge());
            expiry = new Expiry(boundary, Math.addExact(state.boundaries.getOrDefault(boundary, 0L), term.count()));
        }
        Set<Battle.Zone> zones = term.kind() == Duration.SOURCE ? term.sourceZones() : Set.of();
        if (!zones.isEmpty() && !active(origin, zones)) return new Prepared(new ModifierResult(Outcome.SKIPPED, 0), null);
        if (state.modifiers.size() >= 4096) throw new IllegalStateException("Modifier limit exceeded");
        long sequence = next();
        return new Prepared(new ModifierResult(Outcome.APPLIED, sequence), new Modifier(sequence, sequence, source, target, property, operation, checked, expiry, null,
                card.zone == Battle.Zone.PLAY_AREA, retain, zones, origin.form, origin.controller));
    }
    boolean remove(long id) {
        work.step(); var modifier = state.modifiers.get(id);
        if (modifier == null || modifier.key() != null) return false;
        state.modifiers.remove(id); return true;
    }
    List<Map<String, Object>> query(long target) {
        requireCard(target); List<Map<String, Object>> result = new ArrayList<>();
        for (var modifier : state.modifiers.values().stream().sorted(Comparator.comparingLong(Modifier::order).thenComparingLong(Modifier::sequence)).toList()) {
            work.step(); if (modifier.target() != target) continue;
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("ref", new ProgramData.Reference(battle, ProgramData.Kind.MODIFIER, Long.toString(modifier.sequence())));
            info.put("source", new ProgramData.Reference(battle, ProgramData.Kind.CARD, Long.toString(modifier.source())));
            info.put("property", modifier.property().key()); info.put("operation", modifier.operation().name().toLowerCase(Locale.ROOT)); info.put("value", modifier.value());
            info.put("provided", !modifier.sourceZones().isEmpty()); info.put("continuous", modifier.key() != null); info.put("retain_on_return", modifier.retainOnReturn());
            if (modifier.expiry() != null) {
                info.put("edge", modifier.expiry().boundary().edge().name().toLowerCase(Locale.ROOT));
                info.put("participant", new ProgramData.Reference(battle, ProgramData.Kind.PARTICIPANT, modifier.expiry().boundary().participant().toString()));
                info.put("remaining", Math.toIntExact(modifier.expiry().occurrence() - state.boundaries.getOrDefault(modifier.expiry().boundary(), 0L)));
            }
            result.add(Map.copyOf(info)); if (result.size() > 2048) throw new IllegalStateException("Modifier query limit exceeded");
        }
        return List.copyOf(result);
    }
    void boundary(Edge edge) {
        var boundary = new Boundary(state.active, edge);
        long occurrence = Math.incrementExact(state.boundaries.getOrDefault(boundary, 0L));
        state.boundaries.put(boundary, occurrence);
        state.modifiers.values().removeIf(modifier -> {
            work.step(); return modifier.expiry() != null && modifier.expiry().boundary().equals(boundary) && modifier.expiry().occurrence() <= occurrence;
        });
        if (edge == Edge.TURN_END) state.modifierExpiryTurn = state.turn;
    }
    private long next() { return state.modifierSequence = Math.incrementExact(state.modifierSequence); }
    private Card requireCard(long id) {
        var card = state.cards.get(id); if (card == null) throw new IllegalArgumentException("Unknown property card"); return card;
    }
    private void put(Modifier modifier) {
        if (!state.modifiers.containsKey(modifier.sequence()) && state.modifiers.size() >= 4096) throw new IllegalStateException("Modifier limit exceeded");
        state.modifiers.put(modifier.sequence(), modifier);
    }
    private boolean eligible(Card card, Property property) {
        if (property.custom() && !fields.containsKey(property.name())) throw new IllegalArgumentException("Undeclared property: " + property.name());
        if (property.equals(Property.HEALTH)) throw new IllegalArgumentException("Current health is an immediate resource, not a modifier");
        if (card.zone == Battle.Zone.VOID) return false;
        if (property.equals(Property.ATTACK)) return card.type() == CardDefinition.Type.CREATURE || card.type() == CardDefinition.Type.WEAPON;
        if (property.equals(Property.DURABILITY)) return card.type() == CardDefinition.Type.WEAPON;
        if(property.equals(Property.MAXIMUM_HEALTH) && card.type()==CardDefinition.Type.BUILDING)return true;
        if (property.equals(Property.RETALIATION_ALLOWED) || property.equals(Property.RECEIVES_RETALIATION) || property.equals(Property.ATTACK_COUNT) || property.equals(Property.MAXIMUM_HEALTH) || property.equals(Property.ATTACK_ALLOWED) || property.equals(Property.ENTRY_ATTACK_ALLOWED) || property.equals(Property.TARGET_PRIORITY))
            return card.type() == CardDefinition.Type.HERO || card.type() == CardDefinition.Type.CREATURE;
        return true;
    }
    private boolean bool(Property property) {
        return property.tag() || property.equals(Property.RETALIATION_ALLOWED) || property.equals(Property.RECEIVES_RETALIATION) || property.equals(Property.CLEANUP_ALLOWED) || property.equals(Property.ATTACK_ALLOWED) || property.equals(Property.ENTRY_ATTACK_ALLOWED)
                || property.custom() && fields.get(property.name()).type() == ProgramData.Type.BOOLEAN;
    }
    private Object check(Property property, Operation operation, Object value) {
        Objects.requireNonNull(operation);
        if (bool(property)) {
            if (value instanceof Integer number && (number == 0 || number == 1)) value = number == 1;
            if (!(value instanceof Boolean flag) || operation == Operation.ADD || operation != Operation.SET && !flag)
                throw new IllegalArgumentException("Boolean property needs SET boolean or GRANT/DENY true");
        } else if (property.equals(Property.DEPARTURE)) {
            if (operation != Operation.SET || !(value instanceof String text)) throw new IllegalArgumentException("Structural property needs SET string");
            CardDefinition.Departure.valueOf(text.toUpperCase(Locale.ROOT));
            value = text.toLowerCase(Locale.ROOT);
        } else {
            if (operation == Operation.GRANT || operation == Operation.DENY) throw new IllegalArgumentException("Grant/deny needs a boolean property");
            if (!property.custom() && !(value instanceof Integer)) throw new IllegalArgumentException("Numeric property needs integer");
            if (operation == Operation.ADD && !(value instanceof Integer)) throw new IllegalArgumentException("ADD needs integer");
        }
        if (property.custom()) {
            var schema = new ProgramData.Schema(Map.of(property.name(), fields.get(property.name())));
            value = schema.update(Map.of(), Map.of(property.name(), value), List.of()).get(property.name());
            if (operation == Operation.ADD && fields.get(property.name()).type() != ProgramData.Type.INTEGER) throw new IllegalArgumentException("ADD needs integer property");
        }
        return ProgramData.freeze(value);
    }
    private static boolean active(Card card, Set<Battle.Zone> zones) {
        if (card == null || !zones.contains(card.zone) || card.zone == Battle.Zone.VOID) return false;
        if (card.zone != Battle.Zone.PLAY_AREA) return true;
        return switch (card.type()) { case HERO, CREATURE, BUILDING -> card.health > 0; case WEAPON -> card.durability > 0; case SPELL -> true; };
    }
    private boolean linked(Modifier modifier) {
        if (modifier.sourceZones().isEmpty()) return true;
        Card source = state.cards.get(modifier.source());
        return source != null && source.form == modifier.sourceForm() && source.controller.equals(modifier.sourceController()) && active(source, modifier.sourceZones());
    }
    private boolean reconcile() {
        state.modifiers.values().removeIf(modifier -> {
            work.step(); return state.cards.get(modifier.target()).zone == Battle.Zone.VOID || modifier.key() == null && !linked(modifier);
        });
        Map<Key, Modifier> previous = new HashMap<>();
        for (var modifier : state.modifiers.values()) if (modifier.key() != null) previous.put(new Key(modifier.source(), modifier.target(), modifier.property(), modifier.key()), modifier);
        var available = Set.of(Battle.Zone.PLAY_AREA, Battle.Zone.HAND, Battle.Zone.DRAW);
        for (var source : state.cards.values()) {
            if (!active(source, available)) source.continuousSince = 0;
            else if (source.definition.programs().containsKey(CardDefinition.Hook.CONTINUOUS) && source.continuousSince == 0) source.continuousSince = next();
        }
        var sources = state.cards.values().stream().filter(card -> active(card, available) && card.definition.programs().containsKey(CardDefinition.Hook.CONTINUOUS))
                .sorted(Comparator.comparingLong(card -> card.continuousSince)).toList();
        Map<Key, Modifier> expected = new LinkedHashMap<>();
        for (var source : sources) {
            work.step(); var player = state.players.get(source.controller); String resource = source.definition.programs().get(CardDefinition.Hook.CONTINUOUS);
            var context = new Context(battle, source.controller, state.active, player.hero, source.id, null, null, "CONTINUOUS", player.resources(),
                    Battle.ruleCards(state, source.controller,source.definition.continuousAccess()), null, null, null, source.definition.data(), state.turn, state.rulesStage(),
                    state.players.keySet().stream().filter(id -> !id.equals(source.controller)).findFirst().orElseThrow(), Battle.attributes(state, source.controller,source.definition.continuousAccess()),
                    state.programs.read(source.id, source.form, content.programs().get(resource), runtime, work));
            try {
                var program=content.programs().get(resource);
                var cached=continuousResults.get(source.id);
                if(cached==null || !cached.program().equals(program) || !cached.context().equals(context)){
                    cached=new ContinuousResult(program,context,runtime.continuous(program,context,work));
                    continuousResults.put(source.id,cached);
                }
                for(int layer=1;layer<=(source.type()==CardDefinition.Type.BUILDING?source.buildingLevel:1);layer++)
                for (var effect : cached.effects()) {
                    work.step(); var target = requireCard(effect.target());
                    if (effect.sourceZones().isEmpty() || !available.containsAll(effect.sourceZones())) throw new IllegalArgumentException("Continuous source zones must be play_area/hand/draw");
                    if (!active(source, effect.sourceZones()) || !eligible(target, effect.property())) continue;
                    if (effect.key() == null || effect.key().isBlank() || effect.key().length() > 128) throw new IllegalArgumentException("Invalid continuous key");
                    String contribution=source.type()==CardDefinition.Type.BUILDING?effect.key()+"/level/"+layer:effect.key();
                    var key = new Key(source.id, target.id, effect.property(), contribution); var old = previous.get(key);
                    long identity = old == null ? next() : old.sequence();
                    var modifier = new Modifier(identity, old == null ? identity : old.order(), source.id, target.id, effect.property(), effect.operation(),
                            check(effect.property(), effect.operation(), effect.value()), null, contribution, target.zone == Battle.Zone.PLAY_AREA, false,
                            effect.sourceZones(), source.form, source.controller);
                    if (expected.put(key, modifier) != null) throw new IllegalArgumentException("Duplicate continuous key/target/property");
                }
            } catch (RuntimeException failure) { throw new IllegalStateException("Continuous source=" + source.id + " program=" + resource + ": " + failure.getMessage(), failure); }
        }
        if (previous.equals(expected)) return false;
        state.modifiers.values().removeIf(modifier -> modifier.key() != null); expected.values().forEach(this::put); return true;
    }
    static Map<String, Object> values(Card card) {
        Map<String, Object> values = new LinkedHashMap<>(card.properties);
        values.put("level",card.buildingLevel);
        values.put("attack", card.attack); values.put("maximum_health", card.maximumHealth); values.put("health", card.health);
        values.put("attack_count", card.attackCount); values.put("cleanup_allowed", card.cleanupAllowed);
        values.put("cost", card.cost); values.put("durability", card.durability); values.put("target_priority", card.targetPriority);
        values.put("tags",card.tags.stream().sorted().toList());values.put("receives_retaliation",card.receivesRetaliation);values.put("retaliation_allowed",card.retaliationAllowed); values.put("departure", card.departure.name().toLowerCase(Locale.ROOT));
        values.put("attack_allowed", card.attackAllowed); values.put("entry_attack_allowed", card.entryAttackAllowed); return Map.copyOf(values);
    }
    void refresh() {
        Map<Long, Map<String, Object>> before = new LinkedHashMap<>(); Set<Long> lethal = new HashSet<>();
        for (var card : state.cards.values()) { work.step(); before.put(card.id, values(card)); if (lethal(card)) lethal.add(card.id); }
        boolean stable = false;
        for (int pass = 0; pass < 32; pass++) {
            work.step(); boolean descriptorsChanged = reconcile(), numbersChanged = false;
            Map<Long, List<Modifier>> ordered = new HashMap<>();
            for (var modifier : state.modifiers.values().stream().sorted(Comparator.comparingLong(Modifier::order).thenComparingLong(Modifier::sequence)).toList()) {
                work.step(); ordered.computeIfAbsent(modifier.target(), ignored -> new ArrayList<>()).add(modifier);
            }
            for (var card : state.cards.values()) {
                work.step(); if (card.zone == Battle.Zone.VOID) continue;
                Map<String, Object> calculated = new LinkedHashMap<>(card.definition.properties().initial());
                calculated.putAll(Map.of("attack", card.definition.attack(), "maximum_health", Math.addExact(card.definition.maxHealth(),card.buildingHealthBonus), "cost", card.definition.cost(),
                        "durability", card.definition.durability(), "target_priority", 0, "attack_allowed", true, "entry_attack_allowed", false));
                calculated.put("attack_count", 1); calculated.put("cleanup_allowed", card.definition.cleanup());
                card.definition.tags().forEach(tag -> calculated.put("tag/"+tag,true));calculated.put("receives_retaliation",true);calculated.put("retaliation_allowed",card.type()==CardDefinition.Type.CREATURE); calculated.put("departure", card.definition.departure().name().toLowerCase(Locale.ROOT));
                Set<String> grants = new HashSet<>(), denials = new HashSet<>();
                for (var modifier : ordered.getOrDefault(card.id, List.of())) {
                    work.step(); String key = modifier.property().key();
                    if (modifier.operation() == Operation.GRANT) grants.add(key);
                    else if (modifier.operation() == Operation.DENY) denials.add(key);
                    else {
                        Object base = calculated.get(key);
                        Object value = modifier.operation() == Operation.SET ? modifier.value() : Math.addExact(base == null ? 0 : (Integer) base, (Integer) modifier.value());
                        if (key.equals("cost") || key.equals("target_priority") || key.equals("attack_count")) value = Math.max(0, (Integer) value);
                        calculated.put(key, value);
                    }
                }
                for (String key : grants) calculated.put(key, true);
                for (String key : denials) calculated.put(key, false);
                Map<String, Object> old = values(card), baseline = before.get(card.id);
                card.attack = (Integer) calculated.remove("attack"); card.maximumHealth = Math.max(0, (Integer) calculated.remove("maximum_health"));
                card.cost = (Integer) calculated.remove("cost"); card.durability = (Integer) calculated.remove("durability"); card.targetPriority = (Integer) calculated.remove("target_priority");
                Set<String> tags=new HashSet<>();
                calculated.entrySet().removeIf(entry -> {
                    if(!entry.getKey().startsWith("tag/"))return false;
                    if(Boolean.TRUE.equals(entry.getValue()))tags.add(entry.getKey().substring(4));return true;
                });
                if(tags.size()>64)throw new IllegalStateException("Card tag count exceeded");
                card.tags=Set.copyOf(tags);card.receivesRetaliation=(Boolean)calculated.remove("receives_retaliation");card.retaliationAllowed=(Boolean)calculated.remove("retaliation_allowed");
                card.departure = CardDefinition.Departure.valueOf(((String) calculated.remove("departure")).toUpperCase(Locale.ROOT));
                card.attackCount = Math.clamp((Integer) calculated.remove("attack_count"), 0, 64); card.cleanupAllowed = (Boolean) calculated.remove("cleanup_allowed");
                card.attackAllowed = (Boolean) calculated.remove("attack_allowed"); card.entryAttackAllowed = (Boolean) calculated.remove("entry_attack_allowed");
                if (calculated.size() > 64) throw new IllegalStateException("Card property count exceeded"); card.properties = ProgramData.record(calculated);
                int maximum = (Integer) baseline.get("maximum_health"), health = (Integer) baseline.get("health");
                card.health = card.maximumHealth > maximum && health > 0 ? Math.addExact(health, card.maximumHealth - maximum) : Math.min(health, card.maximumHealth);
                if (lethal.contains(card.id)) card.health = Math.min(0, health);
                if (lethal(card)) lethal.add(card.id);
                numbersChanged |= !old.equals(values(card));
            }
            if (!descriptorsChanged && !numbersChanged) { stable = true; break; }
        }
        if (!stable) throw new IllegalStateException("Property reconciliation did not converge in 32 passes; sources=" + state.cards.values().stream()
                .filter(card -> card.continuousSince != 0).map(card -> card.id + ":" + card.definition.programs().get(CardDefinition.Hook.CONTINUOUS)).toList());
        for (var card : state.cards.values()) if (!before.get(card.id).equals(values(card))) changed.accept(card, before.get(card.id));
    }
    private static boolean lethal(Card card) { return card.zone == Battle.Zone.PLAY_AREA && (card.type() == CardDefinition.Type.HERO || card.type() == CardDefinition.Type.CREATURE || card.type()==CardDefinition.Type.BUILDING) && card.health <= 0; }
    void resetSource(long source) { resetSource(source, true); }
    void resetSource(long source, boolean endLinks) {
        state.modifiers.values().removeIf(modifier -> modifier.source() == source && (modifier.key() != null || endLinks && !modifier.sourceZones().isEmpty()));
        state.cards.get(source).continuousSince = 0;
    }
    void returned(long target) {
        resetSource(target); state.modifiers.values().removeIf(modifier -> modifier.target() == target && (modifier.key() != null || modifier.onBoard() && !modifier.retainOnReturn()));
    }
    void transformed(long target) { resetSource(target); state.modifiers.values().removeIf(modifier -> modifier.target() == target); }
    Map<Long, Long> copyTo(long source, long target, boolean board) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (var old : List.copyOf(state.modifiers.values())) {
            work.step(); if (old.target() != source) continue;
            boolean self = old.source() == source; long sequence = next(); var copy = state.cards.get(target);
            put(new Modifier(sequence, old.order(), self ? target : old.source(), target, old.property(), old.operation(), old.value(), old.expiry(), old.key(),
                    board && old.onBoard(), old.retainOnReturn(), old.sourceZones(), self ? copy.form : old.sourceForm(), self ? copy.controller : old.sourceController()));
            ids.put(old.sequence(), sequence);
        }
        return Map.copyOf(ids);
    }
    void remapCopied(Map<Long, Long> copied, java.util.function.UnaryOperator<ProgramData.Reference> references) {
        for (long id : copied.values()) {
            work.step(); var old = state.modifiers.get(id);
            Object value = ProgramData.freeze(ProgramData.remap(old.value(), references));
            state.modifiers.put(id, new Modifier(old.sequence(), old.order(), old.source(), old.target(), old.property(), old.operation(),
                    value, old.expiry(), old.key(), old.onBoard(), old.retainOnReturn(), old.sourceZones(), old.sourceForm(), old.sourceController()));
        }
    }
}
