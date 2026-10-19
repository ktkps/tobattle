package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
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
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Experimental Lua-to-host request protocol. No battle state or Minecraft objects enter Lua.
 * Confined to its creating thread. This is not a memory-isolated sandbox.
 */
public final class LuaSession implements AutoCloseable {
    private static final int MAX_SOURCE_CHARS = 65_536;
    private static final int MAX_VALUE_NODES = 4_096;
    private static final int MAX_VALUE_DEPTH = 16;
    private static final int MAX_STRING_CHARS = 4_096;

    public sealed interface Step permits Request, Completed {}

    public enum Kind { ACTION, CHOICE, SUBSCRIBE, PROVIDE, TRANSFORM, STATE_READ, STATE_PATCH }

    /** Payload is a detached snapshot, never a live reference into Lua. */
    public record Request(long id, Kind kind, String operation, JsonElement payload) implements Step {}

    public record Completed(JsonElement value) implements Step {}

    private enum State { NEW, WAITING, COMPLETED, FAILED, CLOSED }

    private final Thread owner = Thread.currentThread();
    private final String resource;
    private final Globals globals = new Globals();
    private final BudgetDebugLib budget;
    private final boolean readOnly;
    private final LuaReferences references;
    private LuaTable environment;
    private LuaValue module;
    private LuaValue continuation;
    private Request pending;
    private State state = State.NEW;
    private long sequence;

