package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;
import java.util.function.DoubleConsumer;

/** Ordered presentation of recipient-filtered facts. Never executes a rule or changes confirmed state. */
public final class BattlePresentation {
    public static final class Card {
        public final long id;
        public final ClientBattleState.CardObject identity;
        public long stackOrder;
        public Battle.CardView shown;
        public float x, y, angle, width = 72, height = 100, burn, dissolve, flash, lungeX, lungeY, numberLife;
        public int healthDelta;
        public boolean placed, retired, inFlight;
        Card(long id, ClientBattleState.CardObject identity) { this.id = id; this.identity = identity; }
    }
    private record Step(Runnable enter, double seconds, DoubleConsumer sample, Runnable finish, long group) {
        Step(Runnable enter, double seconds, DoubleConsumer sample, Runnable finish) { this(enter, seconds, sample, finish, 0); }
    }
    private final ClientBattleState model;
    private final Map<Long, Card> cards = new LinkedHashMap<>();
    private final Deque<Step> steps = new ArrayDeque<>();
    private final BattleHistory history = new BattleHistory();
    private final UUID viewer;
    private UUID battle;
    private Battle.View shown;
    private Step active;
    private double elapsed;
    private long clock;
    private BattleLayout layout;
    private float turnBanner;
    private long nextOrder;
    public void raise(long id) { var card = cards.get(id); if (card != null) card.stackOrder = ++nextOrder; }
    public BattlePresentation(ClientBattleState model, UUID viewer) { this.model = model; this.viewer = viewer; }
    public UUID viewer() { return viewer; }
    public Battle.View view() { return shown; }
    public Collection<Card> cards() { return cards.values(); }
    public Card card(long id) { return cards.get(id); }
    public List<BattleHistory.Entry> actionHistory() { return history.entries(); }
    public boolean busy() { return active != null || !steps.isEmpty(); }
    public float turnBanner() { return turnBanner; }
    public void clear() { cards.clear(); steps.clear(); history.clear(); active = null; shown = null; battle = null; clock = 0; turnBanner = 0; }
    private Card object(long id) {
        return cards.computeIfAbsent(id, key -> { var card = new Card(key, model.cards().get(key)); card.stackOrder = ++nextOrder; return card; });
    }

