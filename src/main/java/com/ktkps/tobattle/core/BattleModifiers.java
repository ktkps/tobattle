package com.ktkps.tobattle.core;

import com.ktkps.tobattle.core.BattleState.Card;
import com.ktkps.tobattle.core.EffectRuntime.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Authoritative property ledger. Card fields are derived caches; current health is a separate resource. */
final class BattleModifiers {
    record Boundary(UUID participant, Edge edge) {}
    record Expiry(Boundary boundary, long occurrence,boolean followsController) {
        Expiry(Boundary boundary,long occurrence){this(boundary,occurrence,false);}
    }
    record Modifier(long sequence, long order, long source, long target, Property property, Operation operation,
                    Object value, Expiry expiry, String key, boolean onBoard, boolean retainOnReturn,
                    Set<Battle.Zone> sourceZones, long sourceForm, UUID sourceController, long provider) {
        Modifier { sourceZones = Set.copyOf(sourceZones); }
        Modifier(long sequence, long order, long source, long target, Property property, Operation operation, Object value, Expiry expiry, String key, boolean onBoard, boolean retainOnReturn, Set<Battle.Zone> sourceZones, long sourceForm, UUID sourceController) {
            this(sequence,order,source,target,property,operation,value,expiry,key,onBoard,retainOnReturn,sourceZones,sourceForm,sourceController,0);
        }
    }
    /** A registered pure query owns its lifetime; its derived contributions are never copied. */
    record Provider(long id, long source, long form, UUID actor, String program, Map<String,Object> parameters,
                    Access access, Expiry expiry, Set<Battle.Zone> sourceZones) {
        Provider { parameters = ProgramData.record(parameters); sourceZones = Set.copyOf(sourceZones); }
    }
    private record Key(long source, long provider, long target, Property property, String key) {}
    private record ProviderKey(long source, long provider) {}
    private final UUID battle;
    private final BattleState state;
    private final BattleContent content;
    private final EffectRuntime runtime;
    private final Work work;
    private final BiConsumer<Card, Map<String, Object>> changed;
    private final Map<String, ProgramData.Field> fields;
    /** Execution-local reuse of pure programs, only when every exposed input is identical. */
    private record ContinuousResult(BattleContent.Program program,Context context,List<Continuous> effects){}
    private final Map<ProviderKey,ContinuousResult> continuousResults=new HashMap<>();

