package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.nio.file.*;
import static com.ktkps.tobattle.acceptance.Checks.*;
import static com.ktkps.tobattle.acceptance.BattleFixture.*;

public final class PlatformAcceptance {
    public static void main(String[] args) throws Exception {
        Path project = Path.of(args[0]); var checks = new Checks();
        var resources = new PackResources(project.resolve("src/main/datapack"));
        var content = MinecraftBattleContent.load(resources);
        checks.run("resources: all shipped Lua modules and bindings", () -> new LuaEffectRuntime().validate(content));
        checks.run("resources: every shipped setup starts the actual kernel", () -> {
            for (var deck : MinecraftBattleDecks.loadAll(resources, content).values()) {
                try (var battle = new BattleFixture(content, deck.cards().subList(0, 6), deck.cards().subList(0, 6), 1)) {
                    equal(Battle.Stage.ACTIVE, battle.view(A).stage());
                }
                var battle = new Battle(content, new LuaEffectRuntime(), new Battle.Participant(A, deck.hero(), deck.cards()), new Battle.Participant(B, deck.hero(), deck.cards()), 12345);
                equal(Battle.Stage.ACTIVE, battle.view(A).stage()); battle.close();
            }
        });
        ResourceTests.run(checks, project, content);
        KernelTests.run(checks, content);
        CompositionTests.run(checks, content);
        com.ktkps.tobattle.client.ClientModelAcceptance.run(checks, content);
        for (var definition : content.cards().values().stream().filter(c -> c.id().startsWith("tobattle_catalog:") || c.id().startsWith("tobattle_lab:"))
                .sorted(java.util.Comparator.comparing(CardDefinition::id)).toList()) {
            checks.run("content execution: " + definition.id(), () -> {
                try (var f = new BattleFixture(content, java.util.List.of(definition.id(), "tobattle_lab:chronicle"), java.util.List.of("tobattle_catalog:useless"), 20)) {
                    f.play(A, "tobattle_lab:chronicle"); f.end(); f.play(B, "tobattle_catalog:useless"); f.end();
                    f.play(A, definition.id()); f.resolveChoices();
                    for (int turn = 0; turn < 3 && f.view(A).stage() == Battle.Stage.ACTIVE; turn++) { f.end(); f.resolveChoices(); }
                    check(f.view(A).stage() != Battle.Stage.FAULTED, "Content caused FAULTED");
                }
            });
        }
        checks.finish(Path.of(args[1]));
    }
}