    public void accept(BattleProtocol.Message message) {
        if (message.kind() == BattleProtocol.Kind.CLOSED) { clear(); return; }
        if (message.snapshot() == null) return;
        var snapshot = message.snapshot();
        if (!snapshot.id().equals(battle)) {
            clear(); battle = snapshot.id(); reconcile(snapshot); return;
        }
        boolean interrupted = message.facts().stream().anyMatch(fact -> fact.name().equals("battle_finished")
                && Set.of("SURRENDER", "DISCONNECT").contains(fact.values().getOrDefault("reason", "")));
        if (interrupted) {
            steps.clear(); active = null; cards.values().forEach(card -> card.lungeX = card.lungeY = 0);
            reconcile(snapshot); return;
        }
        // Revocation is immediate, even when older authorized animations are still queued.
        for (var incoming : snapshot.cards()) {
            var visual = cards.get(incoming.id());
            if (visual != null && incoming.face() == null && visual.shown != null) visual.shown = hidden(visual.shown);
        }
        for (var fact : message.facts()) schedule(fact, snapshot, message.facts());
        steps.add(new Step(() -> reconcile(snapshot), message.facts().isEmpty() ? 0 : .18, ignored -> {}, () -> {}));
    }
    private void append(Step step) {
        Step previous = steps.peekLast();
        if (step.group > 0 && previous != null && previous.group == step.group) {
            steps.removeLast();
            steps.addLast(new Step(() -> { previous.enter.run(); step.enter.run(); }, Math.max(previous.seconds, step.seconds),
                    progress -> { previous.sample.accept(progress); step.sample.accept(progress); },
                    () -> { previous.finish.run(); step.finish.run(); }, step.group));
        } else steps.addLast(step);
    }
    private static Battle.CardView hidden(Battle.CardView card) {
        return new Battle.CardView(card.id(), card.controller(), card.zone(), null, null, card.pose(), null, card.attackTarget());
    }
    private Battle.CardView permitted(Battle.CardView candidate) {
        // Terminal visible facts can outlive the snapshot, but hidden current identities cannot regain a face.
        var current = model.cards().get(candidate.id());
        if (current != null && current.confirmed() != null && current.confirmed().face() == null) return hidden(candidate);
        return candidate;
    }
    private void reconcile(Battle.View snapshot) {
        if (shown != null && shown.turn() != snapshot.turn()) turnBanner = 1;
        shown = snapshot;
        cards.values().forEach(card -> { card.retired = true; card.inFlight = false; card.burn = card.dissolve = 0; });
        for (var incoming : snapshot.cards()) {
            var visual = object(incoming.id()); visual.shown = permitted(incoming); visual.retired = false;
        }
    }
    private static long number(Map<String, String> values, String key) {
        try { return Long.parseLong(values.getOrDefault(key, "0")); } catch (NumberFormatException ignored) { return 0; }
    }
    private Battle.CardView illustration(long id, Battle.View snapshot, List<BattleProtocol.Fact> facts) {
        for (var fact : facts) if (fact.card() != null && fact.card().id() == id && fact.card().face() != null) return fact.card();
        for (var card : snapshot.cards()) if (card.id() == id) return card;
        var old = cards.get(id); return old == null ? null : old.shown;
    }
    private void schedule(BattleProtocol.Fact fact, Battle.View snapshot, List<BattleProtocol.Fact> facts) {
        long id = fact.card() == null ? number(fact.values(), "card") : fact.card().id();
        String name = fact.name();
        if (name.equals("attack_started")) {
            long attacker = number(fact.values(), "attacker"), target = number(fact.values(), "target");
            steps.add(new Step(() -> { recordHistory(fact); }, .18, progress -> {
                var source = cards.get(attacker); var victim = cards.get(target);
                if (source == null || victim == null) return;
                float t = (float)(1 - Math.pow(1 - progress, 3));
                source.lungeX = (victim.x - source.x) * .52f * t;
                source.lungeY = (victim.y - source.y) * .52f * t;
            }, () -> {}));
            return;
        }
        if (name.equals("attack_finished")) {
            long attacker = number(fact.values(), "attacker"); float[] origin = new float[2];
            steps.add(new Step(() -> { recordHistory(fact); var source = cards.get(attacker); if (source != null) { origin[0] = source.lungeX; origin[1] = source.lungeY; } }, .18,
                    progress -> { var source = cards.get(attacker); if (source != null) { source.lungeX = origin[0] * (float)(1 - progress); source.lungeY = origin[1] * (float)(1 - progress); } },
                    () -> { var source = cards.get(attacker); if (source != null) source.lungeX = source.lungeY = 0; }));
            return;
        }
        if (name.equals("stage_changed")) return;
        if (id == 0) {
            if (name.equals("fatigue")) steps.add(new Step(() -> {}, .24, ignored -> {}, () -> {}));
            return;
        }
        Battle.CardView picture = fact.card() != null ? fact.card() : fact.source() != null && fact.source().id() == id ? fact.source() : illustration(id, snapshot, facts);
        if (picture == null) return;
        boolean burn = name.equals("card_burned") || name.equals("card_departed") && fact.values().getOrDefault("to", "").equals("ASH");
        boolean drawn = name.equals("card_drawn"), played = name.equals("card_played");
        boolean departed = name.equals("card_departed");
        boolean destroyed = departed && fact.values().getOrDefault("to", "").equals("VOID");
        boolean changed = fact.card() != null;
        if (!burn && !drawn && !played && !departed && !changed) return;
        boolean health = name.equals("damage_applied") || name.equals("health_restored") || name.equals("card_changed") && fact.values().getOrDefault("property", "").equals("HEALTH");
        double duration = burn ? .72 : drawn ? .28 : played ? .28 : departed ? .25 : health ? .18 : 0;
        append(new Step(() -> {
            recordHistory(fact);
            Card visual = object(id);
            boolean existed = visual.shown != null;
            if (!burn) visual.shown = permitted(picture);
            else if (!existed) visual.shown = permitted(picture);
            visual.retired = false;
            if (drawn) {
                visual.shown = withZone(permitted(picture), Battle.Zone.HAND);
                if (layout != null && !visual.placed) {
                    var origin = layout.pile(Battle.Zone.DRAW, picture.controller().equals(viewer));
                    visual.x = origin.x(); visual.y = origin.y(); visual.angle = origin.angle(); visual.placed = true;
                }
                visual.inFlight = true;
            }
            if (played) {
                var pose = picture.pose();
                if (pose == null && layout != null && visual.placed) pose = layout.pose(visual.x, visual.y, visual.angle, snapshot.reversed());
                if (pose == null) pose = new com.ktkps.tobattle.core.BoardGeometry.Pose(0, picture.controller().equals(viewer) != snapshot.reversed() ? 55 : -55, 0);
                visual.shown = new Battle.CardView(picture.id(), picture.controller(), Battle.Zone.PLAY_AREA,
                        permitted(picture).visibleDefinition(), permitted(picture).visibleStats(), pose, permitted(picture).face(), null);
                visual.inFlight = true;
            }
            if (burn) {
                visual.inFlight = true;
                if (layout != null) { visual.x = Math.clamp(visual.x, 20, layout.width - 20); visual.y = Math.clamp(visual.y, 30, layout.height - 30); }
            }
            if (departed && !burn) {
                try { visual.shown = withZone(permitted(picture), Battle.Zone.valueOf(fact.values().getOrDefault("to", "VOID"))); }
                catch (IllegalArgumentException ignored) { visual.shown = permitted(picture); }
                visual.inFlight = true;
            }
            if (health) {
                visual.flash = 1;
                visual.healthDelta = name.equals("health_restored") ? (int)number(fact.values(), "amount") : (int)(number(fact.values(), "after") - number(fact.values(), "before"));
                visual.numberLife = .8f;
            }
        }, duration, progress -> { if (burn) object(id).burn = (float)progress; if (destroyed) object(id).dissolve = (float)progress; }, () -> {
            Card visual = object(id);
            if (burn) { visual.retired = true; visual.burn = 0; }
            if (destroyed) { visual.retired = true; visual.dissolve = 0; }
            visual.inFlight = false;
        }, health ? number(fact.values(), "group") : 0));
    }
    private static Battle.CardView withZone(Battle.CardView card, Battle.Zone zone) {
        return new Battle.CardView(card.id(), card.controller(), zone, card.visibleDefinition(), card.visibleStats(),
                zone == Battle.Zone.PLAY_AREA ? card.pose() : null, card.face(), card.attackTarget());
    }
    private void recordHistory(BattleProtocol.Fact fact) {
        history.accept(fact, id -> { var visual = cards.get(id); return visual == null ? null : visual.shown; });
    }