    BattleModifiers(UUID battle, BattleState state, BattleContent content, EffectRuntime runtime, Work work,
                    BiConsumer<Card, Map<String, Object>> changed) {
        this.battle = battle; this.state = state; this.content = content; this.runtime = runtime; this.work = work; this.changed = changed;
        fields=content.propertyFields();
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
        Expiry expiry = expiry(term,target);
        if (term.kind() == Duration.TURN_END && expiry == null) return new Prepared(new ModifierResult(Outcome.SKIPPED, 0), null);
        Set<Battle.Zone> zones = term.kind() == Duration.SOURCE ? term.sourceZones() : Set.of();
        if (!zones.isEmpty() && !active(origin, zones)) return new Prepared(new ModifierResult(Outcome.SKIPPED, 0), null);
        if (state.modifiers.size() >= 4096) throw new IllegalStateException("Modifier limit exceeded");
        long sequence = next();
        return new Prepared(new ModifierResult(Outcome.APPLIED, sequence), new Modifier(sequence, sequence, source, target, property, operation, checked, expiry, null,
                card.zone == Battle.Zone.PLAY_AREA, retain, zones, origin.form, origin.controller));
    }
    /** Consume grant units in grant order; expiry removes only the remaining units of its grant. */
    void consumeArmor(long target,int units) {
        var card=requireCard(target);int initial=Math.min(card.intrinsicArmor,units);
        card.intrinsicArmor-=initial;int remaining=units-initial;
        for(var grant:state.modifiers.values().stream().filter(m->m.target()==target&&m.property().equals(Property.ARMOR))
                .sorted(Comparator.comparingLong(Modifier::order).thenComparingLong(Modifier::sequence)).toList()) {
            if(remaining==0)break;
            int amount=(Integer)grant.value(), used=Math.min(amount,remaining);
            if(used>0)state.modifiers.put(grant.sequence(),new Modifier(grant.sequence(),grant.order(),grant.source(),grant.target(),grant.property(),grant.operation(),amount-used,
                    grant.expiry(),grant.key(),grant.onBoard(),grant.retainOnReturn(),grant.sourceZones(),grant.sourceForm(),grant.sourceController(),grant.provider()));
            remaining-=used;if(remaining==0)break;
        }
        if(remaining!=0)throw new IllegalStateException("Armor grant ledger mismatch");
        requireCard(target).armor=Math.subtractExact(requireCard(target).armor,units);
    }
    private Expiry expiry(Term term,long target){
        if(term.kind()!=Duration.CONTROLLER_TURN_END)return expiry(term);
        var boundary=new Boundary(requireCard(target).controller,Edge.TURN_END);
        return new Expiry(boundary,Math.incrementExact(state.boundaries.getOrDefault(boundary,0L)),true);
    }
    Expiry expiry(Term term) {
        if(term.kind()==Duration.CONTROLLER_TURN_END)throw new IllegalArgumentException("Controller-turn-end duration needs a target card");
        if (term.kind() == Duration.TURN_END) {
            if (state.modifierExpiryTurn >= state.turn) return null;
            var boundary = new Boundary(state.active, Edge.TURN_END);
            return new Expiry(boundary, Math.incrementExact(state.boundaries.getOrDefault(boundary, 0L)));
        }
        if (term.kind() == Duration.BOUNDARY) {
            if (!state.players.containsKey(term.participant())) throw new IllegalArgumentException("Unknown duration participant");
            var boundary = new Boundary(term.participant(), term.edge());
            return new Expiry(boundary, Math.addExact(state.boundaries.getOrDefault(boundary, 0L), term.count()));
        }
        return null;
    }
    ModifierResult provide(long source, long form, UUID actor, String program, Map<String,Object> parameters, Access access, Term term) {
        work.step(); var origin = requireCard(source);
        if (!content.programs().containsKey(program)) throw new IllegalArgumentException("Unknown modifier program: " + program);
        if (state.providers.size() >= 256) throw new IllegalStateException("Continuous provider limit exceeded");
        parameters.keySet().forEach(CardDefinition::requireId);
        if (state.providers.values().stream().mapToInt(p -> ProgramData.weight(p.parameters())).sum() + ProgramData.weight(parameters) > 65536)
            throw new IllegalStateException("Continuous provider data budget exceeded");
        var expiry = expiry(term);
        if (term.kind() == Duration.TURN_END && expiry == null) return new ModifierResult(Outcome.SKIPPED, 0);
        Set<Battle.Zone> zones = term.kind() == Duration.SOURCE ? term.sourceZones() : Set.of();
        if (!zones.isEmpty() && (origin.form != form || !origin.controller.equals(actor) || !active(origin,zones))) return new ModifierResult(Outcome.SKIPPED,0);
        long id = next();
        state.providers.put(id,new Provider(id,source,form,actor,program,parameters,Objects.requireNonNull(access),expiry,zones));
        return new ModifierResult(Outcome.APPLIED,id);
    }
    boolean canGuard(long id, long target, long author, boolean bound) {
        var grant = state.modifiers.get(id);
        if (grant != null) return grant.target() == target || !bound && grant.source() == author;
        var capacity=state.resourceModifiers.get(id);
        if(capacity!=null)return bound?capacity.source()==target:capacity.source()==author;
        var provider = state.providers.get(id);
        return provider != null && !bound && provider.source() == author;
    }
    boolean remove(long id) {
        work.step(); if (state.providers.remove(id) != null) return true;
        var modifier = state.modifiers.get(id);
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
            if (modifier.provider() != 0) info.put("provider",new ProgramData.Reference(battle,ProgramData.Kind.MODIFIER,Long.toString(modifier.provider())));
            info.put("property", modifier.property().key()); info.put("operation", modifier.operation().name().toLowerCase(Locale.ROOT)); info.put("value", modifier.value());
            info.put("provided", !modifier.sourceZones().isEmpty()); info.put("continuous", modifier.key() != null); info.put("retain_on_return", modifier.retainOnReturn());
            if (modifier.expiry() != null) {
                var expiry=modifier.expiry();var boundary=expiry.followsController()?new Boundary(requireCard(target).controller,Edge.TURN_END):expiry.boundary();
                info.put("edge", boundary.edge().name().toLowerCase(Locale.ROOT));
                info.put("follows_controller",expiry.followsController());
                info.put("participant", new ProgramData.Reference(battle, ProgramData.Kind.PARTICIPANT, boundary.participant().toString()));
                info.put("remaining", expiry.followsController()?1:Math.toIntExact(expiry.occurrence() - state.boundaries.getOrDefault(boundary, 0L)));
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
            work.step(); var expiry=modifier.expiry();return expiry!=null&&(expiry.followsController()?edge==Edge.TURN_END&&requireCard(modifier.target()).controller.equals(state.active):expiry.boundary().equals(boundary)&&expiry.occurrence()<=occurrence);
        });
        state.providers.values().removeIf(provider -> {
            work.step(); return provider.expiry() != null && provider.expiry().boundary().equals(boundary) && provider.expiry().occurrence() <= occurrence;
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
        if (card.zone == Battle.Zone.VOID || !card.modifiersAllowed) return false;
        if(property.equals(Property.ARMOR))return card.type()==CardDefinition.Type.HERO||card.type()==CardDefinition.Type.CREATURE;
        if(property.equals(Property.ATTACK))return card.type()==CardDefinition.Type.CREATURE||card.type()==CardDefinition.Type.ITEM;
        if(property.equals(Property.DURABILITY))return card.type()==CardDefinition.Type.ITEM;
        if(property.equals(Property.MINIMUM_HEALTH))return card.alive()&&(card.type()==CardDefinition.Type.HERO||card.type()==CardDefinition.Type.STRUCTURE||card.type()==CardDefinition.Type.CREATURE);
        if(property.equals(Property.MAXIMUM_HEALTH))return card.type()==CardDefinition.Type.HERO||card.type()==CardDefinition.Type.CREATURE||card.type()==CardDefinition.Type.STRUCTURE;
        if (property.equals(Property.RETALIATION_ALLOWED) || property.equals(Property.RECEIVES_RETALIATION) || property.equals(Property.ATTACK_COUNT) || property.equals(Property.MAXIMUM_HEALTH) || property.equals(Property.ATTACK_ALLOWED) || property.equals(Property.ENTRY_ATTACK_ALLOWED) || property.equals(Property.TARGET_PRIORITY))
            return card.type() == CardDefinition.Type.HERO || card.type() == CardDefinition.Type.CREATURE;
        return true;
    }
    private boolean bool(Property property) {
        return property.tag() || property.equals(Property.SACRIFICE_ALLOWED) || property.equals(Property.RETALIATION_ALLOWED) || property.equals(Property.RECEIVES_RETALIATION) || property.equals(Property.CLEANUP_ALLOWED) || property.equals(Property.ATTACK_ALLOWED) || property.equals(Property.ENTRY_ATTACK_ALLOWED)
                || property.custom() && fields.get(property.name()).type() == ProgramData.Type.BOOLEAN;
    }
    private Object check(Property property, Operation operation, Object value) {
        Objects.requireNonNull(operation);
        if(property.equals(Property.ARMOR) && (operation!=Operation.ADD || !(value instanceof Integer amount) || amount<0))
            throw new IllegalArgumentException("Armor requires a nonnegative ADD grant");
        if (operation == Operation.DIVIDE_CEILING) {
            if (!property.equals(Property.COST) || !(value instanceof Integer divisor) || divisor < 1)
                throw new IllegalArgumentException("DIVIDE_CEILING needs cost and a positive integer divisor");
            return value;
        }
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
        if(!BattleEquipment.active(card))return false;
        return switch (card.type()) { case HERO, CREATURE, STRUCTURE, ITEM -> card.alive(); case SPELL -> true; };
    }
    private boolean linked(Modifier modifier) {
        if (modifier.sourceZones().isEmpty()) return true;
        Card source = state.cards.get(modifier.source());
        return source != null && source.form == modifier.sourceForm() && source.controller.equals(modifier.sourceController()) && active(source, modifier.sourceZones());
    }
    private boolean linked(Provider provider) {
        if (provider.sourceZones().isEmpty()) return true;
        var source = state.cards.get(provider.source());
        return source != null && source.form == provider.form() && source.controller.equals(provider.actor()) && active(source,provider.sourceZones());
    }
    private boolean reconcile() {
        state.providers.values().removeIf(provider -> { work.step(); return !linked(provider); });
        state.modifiers.values().removeIf(modifier -> {
            work.step(); var target = state.cards.get(modifier.target());
            return target.zone == Battle.Zone.VOID && target.pendingDeath == 0 || modifier.key() == null && !linked(modifier);
        });
        Map<Key, Modifier> previous = new HashMap<>();
        for (var modifier : state.modifiers.values()) if (modifier.key() != null)
            previous.put(new Key(modifier.source(),modifier.provider(),modifier.target(),modifier.property(),modifier.key()),modifier);
        var available = Set.of(Battle.Zone.PLAY_AREA,Battle.Zone.HAND,Battle.Zone.DRAW);
        List<Provider> providers = new ArrayList<>(state.providers.values());
        for (var source : state.cards.values()) {
            if (!source.effectsEnabled || !active(source,available)) source.continuousSince = 0;
            else if (source.definition.programs().containsKey(CardDefinition.Hook.CONTINUOUS)) {
                if (source.continuousSince == 0) source.continuousSince = next();
                providers.add(new Provider(0,source.id,source.form,source.controller,source.definition.programs().get(CardDefinition.Hook.CONTINUOUS),
                        source.definition.data(),source.definition.continuousAccess(),null,Set.of()));
            }
        }
        providers.sort(Comparator.comparingLong(provider -> provider.id() == 0 ? state.cards.get(provider.source()).continuousSince : provider.id()));
        Map<Key, Modifier> expected = new LinkedHashMap<>();
        for (var provider : providers) collect(provider,available,previous,expected);
        if (previous.equals(expected)) return false;
        state.modifiers.values().removeIf(modifier -> modifier.key() != null);
        expected.values().forEach(this::put);
        return true;
    }
    private void collect(Provider provider, Set<Battle.Zone> available, Map<Key,Modifier> previous, Map<Key,Modifier> expected) {
        work.step(); var source = requireCard(provider.source());
        if (!source.effectsEnabled && (provider.id() == 0 || !provider.sourceZones().isEmpty())) return;
        var player = state.players.get(provider.actor());
        boolean intrinsic = provider.id() == 0;
        var program = content.programs().get(provider.program());
        var context = new Context(battle,provider.actor(),state.active,player.hero,source.id,null,null,"CONTINUOUS",player.resources(),
                Battle.ruleCards(state,provider.actor(),provider.access()),null,null,null,provider.parameters(),state.turn,state.rulesStage(),
                state.players.keySet().stream().filter(id -> !id.equals(provider.actor())).findFirst().orElseThrow(),Battle.attributes(state,provider.actor(),provider.access()),
                state.programs.read(source.id,provider.form(),program,runtime,work),player.attributes);
        try {
            var cacheKey = new ProviderKey(source.id,provider.id());
            var cached = continuousResults.get(cacheKey);
            if (cached == null || !cached.program().equals(program) || !cached.context().equals(context)) {
                cached = new ContinuousResult(program,context,runtime.continuous(program,context,work,intrinsic));
                continuousResults.put(cacheKey,cached);
            }
            int layers = intrinsic && source.type() == CardDefinition.Type.STRUCTURE ? source.buildingLevel : 1;
            for (int layer=1; layer<=layers; layer++) for (var effect : cached.effects()) {
                work.step(); var target = requireCard(effect.target());
                if(effect.property().equals(Property.ARMOR))throw new IllegalArgumentException("Armor is a consumable grant, not a continuous modifier");
                if (intrinsic && (effect.sourceZones().isEmpty() || !available.containsAll(effect.sourceZones())))
                    throw new IllegalArgumentException("Continuous source zones must be play_area/hand/draw");
                if (intrinsic && !active(source,effect.sourceZones()) || !eligible(target,effect.property())) continue;
                if (effect.key() == null || effect.key().isBlank() || effect.key().length() > 128) throw new IllegalArgumentException("Invalid continuous key");
                String contribution = intrinsic && source.type() == CardDefinition.Type.STRUCTURE ? effect.key()+"/level/"+layer : effect.key();
                var key = new Key(source.id,provider.id(),target.id,effect.property(),contribution); var old = previous.get(key);
                long identity = old == null ? next() : old.sequence();
                var modifier = new Modifier(identity,old == null ? (intrinsic ? identity : provider.id()) : old.order(),source.id,target.id,effect.property(),effect.operation(),
                        check(effect.property(),effect.operation(),effect.value()),provider.expiry(),contribution,target.zone == Battle.Zone.PLAY_AREA,false,
                        intrinsic ? effect.sourceZones() : provider.sourceZones(),provider.form(),provider.actor(),provider.id());
                if (expected.put(key,modifier) != null) throw new IllegalArgumentException("Duplicate continuous key/target/property");
            }
        } catch (RuntimeException failure) { throw new IllegalStateException("Continuous source="+source.id+" provider="+provider.id()+" program="+provider.program()+": "+failure.getMessage(),failure); }
    }
    static Map<String, Object> values(Card card) {
        Map<String, Object> values = new LinkedHashMap<>(card.properties);
        values.put("effects_enabled",card.effectsEnabled);values.put("modifiers_allowed",card.modifiersAllowed);
        values.put("armor",card.armor);values.put("level",card.buildingLevel);values.put("minimum_health",card.minimumHealth);
        values.put("attack",card.attack);values.put("durability",card.durability);values.put("maximum_durability",card.maximumDurability); values.put("maximum_health", card.maximumHealth); values.put("health", card.health);
        values.put("attack_count", card.attackCount); values.put("cleanup_allowed", card.cleanupAllowed); values.put("sacrifice_allowed",card.sacrificeAllowed);
        values.put("cost", card.cost); values.put("target_priority", card.targetPriority);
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
                calculated.putAll(Map.of("maximum_health", Math.addExact(card.initial.maximumHealth(card.definition),card.buildingHealthBonus), "cost", card.initial.cost(card.definition),
                        "target_priority", 0, "attack_allowed", true, "entry_attack_allowed", card.effectsEnabled&&card.definition.tags().contains(CardDefinition.VIGOR_TAG)));
                calculated.put("attack",card.initial.attack(card.definition));calculated.put("durability",card.initial.durability(card.definition));
                calculated.put("armor",card.intrinsicArmor);calculated.put("minimum_health",0);calculated.put("attack_count", 1); calculated.put("cleanup_allowed", card.definition.cleanup());calculated.put("sacrifice_allowed",card.definition.sacrificeAllowed());
                card.definition.tags().forEach(tag -> calculated.put("tag/"+tag,true));calculated.put("receives_retaliation",true);calculated.put("retaliation_allowed",card.type()==CardDefinition.Type.CREATURE); calculated.put("departure", card.definition.departure().name().toLowerCase(Locale.ROOT));
                Set<String> grants = new HashSet<>(), denials = new HashSet<>();
                for (var modifier : ordered.getOrDefault(card.id, List.of())) {
                    work.step(); String key = modifier.property().key();
                    if (modifier.operation() == Operation.DIVIDE_CEILING) continue;
                    if (modifier.operation() == Operation.GRANT) grants.add(key);
                    else if (modifier.operation() == Operation.DENY) denials.add(key);
                    else {
                        Object base = calculated.get(key);
                        Object value = modifier.operation() == Operation.SET ? modifier.value() : Math.addExact(base == null ? 0 : (Integer) base, (Integer) modifier.value());
                        if (key.equals("cost") || key.equals("target_priority") || key.equals("attack_count")) value = Math.max(0, (Integer) value);
                        calculated.put(key, value);
                    }
                }
                // Divisors apply to the final discounted price, regardless of modifier creation order.
                for (var modifier : ordered.getOrDefault(card.id, List.of())) {
                    work.step(); if (modifier.operation() != Operation.DIVIDE_CEILING) continue;
                    int price = (Integer) calculated.get("cost"), divisor = (Integer) modifier.value();
                    calculated.put("cost", price / divisor + (price % divisor == 0 ? 0 : 1));
                }
                for (String key : grants) calculated.put(key, true);
                for (String key : denials) calculated.put(key, false);
                Map<String, Object> old = values(card), baseline = before.get(card.id);
                card.armor=(Integer)calculated.remove("armor");
                card.minimumHealth=Math.max(0,(Integer)calculated.remove("minimum_health"));
                card.attack=Math.max(0,(Integer)calculated.remove("attack"));
                card.maximumDurability=Math.max(0,(Integer)calculated.remove("durability"));
                int oldMaximum=(Integer)baseline.get("maximum_durability"),oldDurability=(Integer)baseline.get("durability");
                card.durability=card.maximumDurability>oldMaximum&&oldDurability>0?Math.addExact(oldDurability,card.maximumDurability-oldMaximum):Math.min(oldDurability,card.maximumDurability);
                card.maximumHealth = Math.max(card.minimumHealth, Math.max(0, (Integer) calculated.remove("maximum_health")));
                card.cost = (Integer) calculated.remove("cost"); card.targetPriority = (Integer) calculated.remove("target_priority");
                Set<String> tags=new HashSet<>();
                calculated.entrySet().removeIf(entry -> {
                    if(!entry.getKey().startsWith("tag/"))return false;
                    if(Boolean.TRUE.equals(entry.getValue()))tags.add(entry.getKey().substring(4));return true;
                });
                if(tags.size()>64)throw new IllegalStateException("Card tag count exceeded");
                card.tags=Set.copyOf(tags);card.receivesRetaliation=(Boolean)calculated.remove("receives_retaliation");card.retaliationAllowed=(Boolean)calculated.remove("retaliation_allowed");
                card.departure = CardDefinition.Departure.valueOf(((String) calculated.remove("departure")).toUpperCase(Locale.ROOT));
                card.attackCount = Math.clamp((Integer) calculated.remove("attack_count"), 0, 64); card.cleanupAllowed = (Boolean) calculated.remove("cleanup_allowed");
                card.attackAllowed = (Boolean) calculated.remove("attack_allowed"); card.entryAttackAllowed = (Boolean) calculated.remove("entry_attack_allowed");card.sacrificeAllowed=(Boolean)calculated.remove("sacrifice_allowed");
                if (calculated.size() > 64) throw new IllegalStateException("Card property count exceeded"); card.properties = ProgramData.record(calculated);
                int maximum = (Integer) baseline.get("maximum_health"), health = (Integer) baseline.get("health");
                card.health = card.maximumHealth > maximum && health > 0 ? Math.addExact(health, card.maximumHealth - maximum) : Math.min(health, card.maximumHealth);
                if(lethal.contains(card.id))card.kill();
                if(card.minimumHealth>0&&card.zone==Battle.Zone.PLAY_AREA)card.health=Math.max(card.minimumHealth,card.health);
                if (lethal(card)) lethal.add(card.id);
                numbersChanged |= !old.equals(values(card));
            }
            if (!descriptorsChanged && !numbersChanged) { stable = true; break; }
        }
        if (!stable) throw new IllegalStateException("Property reconciliation did not converge in 32 passes; sources=" + state.cards.values().stream()
                .filter(card -> card.continuousSince != 0).map(card -> card.id + ":" + card.definition.programs().get(CardDefinition.Hook.CONTINUOUS)).toList());
        for (var card : state.cards.values()) if (!before.get(card.id).equals(values(card))) changed.accept(card, before.get(card.id));
    }
    private static boolean lethal(Card card) { return card.zone == Battle.Zone.PLAY_AREA && card.type()!=CardDefinition.Type.SPELL && !card.alive(); }
    void resetSource(long source) { resetSource(source, true); }
    void resetSource(long source, boolean endLinks) {
        state.modifiers.values().removeIf(modifier -> modifier.source() == source && (modifier.key() != null && modifier.provider() == 0 || endLinks && !modifier.sourceZones().isEmpty()));
        state.cards.get(source).continuousSince = 0;
    }
    void returned(long target) {
        resetSource(target); state.modifiers.values().removeIf(modifier -> modifier.target() == target && (modifier.key() != null || modifier.onBoard() && !modifier.retainOnReturn()));
    }
    void clearTarget(long target) {
        requireCard(target);
        state.modifiers.values().removeIf(modifier -> { work.step(); return modifier.target() == target; });
    }
    void transformed(long target) { resetSource(target); state.modifiers.values().removeIf(modifier -> modifier.target() == target); }
    Map<Long, Long> copyTo(long source, long target, boolean board) {
        Map<Long, Long> ids = new LinkedHashMap<>();
        for (var old : List.copyOf(state.modifiers.values())) {
            work.step(); if (old.target() != source || old.key() != null) continue;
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
