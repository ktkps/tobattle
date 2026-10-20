package com.ktkps.tobattle.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Loads the selected setup deck using normal datapack priority; the battle pins its resulting cards. */
public final class MinecraftBattleDecks {
    public record Deck(String hero, List<String> cards) {
        public Deck { cards = List.copyOf(cards); }
    }
    private MinecraftBattleDecks() {}

    /** Validate every winning setup resource before admitting a new battle. */
    public static java.util.Map<ResourceLocation, Deck> loadAll(ResourceManager manager, BattleContent content) throws IOException {
        var files = manager.listResources("tobattle/decks", id -> id.getPath().endsWith(".json"));
        if (files.size() > 256) throw new IllegalArgumentException("Too many setup decks");
        var decks = new java.util.LinkedHashMap<ResourceLocation, Deck>();
        for (var file : files.keySet().stream().sorted().toList()) {
            String path = file.getPath();
            var id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(), path.substring("tobattle/decks/".length(), path.length() - 5));
            decks.put(id, load(manager, content, id));
        }
        return java.util.Collections.unmodifiableMap(decks);
    }

    public static Deck load(ResourceManager manager, BattleContent content, ResourceLocation id) throws IOException {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "tobattle/decks/" + id.getPath() + ".json");
        var resource = manager.getResource(file).orElseThrow(() -> new IllegalArgumentException("Missing deck: " + id));
        try (var reader = resource.openAsReader()) {
            StringBuilder text = new StringBuilder();
            char[] buffer = new char[2048];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                if (text.length() + count > 65_536) throw new IllegalArgumentException("Deck resource too large");
                text.append(buffer, 0, count);
            }
            var json = JsonParser.parseString(text.toString()).getAsJsonObject();
            if (!json.keySet().equals(Set.of("schema", "hero", "cards"))) throw new IllegalArgumentException("Invalid deck fields");
            var schema = json.get("schema").getAsJsonPrimitive();
            if (!schema.isNumber() || schema.getAsBigDecimal().intValueExact() != 1) throw new IllegalArgumentException("Unsupported deck schema");
            String hero = reference(json.get("hero"));
            if (content.card(hero).type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Deck hero must be a hero card");
            var entries = json.getAsJsonArray("cards");
            if (entries.size() < 6 || entries.size() > 200) throw new IllegalArgumentException("Development deck needs 6..200 cards");
            List<String> cards = new ArrayList<>();
            for (JsonElement entry : entries) {
                String card = reference(entry);
                content.card(card);
                cards.add(card);
            }
            return new Deck(hero, cards);
        } catch (RuntimeException failure) { throw new IllegalArgumentException(file + ": " + failure.getMessage(), failure); }
    }
    private static String reference(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected card ID");
        String id = value.getAsString();
        CardDefinition.requireId(id);
        return id;
    }
}
