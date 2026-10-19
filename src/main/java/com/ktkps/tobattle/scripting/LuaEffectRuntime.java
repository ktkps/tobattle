package com.ktkps.tobattle.scripting;

import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.EffectRuntime;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.BaseLib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.VarArgFunction;

import java.io.StringReader;
import java.util.Locale;
import java.util.Set;

/** Replaceable interpreter adapter. All mutations are supplied by the kernel, never by Java interop. */
public final class LuaEffectRuntime implements EffectRuntime {
    public void validate(BattleContent.Program program) {
        Globals compiler = new Globals();
        LuaC.install(compiler);
        // Reader input accepts source only. This compiles syntax without executing module code.
        compiler.load(new StringReader(program.source()), program.id(), compiler);
    }

    @Override
    public void execute(BattleContent.Program program, Context context, Resources resources) {
        Globals globals = new Globals();
        Budget budget = new Budget();
        globals.load(new BaseLib());
        globals.load(new PackageLib());
        globals.load(budget);
        globals.finder = null;
        LuaC.install(globals);
        LuaTable allowed = new LuaTable();
        for (String name : new String[]{"assert", "error", "ipairs", "select", "tonumber", "type"}) allowed.set(name, globals.get(name));
        for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        for (LuaValue key : allowed.keys()) globals.set(key, allowed.get(key));
        LuaTable api = new LuaTable();
        api.set("perform", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "action"); request.set("operation", args.checkjstring(1));
                request.set("payload", args.checktable(2)); request.set("next", args.checkfunction(3));
                return request;
            }
        });
        api.set("finish", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable result = new LuaTable(); result.set("kind", "done"); return result;
            }
        });
        globals.set("api", api);
        try {
            LuaTable input = new LuaTable();
            input.set("battle", context.battle().toString()); input.set("actor", context.actor().toString());
            input.set("hero", Long.toString(context.hero())); input.set("sacrificed_card", Long.toString(context.sacrificedCard()));
            LuaTable state = new LuaTable();
            context.resources().forEach((key, value) -> state.set(key, LuaValue.valueOf(value)));
            input.set("resources", state);
            LuaValue entry = globals.load(new StringReader(program.source()), program.id(), globals).call();
            if (!entry.isfunction()) throw new LuaError("Program must return an entry function");
            LuaValue step = entry.call(input);
            int operations = 0;
            while (true) {
                LuaTable request = step.checktable();
                String kind = request.get("kind").checkjstring();
                if (kind.equals("done")) return;
                if (!kind.equals("action") || ++operations > 128) throw new LuaError("Invalid or excessive effect requests");
                budget.tick();
                String operation = request.get("operation").checkjstring();
                if (!operation.equals("change_resource")) throw new LuaError("Unsupported core operation: " + operation);
                LuaTable payload = request.get("payload").checktable();
                for (LuaValue key : payload.keys()) {
                    if (!key.isstring() || !Set.of("resource", "token", "operation", "value").contains(key.tojstring())) {
                        throw new LuaError("Unknown resource request field");
                    }
                }
                Resource resource = Resource.valueOf(payload.get("resource").checkjstring().toUpperCase(Locale.ROOT));
                Operation change = Operation.valueOf(payload.get("operation").checkjstring().toUpperCase(Locale.ROOT));
                LuaValue raw = payload.get("value");
                if (raw.type() != LuaValue.TNUMBER) throw new LuaError("Expected numeric resource value");
                double number = raw.checkdouble();
                if (!Double.isFinite(number) || number != Math.rint(number) || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                    throw new LuaError("Resource value must be a bounded integer");
                }
                String token = payload.get("token").isnil() ? null : payload.get("token").checkjstring();
                int value = resources.change(resource, token, change, (int) number);
                LuaTable receipt = new LuaTable(); receipt.set("value", value);
                // The continuation remains inside this VM; no function is exported to the battle state.
                step = request.get("next").checkfunction().call(receipt);
            }
        } catch (RuntimeException failure) {
            throw new IllegalStateException(program.id() + ": " + failure.getMessage(), failure);
        } finally {
            for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        }
    }

    private static final class Budget extends DebugLib {
        private int work;
        private int depth;
        void tick() { if (++work > 20_000) throw new LuaError("Effect instruction budget exhausted"); }
        @Override public void onInstruction(int pc, Varargs values, int top) {
            tick(); super.onInstruction(pc, values, top);
        }
        private void enter() { if (++depth > 128) throw new LuaError("Effect call depth exhausted"); }
        @Override public void onCall(LuaFunction function) { enter(); super.onCall(function); }
        @Override public void onCall(LuaClosure closure, Varargs args, LuaValue[] stack) { enter(); super.onCall(closure, args, stack); }
        @Override public void onReturn() { depth--; super.onReturn(); }
    }
}