    LuaSession(String resource, LuaBudget rootBudget, boolean readOnly, LuaReferences references) {
        this.resource = resource;
        this.readOnly = readOnly;
        this.references = references;
        budget = new BudgetDebugLib(rootBudget);

        // Bootstrap libraries stay in an internal environment. Do not expose standardGlobals().
        globals.load(new BaseLib());
        globals.load(new PackageLib());
        globals.load(budget);
        globals.finder = null;
        LuaC.install(globals);

        LuaTable permitted = new LuaTable();
        for (String name : new String[]{"assert", "error", "ipairs", "select", "tonumber", "type"}) {
            permitted.set(name, globals.get(name));
        }
        // LuaJ only runs instruction hooks when a closure's environment is a Globals instance.
        // Keep that instance, but strip its Lua-visible entries to the explicit allowlist.
        for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
        for (LuaValue key : permitted.keys()) globals.set(key, permitted.get(key));
        environment = globals;
        environment.set("refs", references.library());
        environment.set("tostring", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                LuaValue value = args.arg1();
                // Table/function identity strings are not reproducible game data.
                if (value.istable() || value.isfunction() || value.isuserdata() || value.isthread()) {
                    throw new LuaError("tostring only accepts scalar values");
                }
                return LuaValue.valueOf(value.tojstring());
            }
        });
        LuaTable api = new LuaTable();
        api.set("perform", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "action");
                request.set("operation", args.checkjstring(1));
                request.set("payload", args.checktable(2));
                request.set("next", args.checkfunction(3));
                return request;
            }
        });
        api.set("choose", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "choice");
                request.set("payload", args.checktable(1));
                request.set("next", args.checkfunction(2));
                return request;
            }
        });
        api.set("finish", new VarArgFunction() {
            @Override
            public Varargs invoke(Varargs args) {
                LuaTable result = new LuaTable();
                result.set("kind", "done");
                result.set("value", args.arg1());
                return result;
            }
        });
        for (String kind : new String[]{"subscribe", "provide", "transform"}) {
            api.set(kind, new VarArgFunction() {
                @Override
                public Varargs invoke(Varargs args) {
                    LuaTable request = new LuaTable();
                    request.set("kind", kind);
                    request.set("payload", args.checktable(1));
                    request.set("next", args.checkfunction(2));
                    return request;
                }
            });
        }
        api.set("state_read", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "state_read");
                request.set("payload", new LuaTable());
                request.set("next", args.checkfunction(1));
                return request;
            }
        });
        api.set("state_patch", new VarArgFunction() {
            @Override public Varargs invoke(Varargs args) {
                LuaTable request = new LuaTable();
                request.set("kind", "state_patch");
                request.set("payload", args.checktable(1));
                request.set("next", args.checkfunction(2));
                return request;
            }
        });
        if (!readOnly) environment.set("api", api);
    }

    Step start(String source, String export, JsonElement context) {
        checkOwner();
        if (state != State.NEW) throw new IllegalStateException("Session already started");
        if (readOnly) throw new IllegalStateException("Read-only session cannot run an action program");
        try {
            return accept(loadExport(source, export).call(toLua(context, new ValueBudget(), 0)));
        } catch (RuntimeException e) {
            throw fail(e);
        }
    }

    JsonElement evaluate(String source, String export, JsonElement context) {
        checkOwner();
        if (!readOnly || state != State.NEW) throw new IllegalStateException("Expected a fresh read-only session");
        try {
            JsonElement result = fromLua(loadExport(source, export).call(toLua(context, new ValueBudget(), 0)),
                    new ValueBudget(), 0);
            state = State.COMPLETED;
            return result;
        } catch (RuntimeException e) {
            throw fail(e);
        }
    }

    boolean hasExport(String name) {
        checkOwner();
        return module != null && module.istable() && module.get(name).isfunction();
    }

    JsonObject stateSchema(String source) {
        checkOwner();
        if (!readOnly || state != State.NEW) throw new IllegalStateException("Expected a fresh declaration session");
        try {
            loadModule(source);
            JsonObject declaration;
            if (!module.istable() || module.get("state").isnil()) {
                declaration = new JsonObject();
                declaration.addProperty("version", 1);
                declaration.add("fields", new JsonObject());
            } else {
                declaration = fromLua(module.get("state"), new ValueBudget(), 0).getAsJsonObject();
            }
            state = State.COMPLETED;
            return declaration;
        } catch (RuntimeException e) {
            throw fail(e);
        }
    }

    private LuaValue loadExport(String source, String export) {
        loadModule(source);
        if (module.isfunction() && export.equals("activate")) return module;
        return module.checktable().get(export).checkfunction();
    }

    private void loadModule(String source) {
        if (source.length() > MAX_SOURCE_CHARS) throw new LuaError("Source is too large");
        // Reader input compiles source; the experiment does not accept external bytecode.
        module = globals.load(new StringReader(source), "@" + resource, environment).call();
    }

    public Step resume(long requestId, JsonElement reply) {
        checkOwner();
        if (state != State.WAITING || pending.id() != requestId) {
            throw new IllegalStateException("No matching pending request: " + requestId);
        }
        // Reject invalid input before consuming the continuation.
        if (pending.kind() == Kind.CHOICE) {
            JsonArray options = pending.payload().getAsJsonArray();
            boolean allowed = false;
            for (JsonElement option : options) allowed |= option.equals(reply);
            if (!allowed) throw new IllegalArgumentException("Reply is outside the offered choices");
        }
        LuaValue argument = toLua(reply, new ValueBudget(), 0);
        LuaValue next = continuation;
        continuation = null;
        pending = null;
        state = State.FAILED;
        try {
            return accept(next.call(argument));
        } catch (RuntimeException e) {
            throw fail(e);
        }
    }

    private Step accept(LuaValue value) {
        LuaTable envelope = value.checktable();
        String kind = envelope.get("kind").checkjstring();
        if (kind.equals("done")) {
            JsonElement result = fromLua(envelope.get("value"), new ValueBudget(), 0);
            state = State.COMPLETED;
            return new Completed(result);
        }
        Kind requestKind = switch (kind) {
            case "action" -> Kind.ACTION;
            case "choice" -> Kind.CHOICE;
            case "subscribe" -> Kind.SUBSCRIBE;
            case "provide" -> Kind.PROVIDE;
            case "transform" -> Kind.TRANSFORM;
            case "state_read" -> Kind.STATE_READ;
            case "state_patch" -> Kind.STATE_PATCH;
            default -> throw new LuaError("Unknown request kind: " + kind);
        };
        JsonElement payload = fromLua(envelope.get("payload"), new ValueBudget(), 0);
        String operation = requestKind == Kind.ACTION ? envelope.get("operation").checkjstring() : kind;
        if (requestKind == Kind.ACTION && (!payload.isJsonObject() || operation.isBlank()
                || operation.length() > 128)) {
            throw new LuaError("An action requires an operation name and object payload");
        }
        if (requestKind == Kind.CHOICE) {
            if (!payload.isJsonArray() || payload.getAsJsonArray().isEmpty()) {
                throw new LuaError("A choice requires a nonempty array of unique card references");
            }
            var seen = new java.util.HashSet<LuaReferences.Ref>();
            for (JsonElement option : payload.getAsJsonArray()) {
                if (!seen.add(references.require(option, "card"))) throw new LuaError("Duplicate choice reference");
            }
        }
        if ((requestKind == Kind.SUBSCRIBE || requestKind == Kind.PROVIDE || requestKind == Kind.TRANSFORM
                || requestKind == Kind.STATE_PATCH || requestKind == Kind.STATE_READ) && !payload.isJsonObject()) {
            throw new LuaError("Registration descriptor must be an object");
        }
        continuation = envelope.get("next").checkfunction();
        pending = new Request(++sequence, requestKind, operation, payload);
        state = State.WAITING;
        return new Request(pending.id(), pending.kind(), pending.operation(), payload.deepCopy());
    }

    private IllegalStateException fail(RuntimeException error) {
        state = State.FAILED;
        continuation = null;
        pending = null;
        return new IllegalStateException(resource + ": " + error.getMessage(), error);
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong execution thread");
        if (state == State.CLOSED) throw new IllegalStateException("Session is closed");
    }

    @Override
    public void close() {
        checkOwner();
        state = State.CLOSED;
        continuation = null;
        pending = null;
        environment = null;
        module = null;
        for (LuaValue key : globals.keys()) globals.set(key, LuaValue.NIL);
    }

    private LuaValue toLua(JsonElement value, ValueBudget budget, int depth) {
        budget.visit(depth);
        if (value == null || value.isJsonNull()) return LuaValue.NIL;
        if (LuaReferences.isReference(value)) return references.toLua(value);
        if (value.isJsonPrimitive()) {
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            if (primitive.isBoolean()) return LuaValue.valueOf(primitive.getAsBoolean());
            if (primitive.isString()) return LuaValue.valueOf(checkString(primitive.getAsString()));
            return LuaValue.valueOf(checkNumber(primitive.getAsDouble()));
        }
        LuaTable table = new LuaTable();
        if (value.isJsonArray()) {
            int index = 1;
            for (JsonElement item : value.getAsJsonArray()) {
                if (item.isJsonNull()) throw new IllegalArgumentException("Null array items are unsupported");
                table.set(index++, toLua(item, budget, depth + 1));
            }
        } else {
            for (Map.Entry<String, JsonElement> entry : value.getAsJsonObject().entrySet()) {
                table.set(checkString(entry.getKey()), toLua(entry.getValue(), budget, depth + 1));
            }
        }
        return table;
    }

    private JsonElement fromLua(LuaValue value, ValueBudget budget, int depth) {
        budget.visit(depth);
        return switch (value.type()) {
            case LuaValue.TNIL -> JsonNull.INSTANCE;
            case LuaValue.TBOOLEAN -> new JsonPrimitive(value.toboolean());
            case LuaValue.TNUMBER -> new JsonPrimitive(checkNumber(value.todouble()));
            case LuaValue.TSTRING -> new JsonPrimitive(checkString(value.tojstring()));
            case LuaValue.TTABLE -> tableFromLua(value.checktable(), budget, depth);
            case LuaValue.TUSERDATA -> references.fromLua(value);
            default -> throw new LuaError("Only plain data may cross the host boundary");
        };
    }

    private JsonElement tableFromLua(LuaTable table, ValueBudget budget, int depth) {
        if (budget.tables.put(table, Boolean.TRUE) != null) throw new LuaError("Cyclic or aliased table");
        try {
            TreeMap<Integer, JsonElement> array = new TreeMap<>();
            Map<String, JsonElement> object = new TreeMap<>();
            LuaValue key = LuaValue.NIL;
            while (true) {
                Varargs entry = table.next(key);
                key = entry.arg1();
                if (key.isnil()) break;
                budget.visit(depth + 1);
                JsonElement item = fromLua(entry.arg(2), budget, depth + 1);
                if (key.type() == LuaValue.TSTRING) {
                    if (key.tojstring().equals(LuaReferences.TAG)) throw new LuaError("Reference construction is not available to Lua");
                    object.put(checkString(key.tojstring()), item);
                } else if (key.type() == LuaValue.TNUMBER && key.isint() && key.toint() >= 1) {
                    array.put(key.toint(), item);
                } else {
                    throw new LuaError("Data keys must be strings or positive integer indices");
                }
            }
            if (!array.isEmpty()) {
                if (!object.isEmpty() || array.lastKey() != array.size()) {
                    throw new LuaError("Arrays must be dense and cannot mix string keys");
                }
                JsonArray result = new JsonArray();
                array.values().forEach(result::add);
                return result;
            }
            // Empty tables mean objects in this provisional protocol.
            JsonObject result = new JsonObject();
            object.forEach(result::add);
            return result;
        } finally {
            budget.tables.remove(table);
        }
    }

    private static String checkString(String value) {
        if (value.length() > MAX_STRING_CHARS) throw new LuaError("Data string is too long");
        return value;
    }

    private static double checkNumber(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > 9_007_199_254_740_991D) {
            throw new LuaError("Number is outside the protocol range");
        }
        return value;
    }

    private static final class ValueBudget {
        private int nodes;
        private final IdentityHashMap<LuaTable, Boolean> tables = new IdentityHashMap<>();

        private void visit(int depth) {
            if (++nodes > MAX_VALUE_NODES || depth > MAX_VALUE_DEPTH) {
                throw new LuaError("Data conversion budget exhausted");
            }
        }
    }

    private static final class BudgetDebugLib extends DebugLib {
        private final LuaBudget root;
        private int depth;

        private BudgetDebugLib(LuaBudget root) {
            this.root = root;
        }

        @Override
        public void onInstruction(int pc, Varargs values, int top) {
            root.instruction();
            super.onInstruction(pc, values, top);
        }

        @Override
        public void onCall(LuaFunction function) {
            enter();
            super.onCall(function);
        }

        @Override
        public void onCall(LuaClosure closure, Varargs args, LuaValue[] stack) {
            enter();
            super.onCall(closure, args, stack);
        }

        private void enter() {
            if (++depth > 128) throw new LuaError("Call depth limit exhausted");
        }

        @Override
        public void onReturn() {
            depth--;
            super.onReturn();
        }
    }
}
