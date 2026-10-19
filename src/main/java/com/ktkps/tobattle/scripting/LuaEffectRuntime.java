package com.ktkps.tobattle.scripting;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.EffectRuntime;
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

/** Isolated interpreter adapter. No filesystem, network, require, bytecode input or Java interop. */
public final class LuaEffectRuntime implements EffectRuntime {
    private record CardReference(UUID battle, long id) {}

    public void validate(BattleContent.Program program) {
        Globals compiler = new Globals(); LuaC.install(compiler);
        compiler.load(new StringReader(program.source()), program.id(), compiler);
    }
    private static Globals sandbox(Work work, UUID battle) {
        Globals globals = new Globals();
        globals.load(new BaseLib()); globals.load(new PackageLib()); globals.load(new Budget(work));
        globals.finder = null; LuaC.install(globals);
        LuaTable allowed = new LuaTable();
        for (String name : new String[]{"assert", "error", "ipairs", "select", "tonumber", "type"}) allowed.set(name, globals.get(name));
        for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        for (LuaValue key : allowed.keys()) globals.set(key, allowed.get(key));
        LuaTable refs = new LuaTable();
        refs.set("same", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                return LuaValue.valueOf(reference(args.arg(1), battle) == reference(args.arg(2), battle));
            }
        });
        globals.set("refs", refs);
        return globals;
    }
    @Override public List<Long> targets(BattleContent.Program program, Context context, Work work) {
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            LuaTable result = entry.checkfunction().call(input(context)).checktable();
            int length = denseLength(result);
            List<Long> targets = new ArrayList<>(length);
            for (int index = 1; index <= length; index++) { work.step(); targets.add(reference(result.get(index), context.battle())); }
            return List.copyOf(targets);
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally { for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL); }
    }
    @Override public List<Continuous> continuous(BattleContent.Program program, Context context, Work work) {
        Globals globals = sandbox(work, context.battle());
        try {
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            LuaTable result = entry.checkfunction().call(input(context)).checktable();
            int length = denseLength(result);
            List<Continuous> modifiers = new ArrayList<>(length);
            for (int index = 1; index <= length; index++) {
                work.step(); LuaTable effect = result.get(index).checktable();
                fields(effect, "key", "target", "property", "operation", "value");
                modifiers.add(new Continuous(text(effect, "key"), reference(effect.get("target"), context.battle()),
                        Property.valueOf(text(effect, "property").toUpperCase(Locale.ROOT)), change(effect), integer(effect.get("value"))));
            }
            return List.copyOf(modifiers);
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally { for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL); }
    }
    @Override public void execute(BattleContent.Program program, Context context, Host host, Work work) {
        Globals globals = sandbox(work, context.battle());
        LuaTable api = new LuaTable();
        api.set("perform", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "action"); request.set("operation", args.checkjstring(1));
                request.set("payload", args.checktable(2)); request.set("next", args.checkfunction(3)); return request;
            }
        });
        api.set("finish", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable result = new LuaTable(); result.set("kind", "done"); return result;
            }
        });
        globals.set("api", api);
        try {
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            if (!entry.isfunction()) throw new LuaError("Program must return an entry function");
            LuaValue step = entry.call(input(context));
            int requests = 0;
            while (!host.finished()) {
                LuaTable request = step.checktable();
                String kind = request.get("kind").checkjstring();
                if (kind.equals("done")) return;
                if (!kind.equals("action") || ++requests > 128) throw new LuaError("Invalid or excessive effect requests");
                work.step();
                LuaTable receipt = perform(request.get("operation").checkjstring(), request.get("payload").checktable(), context, host);
                if (host.finished()) return;
                // Continuations remain inside the interpreter; they never become battle state.
                step = request.get("next").checkfunction().call(receipt);
            }
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally {
            for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        }
    }
    private static LuaTable input(Context context) {
        LuaTable input = new LuaTable();
        input.set("battle", context.battle().toString()); input.set("actor", context.actor().toString());
        input.set("active_player", context.activePlayer().toString()); input.set("trigger", context.trigger());
        input.set("hero", ref(context.battle(), context.hero())); input.set("source", ref(context.battle(), context.source()));
        if (context.sacrificedCard() != null) input.set("sacrificed_card", ref(context.battle(), context.sacrificedCard()));
        if (context.target() != null) input.set("target", ref(context.battle(), context.target()));
        if (context.event() != null) {
            var signal = context.event();
            LuaTable event = new LuaTable();
            event.set("kind", signal.kind().name().toLowerCase(Locale.ROOT));
            event.set("sequence", LuaValue.valueOf(Long.toString(signal.sequence())));
            event.set("controller", signal.card().controller().toString());
            event.set("card", object(context.battle(), signal.card()));
            event.set("from", signal.from().name().toLowerCase(Locale.ROOT));
            event.set("to", signal.to().name().toLowerCase(Locale.ROOT));
            event.set("cause", signal.cause().toLowerCase(Locale.ROOT));
            input.set("event", event);
            input.set("source_at_trigger", object(context.battle(), context.sourceAtTrigger()));
        }
        LuaTable resources = new LuaTable();
        context.resources().forEach((key, value) -> resources.set(key, LuaValue.valueOf(value)));
        input.set("resources", resources);
        LuaTable objects = new LuaTable(); int index = 0;
        for (Battle.CardView card : context.objects()) {
            objects.set(++index, object(context.battle(), card));
        }
        input.set("objects", objects); return input;
    }
    private static LuaTable object(UUID battle, Battle.CardView card) {
        LuaTable object = new LuaTable();
        object.set("ref", ref(battle, card.id())); object.set("controller", card.controller().toString());
        object.set("zone", card.zone().name().toLowerCase(Locale.ROOT));
        if (card.visibleDefinition() != null) object.set("definition", card.visibleDefinition());
        if (card.visibleStats() != null) {
            Battle.Stats stats = card.visibleStats();
            object.set("type", stats.type().name().toLowerCase(Locale.ROOT)); object.set("attack", stats.attack());
            object.set("health", stats.health()); object.set("maximum_health", stats.maximumHealth());
            object.set("durability", stats.durability()); object.set("attack_allowed", LuaValue.valueOf(stats.attackAllowed()));
            object.set("entry_attack_allowed", LuaValue.valueOf(stats.entryAttackAllowed())); object.set("target_priority", stats.targetPriority());
        }
        if (card.pose() != null) {
            object.set("x", LuaValue.valueOf(card.pose().x())); object.set("y", LuaValue.valueOf(card.pose().y()));
            object.set("angle", LuaValue.valueOf(card.pose().angle()));
        }
        return object;
    }
    private static LuaTable perform(String operation, LuaTable payload, Context context, Host host) {
        LuaTable receipt = new LuaTable();
        switch (operation) {
            case "change_resource" -> {
                fields(payload, "resource", "token", "operation", "value");
                Resource resource = Resource.valueOf(text(payload, "resource").toUpperCase(Locale.ROOT));
                String token = payload.get("token").isnil() ? null : text(payload, "token");
                receipt.set("value", host.change(resource, token, change(payload), integer(payload.get("value"))));
            }
            case "draw" -> {
                fields(payload, "count"); DrawResult result = host.draw(integer(payload.get("count")));
                receipt.set("received", references(context.battle(), result.received()));
                receipt.set("overflow", references(context.battle(), result.overflow()));
            }
            case "damage" -> {
                fields(payload, "targets"); LuaTable targets = payload.get("targets").checktable();
                int length = denseLength(targets); List<Hit> hits = new ArrayList<>();
                for (int index = 1; index <= length; index++) {
                    LuaTable target = targets.get(index).checktable(); fields(target, "target", "amount");
                    hits.add(new Hit(reference(target.get("target"), context.battle()), integer(target.get("amount"))));
                }
                LuaTable results = new LuaTable(); int index = 0;
                for (HealthResult result : host.damage(hits)) results.set(++index, health(context.battle(), result));
                receipt.set("results", results);
            }
            case "heal" -> {
                fields(payload, "target", "amount");
                return health(context.battle(), host.heal(reference(payload.get("target"), context.battle()), integer(payload.get("amount"))));
            }
            case "burn" -> {
                fields(payload, "target"); host.burn(reference(payload.get("target"), context.battle()));
            }
            case "change_card" -> {
                fields(payload, "target", "property", "operation", "value");
                host.changeCard(reference(payload.get("target"), context.battle()),
                        Property.valueOf(text(payload, "property").toUpperCase(Locale.ROOT)), change(payload), integer(payload.get("value")));
            }
            case "modify_card" -> {
                fields(payload, "target", "property", "operation", "value", "duration");
                host.modifyCard(reference(payload.get("target"), context.battle()),
                        Property.valueOf(text(payload, "property").toUpperCase(Locale.ROOT)), change(payload), integer(payload.get("value")),
                        Duration.valueOf(text(payload, "duration").toUpperCase(Locale.ROOT)));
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
    private static LuaTable health(UUID battle, HealthResult result) {
        LuaTable receipt = new LuaTable(); receipt.set("target", ref(battle, result.target()));
        receipt.set("amount", result.amount()); receipt.set("before", result.before()); receipt.set("after", result.after()); return receipt;
    }
    private static LuaTable references(UUID battle, List<Long> cards) {
        LuaTable values = new LuaTable(); int index = 0;
        for (long card : cards) values.set(++index, ref(battle, card)); return values;
    }
    private static LuaValue ref(UUID battle, long card) { return LuaValue.userdataOf(new CardReference(battle, card)); }
    private static long reference(LuaValue value, UUID battle) {
        Object raw = value.touserdata();
        if (!(raw instanceof CardReference reference) || !reference.battle.equals(battle)) throw new LuaError("Expected card reference from this battle");
        return reference.id;
    }
    private static String text(LuaTable table, String key) {
        LuaValue value = table.get(key);
        if (value.type() != LuaValue.TSTRING) throw new LuaError("Expected string: " + key);
        return value.tojstring();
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