    public void update(BattleLayout layout, int hover, long dragged) {
        this.layout = layout;
        long now = System.nanoTime();
        double dt = clock == 0 ? 0 : Math.min(.1, (now - clock) / 1e9); clock = now;
        turnBanner = Math.max(0, turnBanner - (float)dt);
        double remaining = dt;
        for (int budget = 0; budget < 512; budget++) {
            if (active == null) {
                active = steps.pollFirst(); if (active == null) break;
                elapsed = 0; active.enter.run();
            }
            double use = Math.min(remaining, Math.max(0, active.seconds - elapsed));
            elapsed += use; remaining -= use;
            active.sample.accept(active.seconds == 0 ? 1 : Math.min(1, elapsed / active.seconds));
            if (elapsed < active.seconds) break;
            active.finish.run(); active = null;
        }
        if (shown == null) return;
        var own = hand(true); var enemy = hand(false);
        for (Card card : cards.values()) {
            card.numberLife = Math.max(0, card.numberLife - (float)dt);
            // One physical footprint in every zone, including capture and free flight.
            card.width = layout.cardWidth; card.height = layout.cardHeight;
            if (card.shown == null || card.retired || card.id == dragged || card.burn > 0 || card.dissolve > 0) continue;
            BattleLayout.Point target;
            boolean mine = card.shown.controller().equals(viewer);
            if (card.shown.zone() == Battle.Zone.HAND) {
                var hand = mine ? own : enemy; int index = hand.indexOf(card);
                target = layout.hand(Math.max(0, index), hand.size(), mine, mine ? hover : -1);
            } else if (card.shown.zone() == Battle.Zone.PLAY_AREA && card.shown.pose() != null) {
                target = layout.board(card.shown.pose(), shown.reversed());
            } else target = layout.pile(card.shown.zone(), mine);
            if (!card.placed) { card.x = target.x(); card.y = target.y(); card.angle = target.angle(); card.placed = true; }
            float t = (float)(1 - Math.exp(-dt * (card.shown.zone() == Battle.Zone.HAND ? 24 : 18)));
            card.x += (target.x() - card.x) * t; card.y += (target.y() - card.y) * t;
            float angle = (target.angle() - card.angle + 540) % 360 - 180;
            card.angle += angle * t;
            card.flash = Math.max(0, card.flash - (float)dt * 3);
        }
    }
    public List<Card> hand(boolean own) {
        return cards.values().stream().filter(card -> !card.retired && card.shown != null && card.shown.zone() == Battle.Zone.HAND
                && card.shown.controller().equals(viewer) == own).toList();
    }
    public List<Card> visibleCards() {
        return cards.values().stream().filter(card -> !card.retired && card.shown != null && (card.inFlight
                || card.shown.zone() == Battle.Zone.HAND || card.shown.zone() == Battle.Zone.PLAY_AREA)).toList();
    }
}
