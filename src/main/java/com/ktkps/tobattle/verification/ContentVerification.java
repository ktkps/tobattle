package com.ktkps.tobattle.verification;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Shared headless executor for the build and administrator commands. Never touches a world or inventory. */
public final class ContentVerification {
    public record Result(long seed, String first, String second, String outcome, int actions) {}
    private ContentVerification() {}

    public static Result simulate(ContentCatalog snapshot, long seed, BooleanSupplier cancelled) {
        return simulate(snapshot,seed,cancelled,ignored->{});
    }
    public static Result simulate(ContentCatalog snapshot, long seed, BooleanSupplier cancelled, java.util.function.Consumer<String> trace) {
        var decks = snapshot.collection().decks().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList();
        if (decks.isEmpty()) throw new IllegalArgumentException("No tobattle/decks definitions available for simulation");
        var random = new Random(seed);
        var first = decks.get(random.nextInt(decks.size()));
        var second = decks.get(random.nextInt(decks.size()));
        UUID a = new UUID(0, 1), b = new UUID(0, 2);
        var battle = new Battle(snapshot.collection().battle(), new LuaEffectRuntime(),
                new Battle.Participant(a, first.getValue().hero(), first.getValue().drawCards()),
                new Battle.Participant(b, second.getValue().hero(), second.getValue().drawCards()), seed);
        int actions = 0, plays = 0;
        boolean sacrificed=false;
        long turn = -1;
        try {
            trace.accept("seed="+seed+" first="+first.getKey()+" second="+second.getKey());
            requireApplied(battle.mulligan(a, false, battle.revision()));
            requireApplied(battle.mulligan(b, false, battle.revision()));
            while (actions++ < 2000) {
                if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) return new Result(seed, first.getKey(), second.getKey(), "CANCELLED", actions);
                var view = battle.view(a);
                if (view.stage() == Battle.Stage.FAULTED) throw new IllegalStateException("Battle FAULTED; seed=" + seed + ", action=" + actions);
                if (view.stage() == Battle.Stage.FINISHED) return new Result(seed, first.getKey(), second.getKey(), view.draw() ? "DRAW" : "FINISHED", actions);
                if (view.turn() > 100) break;
                if (view.turn() != turn) { turn = view.turn(); plays = 0; sacrificed=false; }
                var pending = battle.pending();
                Battle.Transition result;
                if (pending != null) {
                    var choice = battle.view(pending.actor()).choice();
                    if (choice == null) throw new IllegalStateException("Unsupported technical wait; seed=" + seed);
                    var options = new ArrayList<>(choice.options());
                    Collections.shuffle(options, random);
                    trace.accept("action="+actions+" CHOOSE actor="+pending.actor()+" selected="+options.stream().limit(choice.minimum()).map(Battle.ChoiceOption::index).toList());
                    result = battle.choose(pending.actor(), choice.token(), battle.revision(),
                            options.stream().limit(choice.minimum()).map(Battle.ChoiceOption::index).toList(), false);
                } else {
                    UUID actor = view.activePlayer();
                    var available = battle.availableActions(actor);
                    if (!available.plays().isEmpty() && plays < 16) {
                        plays++;
                        long card = available.plays().get(random.nextInt(available.plays().size()));
                        trace.accept("action="+actions+" PLAY actor="+actor+" card="+card+" revision="+battle.revision());
                        result = battle.play(actor, card, battle.revision());
                    } else if (!available.sacrifices().isEmpty() && !sacrificed) {
                        sacrificed=true;
                        long card=available.sacrifices().get(random.nextInt(available.sacrifices().size()));
                        trace.accept("action="+actions+" SACRIFICE actor="+actor+" card="+card);
                        result = battle.sacrifice(actor, card, battle.revision());
                    } else {trace.accept("action="+actions+" END_TURN actor="+actor+" revision="+battle.revision());result = battle.endTurn(actor, battle.revision());}
                }
                requireApplied(result);
                // Recipient projections must not expose a face/stat block for an unknown definition.
                for (var actor : List.of(a,b)) for (var card : battle.view(actor).cards())
                    if (card.visibleDefinition() == null && (card.face() != null || card.visibleStats() != null))
                        throw new IllegalStateException("Hidden card data leaked; seed=" + seed);
            }
            return new Result(seed, first.getKey(), second.getKey(), "LIMIT", actions);
        } finally { battle.close(); }
    }
    private static void requireApplied(Battle.Transition transition) {
        if (transition.status() != Battle.Status.APPLIED) throw new IllegalStateException(transition.status() + ": " + transition.reason());
    }
}
