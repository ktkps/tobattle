package com.ktkps.tobattle.scripting;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.EffectRuntime;
import com.ktkps.tobattle.core.ProgramData;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HashSet;
import org.luaj.vm2.*;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.VarArgFunction;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Capability-restricted interpreter. LuaJ allocations are not protected by a hard heap quota. */
public final class LuaEffectRuntime implements EffectRuntime {

    public void validate(BattleContent.Program program) {
        Globals compiler = new Globals(); LuaC.install(compiler);
        compiler.load(new StringReader(program.source()), program.id(), compiler);
        schema(program, new Work());
    }
    public void validate(BattleContent content) {
        List<String> errors = new ArrayList<>();
        for (var program : content.programs().values().stream().sorted(java.util.Comparator.comparing(BattleContent.Program::id)).toList()) {
            try { validate(program); validateDependencies(program, content); }
            catch (RuntimeException failure) { diagnostic(errors, program.id() + ": " + failure.getMessage()); }
        }
        for (var card : content.cards().values()) {
            card.listeners().forEach((event, listener) -> {
                try { validateSubscription(content.programs().get(listener.program()), listener.subscription(event), new Work()); }
                catch (RuntimeException failure) { diagnostic(errors, card.id() + " listener=" + event + ": " + failure.getMessage()); }
            });
            Set<String> programs = new HashSet<>(card.programs().values()); card.listeners().values().forEach(listener -> programs.add(listener.program()));
            for (String resource : programs) {
                Globals globals = sandbox(new Work(), new UUID(0, 0));
                try {
                    var program = content.programs().get(resource);
                    LuaValue module = globals.load(new StringReader(program.source()), program.id(), globals).call();
                    parameters(module, card.data());
                } catch (RuntimeException failure) {
                    diagnostic(errors, card.id() + " program=" + resource + ": " + failure.getMessage());
                } finally { clear(globals); }
            }
        }
        if (!errors.isEmpty()) throw new IllegalArgumentException("Content validation (first " + errors.size() + " errors):\n" + String.join("\n", errors));
    }
    private static void diagnostic(List<String> errors, String message) {
        if (errors.size() < 64) errors.add(message.length() <= 1024 ? message : message.substring(0, 1024));
    }
    private static void metadata(LuaValue module) {
        if (!module.istable()) return;
        fields(module.checktable(), "run", "state", "parameters", "handlers", "conditions", "api_version", "requires", "continuous_zones");
        continuousZones(module);
        if (!module.get("api_version").isnil() && integer(module.get("api_version")) != API_VERSION)
            throw new LuaError("Unsupported author API version");
        if (!module.get("requires").isnil()) fields(module.get("requires").checktable(), "programs", "definitions");
    }
    private static Set<Battle.Zone> continuousZones(LuaValue module){
        var declared=zones(module.istable()?module.get("continuous_zones"):LuaValue.NIL,
                Set.of(Battle.Zone.PLAY_AREA,Battle.Zone.HAND,Battle.Zone.DRAW));
        if(!Set.of(Battle.Zone.PLAY_AREA,Battle.Zone.HAND,Battle.Zone.DRAW).containsAll(declared))
            throw new LuaError("continuous_zones must be play_area/hand/draw");
        return declared;
    }
    private static void validateDependencies(BattleContent.Program program, BattleContent content) {
        var globals = sandbox(new Work(), new UUID(0, 0));
        try {
            var module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            metadata(module);
            if (!module.istable() || module.get("requires").isnil()) return;
            for (String kind : List.of("programs", "definitions")) {
                var values = module.get("requires").get(kind);
                if (values.isnil()) continue;
                var list = values.checktable(); int size = denseLength(list);
                if (size > 256) throw new LuaError("Dependency declaration limit exceeded");
                for (int i = 1; i <= size; i++) {
                    String id = list.get(i).checkjstring(); com.ktkps.tobattle.core.CardDefinition.requireId(id);
                    if (kind.equals("definitions")) content.card(id);
                    else if (!content.programs().containsKey(id)) throw new LuaError("Missing required program: " + id);
                }
            }
        } finally { clear(globals); }
    }
    private static Globals sandbox(Work work, UUID battle) {
        Globals globals = new Globals();
        globals.load(new BaseLib()); globals.load(new PackageLib()); globals.load(new org.luaj.vm2.lib.MathLib()); globals.load(new Budget(work));
        globals.finder = null; LuaC.install(globals);
        LuaTable allowed = new LuaTable();
        LuaTable math = new LuaTable();
        for (String name : List.of("floor", "ceil", "min", "max", "abs")) math.set(name, globals.get("math").get(name));
        allowed.set("math", math);
        for (String name : new String[]{"assert", "error", "ipairs", "select", "tonumber", "type"}) allowed.set(name, globals.get(name));
        for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        for (LuaValue key : allowed.keys()) globals.set(key, allowed.get(key));
        LuaTable refs = new LuaTable();
        refs.set("same", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                return LuaValue.valueOf(typedReference(args.arg(1), battle).equals(typedReference(args.arg(2), battle)));
            }
        });
        globals.set("refs", refs);
        return globals;
    }
    @Override public boolean playable(BattleContent.Program program, Context context, Work work) {
        Globals globals = sandbox(work, context.battle());
        try {
            var module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            var result = entryFunction(module).call(input(module, context));
            if (!result.isboolean()) throw new LuaError("Play check must return boolean");
            return result.toboolean();
        } catch (RuntimeException failure) { throw new IllegalStateException(program.id() + ": play check: " + failure.getMessage(), failure); }
        finally { clear(globals); }
    }
    @Override public Choice targets(BattleContent.Program program, Context context, Work work) {
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            LuaTable result = entryFunction(entry).call(input(entry, context)).checktable();
            if (!result.get("options").isnil()) return choice(result, context, true);
            int length = denseLength(result); List<ProgramData.Reference> targets = new ArrayList<>(length);
            for (int index = 1; index <= length; index++) { work.step(); targets.add(typedReference(result.get(index), context.battle())); }
            return new Choice(context.actor(), "Выберите цель", targets, 1, 1, false, true, false, 0);
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally { for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL); }
    }
    private static Choice choice(LuaTable payload, Context context, boolean preplay) {
        fields(payload, "options", "minimum", "maximum", "ordered", "cancelable", "reveal", "prompt", "participant", "timeout_ticks");
        var options = payload.get("options").checktable(); int size = denseLength(options);
        if (size > 256) throw new LuaError("Choice option limit exceeded");
        List<ProgramData.Reference> refs = new ArrayList<>();
        for (int i = 1; i <= size; i++) refs.add(typedReference(options.get(i), context.battle()));
        if (preplay && refs.stream().anyMatch(ref -> ref.kind() != ProgramData.Kind.CARD)) throw new LuaError("Pre-play targets need card references; use choose for definition options");
        return new Choice(participant(payload, context), payload.get("prompt").isnil() ? "Выберите" : text(payload, "prompt"), refs,
                payload.get("minimum").isnil() ? 1 : integer(payload.get("minimum")), payload.get("maximum").isnil() ? 1 : integer(payload.get("maximum")),
                optionalBoolean(payload, "ordered"), payload.get("cancelable").isnil() ? preplay : payload.get("cancelable").checkboolean(),
                optionalBoolean(payload, "reveal"), payload.get("timeout_ticks").isnil() ? 0 : integer(payload.get("timeout_ticks")));
    }
    @Override public List<Continuous> continuous(BattleContent.Program program, Context context, Work work, boolean sourceBound) {
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            var active=continuousZones(entry);
            if(sourceBound && context.objects().stream().noneMatch(card -> card.id()==context.source() && active.contains(card.zone())))return List.of();
            LuaTable result = entryFunction(entry).call(input(entry, context)).checktable();
            int length = denseLength(result);
            List<Continuous> modifiers = new ArrayList<>(length);
            for (int index = 1; index <= length; index++) {
                work.step(); LuaTable effect = result.get(index).checktable();
                fields(effect, "key", "target", "property", "operation", "value", "source_zones");
                if (!sourceBound && !effect.get("source_zones").isnil()) throw new LuaError("Provided modifier lifetime belongs to its provider, not individual contributions");
                modifiers.add(new Continuous(text(effect, "key"), reference(effect.get("target"), context.battle()),
                        Property.parse(text(effect, "property")), change(effect), effectValue(effect, context.battle()), zones(effect.get("source_zones"), Set.of(Battle.Zone.PLAY_AREA))));
            }
            return List.copyOf(modifiers);
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally { for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL); }
    }
    private static LuaValue entryFunction(LuaValue module) {
        return module.istable() ? module.get("run").checkfunction() : module.checkfunction();
    }
    @Override public ProgramData.Schema schema(BattleContent.Program program, Work work) {
        Globals globals = sandbox(work, new UUID(0, 0));
        try {
            LuaValue module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            entryFunction(module);
            metadata(module);
            declaration(module, "parameters").fields().keySet().forEach(com.ktkps.tobattle.core.CardDefinition::requireId);
            if (module.istable()) for (String section : List.of("handlers", "conditions")) {
                var declarations = module.get(section);
                if (!declarations.isnil()) for (var name : declarations.checktable().keys()) {
                    if (name.type() != LuaValue.TSTRING) throw new LuaError("Expected named " + section);
                    declarations.get(name).checkfunction();
                }
            }
            return declaration(module, "state");
        } catch (RuntimeException failure) { throw new IllegalStateException(program.id() + ": schema: " + failure.getMessage(), failure); }
        finally { clear(globals); }
    }
    private static ProgramData.Schema declaration(LuaValue module, String name) {
        Map<String, ProgramData.Field> fields = new LinkedHashMap<>();
        if (module.istable()) {
                LuaValue declaration = module.get(name);
                if (!declaration.isnil()) for (LuaValue key : declaration.checktable().keys()) {
                    if (key.type() != LuaValue.TSTRING) throw new LuaError("State field needs a name");
                    LuaTable field = declaration.get(key).checktable(); fields(field, "type", "default", "optional", "retain_on_return");
                    boolean optional = !field.get("optional").isnil() && field.get("optional").checkboolean();
                    fields.put(key.tojstring(), new ProgramData.Field(
                            ProgramData.Type.valueOf(text(field, "type").toUpperCase(Locale.ROOT)),
                            field.get("default").isnil() ? null : data(field.get("default"), new UUID(0, 0)), optional, optionalBoolean(field, "retain_on_return")));
                }
        }
        return new ProgramData.Schema(fields);
    }
    private static Map<String, Object> parameters(LuaValue module, Map<String, Object> data) {
        var schema = declaration(module, "parameters");
        schema.fields().keySet().forEach(com.ktkps.tobattle.core.CardDefinition::requireId);
        Map<String, Object> selected = new LinkedHashMap<>();
        for (String name : schema.fields().keySet()) if (data.containsKey(name)) selected.put(name, data.get(name));
        Map<String, Object> values = new LinkedHashMap<>(data);
        values.putAll(schema.update(schema.initial(), selected, List.of()));
        return ProgramData.record(values);
    }
    @Override public void validateSubscription(BattleContent.Program program, Subscription subscription, Work work) {
        Globals globals = sandbox(work, new UUID(0, 0));
        try {
            LuaValue module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            handler(module, subscription.handler());
            for (String condition : List.of(subscription.condition(), subscription.active())) if (!condition.isEmpty()) module.get("conditions").get(condition).checkfunction();
        } catch (RuntimeException failure) { throw new IllegalArgumentException(program.id() + ": subscription: " + failure.getMessage(), failure); }
        finally { clear(globals); }
    }
    private static LuaValue handler(LuaValue module, String name) {
        return name.equals("run") ? entryFunction(module) : module.get("handlers").get(name).checkfunction();
    }
    @Override public boolean condition(BattleContent.Program program, String name, Context context, Work work) {
        if (name.isEmpty()) return true;
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            LuaValue result = module.get("conditions").get(name).checkfunction().call(input(module, context));
            if (!result.isboolean()) throw new LuaError("Condition must return a boolean");
            return result.toboolean();
        } catch (RuntimeException failure) { throw new IllegalStateException(program.id() + " condition=" + name + ": " + failure.getMessage(), failure); }
        finally { clear(globals); }
    }
    @Override public Transform transform(BattleContent.Program program, Subscription subscription, Context context, Intent intent, Work work) {
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue module = globals.load(new StringReader(program.source()), program.id(), globals).call();
            var input = input(module, context); input.set("intent", intent(context.battle(), intent));
            for (String name : List.of(subscription.active(), subscription.condition())) if (!name.isEmpty()) {
                var allowed = module.get("conditions").get(name).checkfunction().call(input);
                if (!allowed.isboolean()) throw new LuaError("Intent condition must return boolean");
                if (!allowed.toboolean()) return new Transform(false, null, null, null, false, Map.of(), List.of(), Map.of(),0);
            }
            var result = handler(module, subscription.handler()).call(input).checktable();
            fields(result, "applies", "kind", "target", "amount", "stop", "reserve", "data", "absorbed");
            if (!result.get("applies").isnil() && !result.get("applies").checkboolean()) {
                fields(result, "applies"); return new Transform(false, null, null, null, false, Map.of(), List.of(), Map.of(),0);
            }
            Map<String, Object> patch = Map.of(); List<String> clear = new ArrayList<>();
            if (!result.get("reserve").isnil()) {
                var reserve = result.get("reserve").checktable(); fields(reserve, "set", "clear");
                if (!reserve.get("set").isnil()) {
                    Object values = data(reserve.get("set"), context.battle());
                    if (!(values instanceof Map<?, ?>)) throw new LuaError("Reservation set must be a record");
                    @SuppressWarnings("unchecked") var record = (Map<String, Object>) values; patch = record;
                }
                if (!reserve.get("clear").isnil()) {
                    var names = reserve.get("clear").checktable(); int length = denseLength(names);
                    for (int i = 1; i <= length; i++) clear.add(names.get(i).checkjstring());
                }
            }
            return new Transform(true, result.get("kind").isnil() ? null : text(result, "kind"),
                    result.get("target").isnil() ? null : reference(result.get("target"), context.battle()),
                    result.get("amount").isnil() ? null : integer(result.get("amount")), optionalBoolean(result, "stop"), patch, clear, record(result.get("data"), context.battle()),result.get("absorbed").isnil()?0:integer(result.get("absorbed")));
        } finally { clear(globals); }
    }
    private static LuaTable intent(UUID battle, Intent intent) {
        var result = new LuaTable(); result.set("ref", value(new ProgramData.Reference(battle, ProgramData.Kind.INTENT, Long.toString(intent.id()))));
        result.set("root", value(new ProgramData.Reference(battle, ProgramData.Kind.ROOT, Long.toString(intent.root()))));
        result.set("action", value(new ProgramData.Reference(battle, ProgramData.Kind.ACTION, Long.toString(intent.action()))));
        if (intent.execution() != 0) result.set("execution", value(new ProgramData.Reference(battle, ProgramData.Kind.EXECUTION, Long.toString(intent.execution()))));
        result.set("actor", value(new ProgramData.Reference(battle, ProgramData.Kind.PARTICIPANT, intent.actor().toString())));
        if (intent.source() != 0) result.set("source", ref(battle, intent.source()));
        result.set("kind", intent.kind()); result.set("amount", intent.amount()); if (intent.target() != 0) result.set("target", ref(battle, intent.target()));
        var original = new LuaTable(); original.set("data", value(intent.originalData())); original.set("kind", intent.originalKind()); original.set("amount", intent.originalAmount());
        if (intent.originalTarget() != 0) original.set("target", ref(battle, intent.originalTarget())); result.set("original", original);
        result.set("data", value(intent.data()));
        var applied = new LuaTable(); int index = 0;
        for (long id : intent.applied()) applied.set(++index, value(new ProgramData.Reference(battle, ProgramData.Kind.REGISTRATION, Long.toString(id))));
        result.set("applied", applied); return result;
    }
    @Override public Fiber start(BattleContent.Program program, Context context, Work work) { return new LuaFiber(program, context, work); }
    private static void clear(Globals globals) { for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL); }
    private static final class LuaFiber implements Fiber {
        private final BattleContent.Program program;
        private final Context context;
        private final Work work;
        private final Globals globals;
        private LuaValue step, continuation;
        private LuaTable receipt;
        private Map<String, Object> parameters;
        private int requests;
        private boolean closed, waiting;
        LuaFiber(BattleContent.Program program, Context context, Work work) {
            this.program = program; this.context = context; this.work = work;
            globals = sandbox(work, context.battle());
            LuaTable api = new LuaTable();
            api.set("perform", new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) {
                    LuaTable request = new LuaTable(); request.set("kind", "action");
                    request.set("operation", args.checkjstring(1)); request.set("payload", args.checktable(2));
                    request.set("next", args.checkfunction(3)); return request;
                }
            });
            api.set("await", new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) {
                    LuaTable request = new LuaTable(); request.set("kind", "await");
                    request.set("reason", args.checkjstring(1)); request.set("next", args.checkfunction(2)); return request;
                }
            });
            api.set("finish", new VarArgFunction() {
                @Override public Varargs invoke(Varargs args) {
                    LuaTable result = new LuaTable(); result.set("kind", "done"); result.set("result", args.arg(1)); return result;
                }
            });
            globals.set("api", api);
        }
        @Override public Step advance(Host host) {
            if (closed || waiting) throw new IllegalStateException("Inactive Lua continuation");
            try {
                work.step();
                if (step == null && continuation == null) {
                    LuaValue api = globals.get("api"); globals.set("api", LuaValue.NIL);
                    LuaValue module;
                    try { module = globals.load(new StringReader(program.source()), program.id(), globals).call(); }
                    finally { globals.set("api", api); }
                    parameters = parameters(module, context.parameters());
                    LuaTable initial = input(context); initial.set("data", value(parameters));
                    step = handler(module, context.invocation().handler()).call(initial); return new More();
                }
                if (continuation != null) {
                    LuaValue next = continuation; LuaTable result = receipt;
                    continuation = null; receipt = null; step = next.call(result); return new More();
                }
                LuaTable request = step.checktable(); String kind = text(request, "kind");
                if (kind.equals("done")) return new Done(record(request.get("result"), context.battle()));
                if (++requests > 128) throw new LuaError("Excessive effect requests");
                continuation = request.get("next").checkfunction();
                if (kind.equals("await")) { waiting = true; return new Await(text(request, "reason")); }
                if (!kind.equals("action")) throw new LuaError("Invalid effect request");
                String operation = text(request, "operation"); LuaTable payload = request.get("payload").checktable();
                if (operation.equals("attack")) {
                    fields(payload, "attacker", "target", "mode");
                    String mode = optionalText(payload, "mode", "forced");
                    if (!mode.equals("forced") && !mode.equals("automatic")) throw new LuaError("Unknown attack mode");
                    host.attack(reference(payload.get("attacker"), context.battle()), payload.get("target").isnil() ? null : reference(payload.get("target"), context.battle()),
                            mode.equals("forced"), result -> receipt = value(result).checktable()); return new More();
                }
                if (operation.equals("invoke_sacrifice")) {
                    fields(payload, "participant");
                    host.invokeSacrifice(participant(payload, context), result -> receipt = value(result).checktable()); return new More();
                }
                if (operation.equals("call_program") || operation.equals("invoke_effect")) {
                    List<Long> targets = new ArrayList<>();
                    if (!payload.get("targets").isnil()) {
                        var values = payload.get("targets").checktable();
                        for (int i = 1; i <= denseLength(values); i++) targets.add(reference(values.get(i), context.battle()));
                    }
                    var parameters = record(payload.get("parameters"), context.battle());
                    if (operation.equals("call_program")) {
                        fields(payload, "program", "handler", "parameters", "targets");
                        host.callProgram(text(payload, "program"), optionalText(payload, "handler", "run"), parameters, targets, result -> receipt = value(result).checktable());
                    } else {
                        fields(payload, "source", "hook", "parameters", "targets");
                        host.invokeEffect(reference(payload.get("source"), context.battle()), com.ktkps.tobattle.core.CardDefinition.Hook.valueOf(text(payload, "hook").toUpperCase(Locale.ROOT)),
                                parameters, targets, result -> receipt = value(result).checktable());
                    }
                    return new More();
                }
                if (operation.equals("choose")) {
                    waiting = true; var choice = choice(payload, host.readContext(), false); return new Await(choice.prompt(), choice);
                }
                if (operation.equals("play_card")) {
                    fields(payload, "target", "from", "payment");
                    Set<Battle.Zone> from = new HashSet<>(); var zones = payload.get("from").checktable();
                    for (int i = 1; i <= denseLength(zones); i++) from.add(Battle.Zone.valueOf(zones.get(i).checkjstring().toUpperCase(Locale.ROOT)));
                    String payment = payload.get("payment").isnil() ? "normal" : text(payload, "payment");
                    if (!payment.equals("normal") && !payment.equals("free")) throw new LuaError("Unknown payment grant");
                    host.playCard(reference(payload.get("target"), context.battle()), from, payment.equals("free"), result -> {
                        receipt = new LuaTable(); receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
                        receipt.set("card", ref(context.battle(), result.card())); receipt.set("reason", result.reason());
                    });
                    return new More();
                }
                if (operation.equals("draw")) {
                    fields(payload, "count", "participant", "from", "target");
                    host.draw(integer(payload.get("count")), participant(payload, context), zone(payload, "from", "draw"),
                            payload.get("target").isnil() ? null : reference(payload.get("target"), context.battle()), result -> {
                        receipt = new LuaTable(); receipt.set("received", references(context.battle(), result.received()));
                        receipt.set("overflow", references(context.battle(), result.overflow())); receipt.set("status", "applied");
                    });
                    return new More();
                }
                receipt = perform(operation, payload, context, host, parameters);
                if (receipt.get("status").isnil()) receipt.set("status", "applied");
                return new More();
            } catch (RuntimeException failure) {
                throw new IllegalStateException(program.id() + " execution=" + context.invocation().execution() + " registration=" + context.invocation().registration()
                        + " request=" + requests + ": " + failure.getMessage(), failure);
            }
        }
        @Override public void resume(Map<String, Object> response) {
            if (closed || !waiting) throw new IllegalStateException("Continuation is not waiting");
            receipt = value(ProgramData.record(response)).checktable(); waiting = false;
        }
        @Override public void close() {
            if (closed) return;
            closed = true; step = null; continuation = null; receipt = null; clear(globals);
            parameters = null;
        }
    }
    private static LuaTable input(LuaValue module, Context context) {
        LuaTable input = input(context); input.set("data", value(parameters(module, context.parameters()))); return input;
    }
    private static LuaTable input(Context context) {
        LuaTable input = new LuaTable();
        input.set("data", value(context.parameters())); input.set("state", value(context.programState()));
        input.set("turn", Long.toString(context.turn())); input.set("stage", context.stage().name().toLowerCase(Locale.ROOT));
        input.set("battle", context.battle().toString());
        input.set("opponent_ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.PARTICIPANT, context.opponent().toString())));
        input.set("actor_ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.PARTICIPANT, context.actor().toString())));
        input.set("active_player_ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.PARTICIPANT, context.activePlayer().toString())));
        if (context.invocation() != null) {
            Invocation call = context.invocation();
            input.set("targets", references(context.battle(), call.targets()));
            input.set("root", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.ROOT, Long.toString(call.root()))));
            input.set("action", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.ACTION, Long.toString(call.action()))));
            if (call.execution() != 0) input.set("execution", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.EXECUTION, Long.toString(call.execution()))));
            input.set("program", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.PROGRAM, Long.toString(call.program()))));
            if (call.parent() != 0) input.set("parent_execution", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.EXECUTION, Long.toString(call.parent()))));
            input.set("handler", call.handler());
            if (call.registration() != 0) input.set("registration", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.REGISTRATION, Long.toString(call.registration()))));
            input.set("state", value(call.state())); input.set("state_revision", Long.toString(call.stateRevision()));
        } input.set("actor", context.actor().toString());
        input.set("active_player", context.activePlayer().toString()); input.set("trigger", context.trigger());
        input.set("hero", ref(context.battle(), context.hero())); input.set("source", ref(context.battle(), context.source()));
        if (context.sacrificedCard() != null) input.set("sacrificed_card", ref(context.battle(), context.sacrificedCard()));
        if (context.target() != null) input.set("target", ref(context.battle(), context.target()));
        if (context.event() != null) {
            var signal = context.event();
            LuaTable event = new LuaTable();
            event.set("kind", signal.kind());
            event.set("sequence", Long.toString(signal.sequence()));
            event.set("root", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.ROOT, Long.toString(signal.root()))));
            event.set("action", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.ACTION, Long.toString(signal.action()))));
            if (signal.execution() != 0) event.set("execution_ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.EXECUTION, Long.toString(signal.execution()))));
            event.set("execution", Long.toString(signal.execution())); event.set("parent_event", Long.toString(signal.parentEvent()));
            if (signal.actor() != null) event.set("actor", signal.actor().toString());
            if (signal.source() != 0) event.set("source", ref(context.battle(), signal.source()));
            var subject = signal.card(context.actor());
            if (subject != null) { event.set("controller", subject.controller().toString()); event.set("card", object(context.battle(), subject)); }
            if (signal.from() != null) event.set("from", signal.from().name().toLowerCase(Locale.ROOT));
            if (signal.to() != null) event.set("to", signal.to().name().toLowerCase(Locale.ROOT));
            event.set("cause", signal.cause().toLowerCase(Locale.ROOT)); event.set("group", Long.toString(signal.group()));
            event.set("values", value(signal.data(context.actor())));
            input.set("event", event);
            if (context.sourceAtTrigger() != null) input.set("source_at_trigger", object(context.battle(), context.sourceAtTrigger()));
        }
        LuaTable resources = new LuaTable();
        context.resources().forEach((key, value) -> resources.set(key, LuaValue.valueOf(value)));
        input.set("resources", resources);
        // Host doubles are readable numbers, separate from the integer-only mutable program-data schema.
        LuaTable participantAttributes=new LuaTable();
        context.participantAttributes().forEach((key,number)->participantAttributes.set(key,LuaValue.valueOf(number)));
        input.set("participant_attributes",participantAttributes);
        LuaTable objects = new LuaTable(); int index = 0;
        for (Battle.CardView card : context.objects()) {
            var object = object(context.battle(), card);
            var attributes = context.attributes().get(card.id());
            if (attributes != null) attributes.forEach((key, item) -> object.set(key, value(item)));
            objects.set(++index, object);
        }
        input.set("objects", objects); return input;
    }
    private static LuaTable object(UUID battle, Battle.CardView card) {
        LuaTable object = new LuaTable();
        object.set("controller_ref", value(new ProgramData.Reference(battle, ProgramData.Kind.PARTICIPANT, card.controller().toString())));
        object.set("ref", ref(battle, card.id())); object.set("controller", card.controller().toString());
        object.set("zone", card.zone().name().toLowerCase(Locale.ROOT));
        if (card.visibleDefinition() != null) {
            object.set("definition", card.visibleDefinition());
            object.set("cost", card.face().cost());
            object.set("definition_ref", value(new ProgramData.Reference(battle, ProgramData.Kind.DEFINITION, card.visibleDefinition())));
        }
        if (card.visibleStats() != null) {
            Battle.Stats stats = card.visibleStats();
            object.set("tags",value(stats.tags().stream().sorted().toList()));
            object.set("type", stats.type().name().toLowerCase(Locale.ROOT)); object.set("attack",stats.attack());object.set("durability",stats.durability());object.set("maximum_durability",stats.maximumDurability());object.set("alive",LuaValue.valueOf(stats.alive()));object.set("wounded",LuaValue.valueOf(stats.type()==CardDefinition.Type.ITEM?stats.durability()<stats.maximumDurability():stats.health()<stats.maximumHealth()));
            if(stats.type()==CardDefinition.Type.HERO||stats.type()==CardDefinition.Type.CREATURE||stats.type()==CardDefinition.Type.STRUCTURE){object.set("health",stats.health());object.set("maximum_health",stats.maximumHealth());}
            object.set("armor",stats.armor());object.set("level",stats.level());object.set("building_slot",stats.buildingSlot().name().toLowerCase(Locale.ROOT));
            object.set("demolition",LuaValue.valueOf(stats.demolition()));
            if(stats.weapon()!=0)object.set("equipped_item",ref(battle,stats.weapon()));
             object.set("attack_allowed", LuaValue.valueOf(stats.attackAllowed()));
            object.set("sleeping", LuaValue.valueOf(stats.sleeping()));
            object.set("entry_attack_allowed", LuaValue.valueOf(stats.entryAttackAllowed())); object.set("target_priority", stats.targetPriority());
        }
        if (card.pose() != null) {
            object.set("x", LuaValue.valueOf(card.pose().x())); object.set("y", LuaValue.valueOf(card.pose().y()));
            object.set("angle", LuaValue.valueOf(card.pose().angle()));
        }
        return object;
    }
    private static LuaTable perform(String operation, LuaTable payload, Context context, Host host, Map<String, Object> parameters) {
        LuaTable receipt = new LuaTable();
        switch (operation) {
            case "read_context" -> { fields(payload); LuaTable latest = input(host.readContext()); latest.set("data", value(parameters)); return latest; }
            case "read_state" -> {
                fields(payload); receipt.set("values", value(host.readState())); receipt.set("revision", Long.toString(host.stateRevision()));
            }
            case "write_state" -> {
                fields(payload, "revision", "set", "clear");
                @SuppressWarnings("unchecked") Map<String, Object> patch = payload.get("set").isnil() ? Map.of() : (Map<String, Object>) data(payload.get("set"), context.battle());
                List<String> clear = new ArrayList<>();
                if (!payload.get("clear").isnil()) {
                    LuaTable names = payload.get("clear").checktable(); int count = denseLength(names);
                    for (int i = 1; i <= count; i++) {
                        LuaValue name = names.get(i);
                        if (name.type() != LuaValue.TSTRING) throw new LuaError("Expected cleared field name");
                        clear.add(name.tojstring());
                    }
                }
                boolean applied = host.writeState(Long.parseLong(text(payload, "revision")), patch, List.copyOf(clear));
                receipt.set("status", applied ? "applied" : "refused");
                if (host.finished()) { receipt.set("status", "stopped"); return receipt; }
                if (!applied) receipt.set("reason", "stale_state_revision");
                receipt.set("values", value(host.readState())); receipt.set("revision", Long.toString(host.stateRevision()));
            }
            case "subscribe" -> {
                fields(payload, "key", "event", "handler", "condition", "active", "zones", "once", "last_known", "lifetime", "scope", "card_bound", "retain_on_return", "target", "while_modifier", "priority", "parameters");
                Set<Battle.Zone> zones = new java.util.LinkedHashSet<>();
                boolean cardBound = payload.get("card_bound").isnil() || payload.get("card_bound").checkboolean();
                if (payload.get("zones").isnil()) { if (cardBound) zones.add(Battle.Zone.PLAY_AREA); else zones.addAll(java.util.EnumSet.allOf(Battle.Zone.class)); }
                else { LuaTable names = payload.get("zones").checktable(); int count = denseLength(names);
                    for (int i = 1; i <= count; i++) zones.add(Battle.Zone.valueOf(names.get(i).checkjstring().toUpperCase(Locale.ROOT))); }
                long guard = 0;
                if (!payload.get("while_modifier").isnil()) {
                    var reference = typedReference(payload.get("while_modifier"), context.battle());
                    if (reference.kind() != ProgramData.Kind.MODIFIER) throw new LuaError("Expected modifier reference"); guard = Long.parseLong(reference.identity());
                }
                long registration = host.subscribe(payload.get("target").isnil() ? context.source() : reference(payload.get("target"), context.battle()), new Subscription(text(payload, "key"), text(payload, "event"), optionalText(payload, "handler", "run"),
                        optionalText(payload, "condition", ""), optionalText(payload, "active", ""), zones,
                        optionalBoolean(payload, "once"), optionalBoolean(payload, "last_known"),
                        Lifetime.valueOf(optionalText(payload, "lifetime", "program").toUpperCase(Locale.ROOT)), optionalText(payload, "scope", "main"), cardBound, optionalBoolean(payload, "retain_on_return"), payload.get("priority").isnil() ? 0 : integer(payload.get("priority"))), guard, record(payload.get("parameters"), context.battle()));
                if (registration == 0) { receipt.set("status", "skipped"); receipt.set("reason", "source_or_grant_unavailable"); }
                else receipt.set("registration", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.REGISTRATION, Long.toString(registration))));
            }
            case "unsubscribe" -> {
                fields(payload, "registration"); var ref = typedReference(payload.get("registration"), context.battle());
                if (ref.kind() != ProgramData.Kind.REGISTRATION) throw new LuaError("Expected registration reference");
                receipt.set("status", host.unsubscribe(Long.parseLong(ref.identity())) ? "applied" : "refused");
            }
            case "end_scope" -> { fields(payload, "scope"); host.endScope(text(payload, "scope")); }
            case "emit_signal" -> {
                fields(payload, "name", "data", "audience");
                @SuppressWarnings("unchecked") Map<String, Object> values = payload.get("data").isnil() ? Map.of() : (Map<String, Object>) data(payload.get("data"), context.battle());
                String audience = optionalText(payload, "audience", "owner");
                if (!audience.equals("owner") && !audience.equals("all")) throw new LuaError("Invalid signal audience");
                host.emitSignal(text(payload, "name"), values, audience.equals("all"));
            }
            case "reveal_card" -> {
                fields(payload, "target"); receipt.set("status", host.reveal(reference(payload.get("target"), context.battle())) ? "applied" : "skipped");
            }
            case "pay_resource" -> {
                fields(payload, "resource", "token", "amount");
                var result = host.pay(Resource.valueOf(text(payload, "resource").toUpperCase(Locale.ROOT)),
                        payload.get("token").isnil() ? null : text(payload, "token"), integer(payload.get("amount")));
                receipt.set("value", result.value()); receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
            }
            case "change_resource" -> {
                fields(payload, "resource", "token", "operation", "value", "data");
                Resource resource = Resource.valueOf(text(payload, "resource").toUpperCase(Locale.ROOT));
                String token = payload.get("token").isnil() ? null : text(payload, "token");
                var result = host.change(resource, token, change(payload), integer(payload.get("value")), record(payload.get("data"), context.battle()));
                receipt.set("value", result.value()); receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
            }
            case "modify_resource" -> {
                fields(payload,"resource","value","recipient","per_level","duration");
                String recipient=optionalText(payload,"recipient","actor");
                if(!Set.of("actor","controller").contains(recipient))throw new LuaError("Invalid capacity recipient");
                var result=host.modifyResource(Resource.valueOf(text(payload,"resource").toUpperCase(Locale.ROOT)),integer(payload.get("value")),recipient.equals("controller"),optionalBoolean(payload,"per_level"),term(payload.get("duration"),context));
                receipt.set("status",result.outcome().name().toLowerCase(Locale.ROOT));if(result.modifier()!=0)receipt.set("modifier",value(new ProgramData.Reference(context.battle(),ProgramData.Kind.MODIFIER,Long.toString(result.modifier()))));
            }
            case "damage" -> {
                fields(payload, "targets", "data"); LuaTable targets = payload.get("targets").checktable();
                int length = denseLength(targets); List<Hit> hits = new ArrayList<>();
                for (int index = 1; index <= length; index++) {
                    LuaTable target = targets.get(index).checktable(); fields(target, "target", "amount", "data");
                    Map<String, Object> metadata = new LinkedHashMap<>(record(payload.get("data"), context.battle())); metadata.putAll(record(target.get("data"), context.battle()));
                    hits.add(new Hit(reference(target.get("target"), context.battle()), integer(target.get("amount")), 0, metadata));
                }
                LuaTable results = new LuaTable(); int index = 0;
                for (HealthResult result : host.damage(hits)) results.set(++index, health(context.battle(), result)); receipt.set("results", results);
            }
            case "heal" -> {
                fields(payload, "target", "amount", "data");
                var results=new LuaTable();int index=0;for(var result:host.heal(reference(payload.get("target"),context.battle()),integer(payload.get("amount")),record(payload.get("data"),context.battle())))results.set(++index,health(context.battle(),result));receipt.set("results",results);
            }
            case "health_group" -> {
                fields(payload, "actions"); var actions = payload.get("actions").checktable(); int count = denseLength(actions); List<HealthAction> group = new ArrayList<>();
                for (int i = 1; i <= count; i++) {
                    var action = actions.get(i).checktable(); fields(action, "kind", "target", "amount", "data");
                    group.add(new HealthAction(text(action, "kind"), reference(action.get("target"), context.battle()), integer(action.get("amount")), 0, record(action.get("data"), context.battle())));
                }
                var results = new LuaTable(); int index = 0;
                for (var result : host.health(group)) results.set(++index, health(context.battle(), result)); receipt.set("results", results);
            }
            case "change_health_group" -> {
                fields(payload, "changes"); var changes = payload.get("changes").checktable(); int count = denseLength(changes);
                List<HealthAction> group = new ArrayList<>();
                for (int i = 1; i <= count; i++) {
                    var change = changes.get(i).checktable(); fields(change, "target", "operation", "value", "data");
                    group.add(new HealthAction(text(change, "operation"), reference(change.get("target"), context.battle()), integer(change.get("value")), 0, record(change.get("data"), context.battle())));
                }
                var results = new LuaTable(); int index = 0;
                for (var result : host.changeDirectHealth(group)) results.set(++index, health(context.battle(), result)); receipt.set("results", results);
            }
            case "stop_action", "stop_execution" -> {
                fields(payload, "target"); var target = typedReference(payload.get("target"), context.battle());
                var expected = operation.equals("stop_action") ? ProgramData.Kind.INTENT : ProgramData.Kind.EXECUTION;
                if (target.kind() != expected) throw new LuaError("Invalid cancellation reference");
                boolean stopped = operation.equals("stop_action") ? host.stopAction(Long.parseLong(target.identity())) : host.stopExecution(Long.parseLong(target.identity()));
                receipt.set("status", stopped ? "applied" : "skipped");
            }
            case "burn" -> {
                fields(payload, "target"); receipt.set("status", host.burn(reference(payload.get("target"), context.battle())) ? "applied" : "skipped");
            }
            case "change_card" -> {
                fields(payload, "target", "property", "operation", "value", "retain_on_return");
                return modifierResult(context, host.changeCard(reference(payload.get("target"), context.battle()), Property.parse(text(payload, "property")),
                        change(payload), effectValue(payload, context.battle()), optionalBoolean(payload, "retain_on_return")));
            }
            case "sleep" -> {
                fields(payload,"target");return modifierResult(context,host.sleep(reference(payload.get("target"),context.battle())));
            }
            case "modify_card" -> {
                fields(payload, "target", "property", "operation", "value", "duration", "retain_on_return");
                return modifierResult(context, host.modifyCard(reference(payload.get("target"), context.battle()), Property.parse(text(payload, "property")),
                        change(payload), effectValue(payload, context.battle()), term(payload.get("duration"), context), optionalBoolean(payload, "retain_on_return")));
            }
            case "provide_modifiers" -> {
                fields(payload,"program","parameters","access","duration");
                return modifierResult(context,host.provideModifiers(text(payload,"program"),record(payload.get("parameters"),context.battle()),
                        Access.valueOf(optionalText(payload,"access","own").toUpperCase(Locale.ROOT)),term(payload.get("duration"),context)));
            }
            case "query_modifiers" -> {
                fields(payload, "target", "access");
                receipt.set("modifiers", value(host.queryModifiers(reference(payload.get("target"), context.battle()),
                        Access.valueOf(optionalText(payload, "access", "visible").toUpperCase(Locale.ROOT)))));
            }
            case "remove_modifier" -> {
                fields(payload, "modifier"); var modifier = typedReference(payload.get("modifier"), context.battle());
                if (modifier.kind() != ProgramData.Kind.MODIFIER) throw new LuaError("Expected modifier reference");
                receipt.set("status", host.removeModifier(Long.parseLong(modifier.identity())) ? "applied" : "skipped");
            }
            case "create_card" -> {
                fields(payload, "definition", "participant", "zone", "top", "initial");
                return cardResult(context, host.createCard(definition(payload.get("definition"), context.battle()), participant(payload, context), zone(payload, "zone", "hand"), optionalBoolean(payload, "top"), initialCharacteristics(payload.get("initial"))));
            }
            case "copy_card" -> {
                fields(payload, "target", "participant", "zone", "top");
                return cardResult(context, host.copyCard(reference(payload.get("target"), context.battle()), participant(payload, context), zone(payload, "zone", "hand"), optionalBoolean(payload, "top")));
            }
            case "copy_appearance" -> {
                fields(payload, "target", "original", "name_prefix");
                boolean applied = host.copyAppearance(reference(payload.get("target"), context.battle()), reference(payload.get("original"), context.battle()), optionalText(payload,"name_prefix",""));
                receipt.set("status", applied ? "applied" : "skipped");
            }
            case "move_card" -> {
                fields(payload, "target", "zone", "top");
                return cardResult(context, host.moveCard(reference(payload.get("target"), context.battle()), zone(payload, "zone", "hand"), optionalBoolean(payload, "top")));
            }
            case "restore_card" -> {
                fields(payload, "target", "current");
                return cardResult(context, host.restoreCard(reference(payload.get("target"), context.battle()), integer(payload.get("current"))));
            }
            case "configure_effects" -> {
                fields(payload, "target", "enabled", "modifiers_allowed", "clear_modifiers", "clear_behaviors");
                return cardResult(context, host.configureEffects(reference(payload.get("target"), context.battle()),
                        payload.get("enabled").isnil() ? null : payload.get("enabled").checkboolean(),
                        payload.get("modifiers_allowed").isnil() ? null : payload.get("modifiers_allowed").checkboolean(),
                        optionalBoolean(payload,"clear_modifiers"), optionalBoolean(payload,"clear_behaviors")));
            }
            case "return_card" -> {
                fields(payload, "target", "preserve_effects");
                return cardResult(context, host.returnCard(reference(payload.get("target"), context.battle()), optionalBoolean(payload, "preserve_effects")));
            }
            case "destroy_group" -> {
                fields(payload, "targets", "departure"); var list = payload.get("targets").checktable(); int count = denseLength(list);
                String departure = optionalText(payload, "departure", "void");
                if (!Set.of("default", "void").contains(departure)) throw new LuaError("Destruction departure must be default or void");
                List<Long> targets = new ArrayList<>();
                for (int i = 1; i <= count; i++) targets.add(reference(list.get(i), context.battle()));
                var results = new LuaTable(); int index = 0;
                for (var result : host.destroyCards(targets, departure.equals("default"))) results.set(++index, cardResult(context, result));
                receipt.set("results", results);
            }
            case "discard", "destroy" -> {
                fields(payload, "target"); long target = reference(payload.get("target"), context.battle());
                return cardResult(context, switch (operation) {
                    case "discard" -> host.discardCard(target); default -> host.destroyCard(target);
                });
            }
            case "change_controller" -> {
                fields(payload, "target", "participant");
                return cardResult(context, host.controlCard(reference(payload.get("target"), context.battle()), participant(payload, context)));
            }
            case "transform" -> {
                fields(payload, "target", "definition");
                return cardResult(context, host.transformCard(reference(payload.get("target"), context.battle()), definition(payload.get("definition"), context.battle())));
            }
            case "exchange_piles" -> {
                fields(payload, "participant", "first", "second");
                receipt.set("status", host.exchangePiles(participant(payload, context), zone(payload, "first", "draw"), zone(payload, "second", "discard")) ? "applied" : "skipped");
            }
            case "shuffle" -> { fields(payload, "participant", "zone"); host.shuffle(participant(payload, context), zone(payload, "zone", "draw")); }
            case "query_cards" -> {
                fields(payload, "participant", "zones", "access");
                Set<Battle.Zone> zones = new java.util.LinkedHashSet<>();
                if (payload.get("zones").isnil()) zones.add(Battle.Zone.PLAY_AREA);
                else { var names = payload.get("zones").checktable(); int count = denseLength(names);
                    for (int i = 1; i <= count; i++) zones.add(Battle.Zone.valueOf(names.get(i).checkjstring().toUpperCase(Locale.ROOT))); }
                var controller = payload.get("participant").isnil() ? null : participant(payload, context);
                LuaTable results = new LuaTable(); int index = 0;
                for (var info : host.queryCards(controller, zones, Access.valueOf(optionalText(payload, "access", "visible").toUpperCase(Locale.ROOT)))) {
                    var card = object(context.battle(), info.view());
                    if (info.owner() != null) {
                        card.set("owner_ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.PARTICIPANT, info.owner().toString())));
                        card.set("created", LuaValue.valueOf(info.created())); card.set("data", value(info.data())); card.set("properties", value(info.properties()));
                    }
                    results.set(++index, card);
                }
                receipt.set("cards", results);
            }
            case "query_definitions" -> {
                fields(payload); LuaTable results = new LuaTable(); int index = 0;
                for (var def : host.definitions()) {
                    LuaTable item = new LuaTable();
                    item.set("ref", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.DEFINITION, def.id())));
                    item.set("id", def.id()); item.set("type", def.type().name().toLowerCase(Locale.ROOT));
                    item.set("cost", def.cost()); item.set("attack",def.attack());item.set("durability",def.durability()); item.set("maximum_health", def.maxHealth());
                    item.set("departure", def.departure().name().toLowerCase(Locale.ROOT)); item.set("tags",value(def.tags().stream().sorted().toList()));item.set("continuous_access",def.continuousAccess().name().toLowerCase(Locale.ROOT));
                    item.set("properties", value(def.properties().initial()));
                    item.set("name", def.name()); item.set("description", def.description()); item.set("data", value(def.data())); results.set(++index, item);
                }
                receipt.set("definitions", results);
            }
            case "random" -> {
                fields(payload, "choices", "count", "replacement"); var choices = payload.get("choices").checktable(); int count = denseLength(choices);
                List<ProgramData.Reference> refs = new ArrayList<>();
                for (int i = 1; i <= count; i++) refs.add(typedReference(choices.get(i), context.battle()));
                var selected = host.random(refs, payload.get("count").isnil() ? 1 : integer(payload.get("count")), optionalBoolean(payload, "replacement"));
                receipt.set("selected", value(selected));
            }
            case "random_values" -> {
                fields(payload,"choices","count","replacement");var choices=payload.get("choices").checktable();int length=denseLength(choices);
                List<Object> values=new ArrayList<>();for(int i=1;i<=length;i++)values.add(data(choices.get(i),context.battle()));
                receipt.set("selected",value(host.randomValues(values,payload.get("count").isnil()?1:integer(payload.get("count")),optionalBoolean(payload,"replacement"))));
            }
            case "summon" -> {
                fields(payload, "definition"); long card = host.summon(text(payload, "definition"));
                receipt.set("status", card == 0 ? "skipped" : "applied");
                if (card != 0) receipt.set("card", ref(context.battle(), card));
            }
            default -> throw new LuaError("Unsupported core operation: " + operation);
        }
        return receipt;
    }
    private static Object effectValue(LuaTable payload, UUID battle) {
        if (payload.get("value").isnil() && (change(payload) == Operation.GRANT || change(payload) == Operation.DENY)) return true;
        return data(payload.get("value"), battle);
    }
    private static Set<Battle.Zone> zones(LuaValue value, Set<Battle.Zone> defaults) {
        if (value.isnil()) return defaults;
        var table = value.checktable(); int count = denseLength(table); Set<Battle.Zone> result = new java.util.LinkedHashSet<>();
        for (int i = 1; i <= count; i++) result.add(Battle.Zone.valueOf(table.get(i).checkjstring().toUpperCase(Locale.ROOT)));
        return Set.copyOf(result);
    }
    private static Term term(LuaValue raw, Context context) {
        if (raw.isnil()) return Term.permanent();
        if (raw.type() == LuaValue.TSTRING) {
            Duration kind = Duration.valueOf(raw.tojstring().toUpperCase(Locale.ROOT));
            if (kind != Duration.PERMANENT && kind != Duration.TURN_END && kind != Duration.CONTROLLER_TURN_END) throw new LuaError("Duration requires a declaration");
            return new Term(kind, null, null, 0, Set.of());
        }
        var value = raw.checktable(); fields(value, "kind", "edge", "participant", "count", "source_zones");
        Duration kind = Duration.valueOf(text(value, "kind").toUpperCase(Locale.ROOT));
        if (kind == Duration.BOUNDARY) {
            fields(value, "kind", "edge", "participant", "count");
            return new Term(kind, Edge.valueOf(text(value, "edge").toUpperCase(Locale.ROOT)), participant(value, context),
                    value.get("count").isnil() ? 1 : integer(value.get("count")), Set.of());
        }
        if (kind == Duration.SOURCE) {
            fields(value, "kind", "source_zones");
            return new Term(kind, null, null, 0, zones(value.get("source_zones"), Set.of(Battle.Zone.PLAY_AREA)));
        }
        fields(value, "kind"); return new Term(kind, null, null, 0, Set.of());
    }
    private static LuaTable modifierResult(Context context, ModifierResult result) {
        LuaTable receipt = new LuaTable(); receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
        if (result.modifier() != 0) receipt.set("modifier", value(new ProgramData.Reference(context.battle(), ProgramData.Kind.MODIFIER, Long.toString(result.modifier()))));
        return receipt;
    }
    private static UUID participant(LuaTable payload, Context context) {
        if (payload.get("participant").isnil()) return context.actor();
        var ref = typedReference(payload.get("participant"), context.battle());
        if (ref.kind() != ProgramData.Kind.PARTICIPANT) throw new LuaError("Expected participant reference");
        return UUID.fromString(ref.identity());
    }
    private static Battle.Zone zone(LuaTable payload, String name, String defaultValue) {
        return Battle.Zone.valueOf(optionalText(payload, name, defaultValue).toUpperCase(Locale.ROOT));
    }
    private static String definition(LuaValue item, UUID battle) {
        if (item.type() == LuaValue.TSTRING) return item.tojstring();
        var ref = typedReference(item, battle);
        if (ref.kind() != ProgramData.Kind.DEFINITION) throw new LuaError("Expected definition reference");
        return ref.identity();
    }
    private static LuaTable cardResult(Context context, CardResult result) {
        LuaTable receipt = new LuaTable(); receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
        if (result.card() != 0) receipt.set("card", ref(context.battle(), result.card()));
        if (!result.reason().isEmpty()) receipt.set("reason", result.reason()); return receipt;
    }
    private static Map<String, Object> record(LuaValue value, UUID battle) {
        if (value.isnil()) return Map.of(); Object data = data(value, battle);
        if (!(data instanceof Map<?, ?>)) throw new LuaError("Expected record");
        @SuppressWarnings("unchecked") var record = (Map<String, Object>) data; return record;
    }
    private static LuaTable health(UUID battle, HealthResult result) {
        LuaTable receipt = new LuaTable(); receipt.set("target", ref(battle, result.target()));
        receipt.set("status", result.outcome().name().toLowerCase(Locale.ROOT));
        receipt.set("kind", result.kind()); receipt.set("requested_target", ref(battle, result.requestedTarget())); receipt.set("requested", result.requested());
        receipt.set("amount", result.amount()); receipt.set("before", result.before()); receipt.set("after", result.after());  return receipt;
    }
    private static LuaTable references(UUID battle, List<Long> cards) {
        LuaTable values = new LuaTable(); int index = 0;
        for (long card : cards) values.set(++index, ref(battle, card)); return values;
    }
    private static LuaValue ref(UUID battle, long card) { return value(new ProgramData.Reference(battle, ProgramData.Kind.CARD, Long.toString(card))); }
    private static ProgramData.Reference typedReference(LuaValue value, UUID battle) {
        Object raw = value.touserdata();
        if (!(raw instanceof ProgramData.Reference reference) || !reference.battle().equals(battle)) throw new LuaError("Expected reference from this battle");
        return reference;
    }
    private static long reference(LuaValue value, UUID battle) {
        var reference = typedReference(value, battle);
        if (reference.kind() != ProgramData.Kind.CARD) throw new LuaError("Expected card reference");
        return Long.parseLong(reference.identity());
    }
    private static LuaValue value(Object data) {
        if (data instanceof Integer number) return LuaValue.valueOf(number);
        if (data instanceof Boolean flag) return LuaValue.valueOf(flag);
        if (data instanceof String text) return LuaValue.valueOf(text);
        if (data instanceof ProgramData.Reference ref) return LuaValue.userdataOf(ref);
        LuaTable table = new LuaTable();
        if (data instanceof List<?> list) { int index = 0; for (Object item : list) table.set(++index, value(item)); }
        else if (data instanceof Map<?, ?> map) map.forEach((key, item) -> table.set((String) key, value(item)));
        else throw new LuaError("Unsupported program value");
        return table;
    }
    private static Object data(LuaValue value, UUID battle) { return ProgramData.freeze(data(value, battle, new HashSet<>(), 0, new int[]{0})); }
    private static Object data(LuaValue value, UUID battle, Set<LuaValue> path, int depth, int[] nodes) {
        if (++nodes[0] > 2048 || depth > 8) throw new LuaError("Program data budget exceeded");
        if (value.type() == LuaValue.TNUMBER) return integer(value);
        if (value.type() == LuaValue.TSTRING) return value.tojstring();
        if (value.type() == LuaValue.TBOOLEAN) return value.toboolean();
        if (value.isuserdata()) return typedReference(value, battle);
        LuaTable table = value.checktable();
        if (!path.add(table)) throw new LuaError("Cyclic program data");
        try {
            boolean list = table.keyCount() > 0 && table.keys()[0].isnumber();
            if (list) {
                int count = denseLength(table); List<Object> values = new ArrayList<>();
                for (int i = 1; i <= count; i++) values.add(data(table.get(i), battle, path, depth + 1, nodes));
                return List.copyOf(values);
            }
            Map<String, Object> values = new LinkedHashMap<>();
            for (LuaValue key : table.keys()) {
                if (key.type() != LuaValue.TSTRING) throw new LuaError("Expected record key");
                values.put(key.tojstring(), data(table.get(key), battle, path, depth + 1, nodes));
            }
            return Map.copyOf(values);
        } finally { path.remove(table); }
    }
    private static String optionalText(LuaTable table, String key, String fallback) { return table.get(key).isnil() ? fallback : text(table, key); }
    private static boolean optionalBoolean(LuaTable table, String key) { return !table.get(key).isnil() && table.get(key).checkboolean(); }
    private static String text(LuaTable table, String key) {
        LuaValue value = table.get(key);
        if (value.type() != LuaValue.TSTRING) throw new LuaError("Expected string: " + key);
        return value.tojstring();
    }
    private static InitialCharacteristics initialCharacteristics(LuaValue raw){
        if(raw.isnil())return InitialCharacteristics.DEFAULT;var t=raw.checktable();fields(t,"attack","maximum_health","durability","cost");
        return new InitialCharacteristics(t.get("attack").isnil()?null:integer(t.get("attack")),t.get("maximum_health").isnil()?null:integer(t.get("maximum_health")),t.get("durability").isnil()?null:integer(t.get("durability")),t.get("cost").isnil()?null:integer(t.get("cost")));
    }
    private static Operation change(LuaTable payload) { return Operation.valueOf(text(payload, "operation").toUpperCase(Locale.ROOT)); }
    private static int integer(LuaValue raw) {
        if (raw.type() != LuaValue.TNUMBER) throw new LuaError("Expected numeric value");
        double number = raw.checkdouble();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new LuaError("Expected bounded integer");
        }
        return (int) number;
    }
    private static void fields(LuaTable payload, String... allowed) {
        Set<String> names = Set.of(allowed);
        for (LuaValue key : payload.keys()) {
            if (key.type() != LuaValue.TSTRING || !names.contains(key.tojstring())) throw new LuaError("Unknown operation field");
        }
    }
    private static int denseLength(LuaTable table) {
        int size = table.keyCount();
        if (size > 2048) throw new LuaError("Too many targets");
        for (LuaValue key : table.keys()) {
            int index = integer(key);
            if (index < 1 || index > size) throw new LuaError("Expected dense target array");
        }
        return size;
    }
    private static final class Budget extends DebugLib {
        private final Work work;
        Budget(Work work) { this.work = work; }
        @Override public void onInstruction(int pc, Varargs values, int top) { work.step(); super.onInstruction(pc, values, top); }
        @Override public void onCall(LuaFunction function) { work.enterLua(); super.onCall(function); }
        @Override public void onCall(LuaClosure closure, Varargs args, LuaValue[] stack) { work.enterLua(); super.onCall(closure, args, stack); }
        @Override public void onReturn() { work.leaveLua(); super.onReturn(); }
    }
}
