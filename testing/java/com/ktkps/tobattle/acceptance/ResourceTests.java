package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import com.google.gson.JsonParser;
import java.nio.file.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

final class ResourceTests {
    static void run(Checks c, Path project, BattleContent content) {
        c.run("loader: unsupported API has card path", () -> {
            var pack = new PackResources(project.resolve("testing/fixtures"));
            var card = JsonParser.parseString(Files.readString(project.resolve("testing/fixtures/data/tobattle/tobattle/cards/angry_pig.json"))).getAsJsonObject();
            card.addProperty("api", 999); pack.put("tobattle:tobattle/cards/angry_pig.json", card.toString());
            rejects(() -> MinecraftBattleContent.load(pack), "angry_pig.json: Unsupported author API");
        });
        c.run("loader: unknown JSON field rejected", () -> {
            var pack = new PackResources(project.resolve("testing/fixtures"));
            pack.put("test:tobattle/cards/bad.json", "{\"schema\":1,\"unknown\":true}");
            rejects(() -> MinecraftBattleContent.load(pack), "Unknown card definition field");
        });
        c.run("loader: missing hook resource fails before battle", () -> {
            var pack = new PackResources(project.resolve("testing/fixtures")); pack.remove("tobattle:tobattle/scripts/entry_attack.lua");
            rejects(() -> MinecraftBattleContent.load(pack), "Missing Lua resource");
        });
        c.run("loader: every deck reference is validated", () -> {
            var pack = new PackResources(project.resolve("testing/fixtures"));
            pack.put("test:tobattle/decks/bad.json", "{\"schema\":1,\"hero\":\"tobattle_lab:hero\",\"cards\":[\"test:missing\",\"test:missing\",\"test:missing\",\"test:missing\",\"test:missing\",\"test:missing\"]}");
            rejects(() -> MinecraftBattleDecks.loadAll(pack, content), "Unknown card: test:missing");
        });
        c.run("loader: optional deck value is strict and does not require a separate weight", () -> {
            var pack=new PackResources(project.resolve("testing/fixtures"));
            var json=JsonParser.parseString(Files.readString(project.resolve("testing/fixtures/data/tobattle_catalog/tobattle/decks/starter.json"))).getAsJsonObject();
            for(String invalid:java.util.List.of("0","101","1.5","null","true","\"30\"")){
                json.add("value",JsonParser.parseString(invalid));pack.put("test:tobattle/decks/value.json",json.toString());
                rejects(()->MinecraftBattleDecks.load(pack,content,net.minecraft.resources.ResourceLocation.parse("test:value")),"value.json");
            }
            json.addProperty("value",30);pack.put("test:tobattle/decks/value.json",json.toString());
            equal(30,MinecraftBattleDecks.load(pack,content,net.minecraft.resources.ResourceLocation.parse("test:value")).value());
            json.remove("value");pack.put("test:tobattle/decks/value.json",json.toString());
            equal(null,MinecraftBattleDecks.load(pack,content,net.minecraft.resources.ResourceLocation.parse("test:value")).value());
        });
        c.run("Lua: incompatible API rejected", () -> rejects(() -> BattleFixture.withScript(content, "test:bad_version", "return {api_version=999,run=function(c) return api.finish() end}"), "Unsupported author API"));
        c.run("Lua: declared dynamic dependency rejected", () -> rejects(() -> BattleFixture.withScript(content, "test:bad_ref", "return {requires={definitions={'test:absent'}},run=function(c) return api.finish() end}"), "test:absent"));
        c.run("Lua: syntax error diagnosed", () -> rejects(() -> BattleFixture.withScript(content, "test:bad_lua", "return function("), "test:bad_lua"));
        c.run("Lua: module handler must be function", () -> rejects(() -> BattleFixture.withScript(content, "test:bad_handler", "return {run=function(c) return api.finish() end,handlers={bad=3}}"), "function"));
    }
}
