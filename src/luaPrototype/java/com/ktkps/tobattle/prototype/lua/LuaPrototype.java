package com.ktkps.tobattle.prototype.lua;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/** Console transcript player. Replies are supplied fixtures, not a second battle engine. */
public final class LuaPrototype {
    private static final Pattern RESOURCE = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");

    private LuaPrototype() {}

    public static void main(String[] args) throws IOException {
        Path pack = Path.of(args.length > 0 ? args[0] : "examples/lua-prototype/pack").toRealPath();
        String cardId = args.length > 1 ? args[1] : "tobattle_prototype:draw_choose_cost";
        Path exchange = Path.of(args.length > 2 ? args[2] : "examples/lua-prototype/replies/draw_choose_cost.json");
        long limit = args.length > 3 ? Long.parseLong(args[3]) : 50_000;

        JsonObject card = readObject(resource(pack, cardId, "cards", ".json"));
        if (card.get("schema").getAsInt() != 1) throw new IllegalArgumentException("Unsupported example schema");
        String scriptId = card.get("script").getAsString();
        Path script = resource(pack, scriptId, "scripts", ".lua");
        if (Files.size(script) > 65_536) throw new IllegalArgumentException("Example script exceeds 64 KiB");
        JsonObject replies = readObject(exchange);

        System.out.println("EXPERIMENT: isolated numeric model; other action receipts are supplied; Minecraft is not loaded.");
        System.out.println("CARD " + cardId + " -> SCRIPT " + scriptId);
        LuaBehaviorTranscript.play(scriptId, Files.readString(script, StandardCharsets.UTF_8), replies, limit);
    }

    private static JsonObject readObject(Path path) throws IOException {
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Path resource(Path pack, String id, String kind, String extension) throws IOException {
        if (!RESOURCE.matcher(id).matches()) throw new IllegalArgumentException("Invalid resource ID: " + id);
        String[] parts = id.split(":", 2);
        for (String segment : parts[1].split("/")) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                throw new IllegalArgumentException("Invalid path segment in: " + id);
            }
        }
        Path path = pack.resolve("data").resolve(parts[0]).resolve("tobattle").resolve(kind)
                .resolve(parts[1] + extension).toRealPath();
        if (!path.startsWith(pack)) throw new IllegalArgumentException("Resource escapes example pack: " + id);
        return path;
    }
}
