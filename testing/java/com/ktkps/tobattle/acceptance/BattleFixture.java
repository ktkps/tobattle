package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

public final class BattleFixture implements AutoCloseable {
    public static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    public final Battle battle;
    public final List<Battle.Event> events = new ArrayList<>();
    public BattleFixture(BattleContent content, List<String> first, List<String> second, int tail) {
        var decks = OpeningTestDecks.prepare(deck(first, tail), deck(second, tail), 12345);
        battle = new Battle(content, new LuaEffectRuntime(), new Battle.Participant(A, "tobattle_lab:hero", decks.first()),
                new Battle.Participant(B, "tobattle_lab:hero", decks.second()), 12345);
        applied(battle.mulligan(A, false, battle.revision()));
        applied(battle.mulligan(B, false, battle.revision()));
    }
    public BattleFixture(BattleContent content, String... first) { this(content, List.of(first), List.of(), 20); }
    private static List<String> deck(List<String> hand, int tail) {
        var cards = new ArrayList<>(hand);
        while (cards.size() < 6) cards.add("tobattle:basic_energy");
        for (int i = 0; i < tail; i++) cards.add("tobattle:basic_energy"); return cards;
    }
    public Battle.View view(UUID actor) { return battle.view(actor); }
    public Battle.CardView card(UUID viewer, long id) { return view(viewer).cards().stream().filter(c -> c.id() == id).findFirst().orElseThrow(); }
    public long find(UUID actor, String definition, Battle.Zone zone) {
        return view(actor).cards().stream().filter(c -> c.controller().equals(actor) && definition.equals(c.visibleDefinition()) && c.zone() == zone).mapToLong(Battle.CardView::id).findFirst().orElseThrow(() -> new AssertionError("Missing " + definition + " in " + zone));
    }
    public Battle.Transition applied(Battle.Transition result) {
        events.addAll(result.events()); check(result.status() == Battle.Status.APPLIED, result.status() + ": " + result.reason()); return result;
    }
    public void play(UUID actor, String definition, long... targets) { play(actor, find(actor, definition, Battle.Zone.HAND), targets); }
    public void play(UUID actor, long card, long... targets) {
        applied(battle.play(actor, card, battle.revision()));
        if (view(actor).choice() != null) {
            var choice = view(actor).choice(); var selected = new ArrayList<Integer>();
            if (targets.length == 0) for (int i = 0; i < choice.minimum(); i++) selected.add(i);
            else for (long target : targets) selected.add(choice.options().stream().filter(option -> option.card() == target).findFirst().orElseThrow().index());
            applied(battle.choose(actor, choice.token(), battle.revision(), selected, false));
        }
        check(view(actor).stage() != Battle.Stage.FAULTED, "Battle faulted after play");
    }
    public void end() { applied(battle.endTurn(view(A).activePlayer(), battle.revision())); }
    public void equip(UUID actor,long item){applied(battle.reposition(actor,item,battle.revision(),card(actor,view(actor).hero()).pose()));check(card(actor,view(actor).hero()).visibleStats().weapon()==item,"Item did not equip");}
    public void playEquipped(UUID actor,String definition){play(actor,definition);equip(actor,find(actor,definition,Battle.Zone.PLAY_AREA));}
    public void resolveChoices() {
        for (int count = 0; battle.pending() != null && count < 16; count++) {
            var pending = battle.pending(); var choice = view(pending.actor()).choice();
            check(choice != null, "Unexpected technical wait");
            var selected = new ArrayList<Integer>(); for (int i = 0; i < choice.minimum(); i++) selected.add(i);
            applied(battle.choose(pending.actor(), pending.token(), battle.revision(), selected, false));
        }
        check(battle.pending() == null, "Choice loop");
    }
    public int heroHealth(UUID actor) { return card(actor, view(actor).hero()).visibleStats().health(); }
    public static CardDefinition spell(String id, String program) {
        return new CardDefinition(id,CardDefinition.Type.SPELL,0,0,0,0,CardDefinition.Departure.DEFAULT,java.util.Set.of("tobattle:melee"),id,"",Map.of(CardDefinition.Hook.PLAY, program),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true);
    }
    public static BattleContent withScript(BattleContent base, String id, String lua) {
        var cards = new LinkedHashMap<>(base.cards()); var programs = new LinkedHashMap<>(base.programs());
        programs.put(id, new BattleContent.Program(id, lua)); cards.put(id, spell(id, id));
        var result = new BattleContent(cards, programs); new LuaEffectRuntime().validate(result); return result;
    }
    @Override public void close() { battle.close(); }
}
