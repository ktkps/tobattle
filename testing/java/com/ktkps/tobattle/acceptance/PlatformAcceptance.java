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
        var resources = new PackResources(project.resolve("testing/fixtures"));
        var content = MinecraftBattleContent.load(resources);
        StandardDatapackAcceptance.run(checks);
        checks.run("inventory cards: face-on miniature transforms",()->{
            for(String item:new String[]{"card","deck"}){
                var model=com.google.gson.JsonParser.parseString(Files.readString(project.resolve("src/main/resources/assets/tobattle/models/item/"+item+".json"))).getAsJsonObject();
                var rotation=model.getAsJsonObject("display").getAsJsonObject("gui").getAsJsonArray("rotation");
                for(var angle:rotation)check(angle.getAsFloat()==0,"Inventory miniature is tilted away from the player");
            }
        });
        checks.run("resources: all shipped Lua modules and bindings", () -> new LuaEffectRuntime().validate(content));
        checks.run("resources: every shipped setup starts the actual kernel", () -> {
            for (var deck : MinecraftBattleDecks.loadAll(resources, content).values()) {
                try (var battle = new BattleFixture(content, deck.drawCards().subList(0, 6), deck.drawCards().subList(0, 6), 1)) {
                    equal(Battle.Stage.ACTIVE, battle.view(A).stage());
                }
                var battle = new Battle(content, new LuaEffectRuntime(), new Battle.Participant(A, deck.hero(), deck.drawCards()), new Battle.Participant(B, deck.hero(), deck.drawCards()), 12345);
                equal(Battle.Stage.MULLIGAN, battle.view(A).stage());
                equal(Battle.Status.APPLIED, battle.mulligan(A, false, battle.revision()).status());
                equal(Battle.Status.APPLIED, battle.mulligan(B, false, battle.revision()).status());
                equal(Battle.Stage.ACTIVE, battle.view(A).stage()); battle.close();
            }
        });
        com.ktkps.tobattle.client.render.AttackTargetLayoutAcceptance.run(checks);
        ResourceTests.run(checks, project, content);
        VerificationTests.run(checks,project);
        com.ktkps.tobattle.core.ContinuousAcceptance.run(checks,project);
        com.ktkps.tobattle.core.LifecycleContractsAcceptance.run(checks,project);
        com.ktkps.tobattle.core.CardDisplayAcceptance.run(checks,project);
        com.ktkps.tobattle.core.NewSetFoundationAcceptance.run(checks,project);
        com.ktkps.tobattle.core.ItemEquipmentAcceptance.run(checks,content);
        KernelTests.run(checks, content);
        CompositionTests.run(checks, content);
        CollectionTests.run(checks);
        AiTests.run(checks,content);
        FoilTests.run(checks,content);
        com.ktkps.tobattle.client.ClientModelAcceptance.run(checks, content);
        for (var definition : content.cards().values().stream().filter(c -> !c.tags().contains(CardDefinition.STARTING_HERO_TAG)&&(c.id().startsWith("tobattle_catalog:") || c.id().startsWith("tobattle_lab:")))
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
