package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;
import java.util.function.DoubleConsumer;

/** Stage-1 display bridge. Replaced by the scheduler/frame consumers in rebuild stages 3/4.
 * All card data belongs to ClientBattleState; this bridge retains visual timing and consumes the session movement owner. */
public final class BattlePresentation {
    public static final class Card {
        public final long id;
        public final ClientBattleState.CardObject identity;
        public long stackOrder;
        public float width = 72, height = 100, burn, dissolve, flash, numberLife;
        public final TableMovement.Body motion;
        public float x() {return motion.x();}
        public float y() {return motion.y();}
        public float angle() {return motion.angle();}
        public int healthDelta;
        public boolean retired, inFlight;
        public Battle.CardView shown() { return identity.displayed(); }
        Card(long id, ClientBattleState.CardObject identity, TableMovement.Body motion) { this.id = id; this.identity = Objects.requireNonNull(identity);this.motion=motion; }
    }
    private record Step(Runnable enter, double seconds, DoubleConsumer sample, Runnable finish, long group) {
        Step(Runnable enter, double seconds, DoubleConsumer sample, Runnable finish) { this(enter, seconds, sample, finish, 0); }
    }
    private final ClientBattleState model;
    private final TableMovement movement;
    private final Map<Long, Card> cards = new LinkedHashMap<>();
    private final Deque<Step> steps = new ArrayDeque<>();
    private final Set<Runnable> batches = new HashSet<>();
    private final UUID viewer;
    private UUID battle;
    private Step active;
    private double elapsed;
    private long clock;
    private BattleLayout layout;
    private float turnBanner;
    private long nextOrder;
    public void raise(long id) { var card = cards.get(id); if (card != null) card.stackOrder = ++nextOrder; }
    public BattlePresentation(ClientBattleState model, UUID viewer, TableMovement movement) { this.model = model; this.viewer = viewer;this.movement=movement; }
    public TableMovement movement() {return movement;}
    public UUID viewer() { return viewer; }
    public Battle.View view() { return model.displayedView(); }
    public Collection<Card> cards() { return cards.values(); }
    public Card card(long id) { return cards.get(id); }
    public List<BattleHistory.Entry> actionHistory() { return model.history().entries(); }
    public boolean busy() { return active != null || !steps.isEmpty(); }
    public float turnBanner() { return turnBanner; }
    private void discardQueue() {
        steps.clear(); active = null; batches.forEach(Runnable::run); batches.clear();
        cards.values().forEach(card -> { movement.endAnimation(card.id);card.burn = card.dissolve = 0; card.inFlight = false; });
    }
    public void clear() { discardQueue(); cards.clear(); battle = null; clock = 0; turnBanner = 0; }
    private Card object(long id) {
        return cards.computeIfAbsent(id, key -> { var card = new Card(key, model.cards().get(key),movement.body(key)); card.stackOrder = ++nextOrder; return card; });
    }
    public void recover() {
        discardQueue();
        if (model.view() != null) { battle = model.view().id(); reconcile(model.view()); }
    }
    public void accept(BattleProtocol.Message message) {
        if (message.kind() == BattleProtocol.Kind.CLOSED) { clear(); return; }
        if (message.snapshot() == null) return;
        var snapshot = message.snapshot();
        boolean interrupted = model.lastFacts().stream().anyMatch(change -> change.outcome() != null
                && Set.of("SURRENDER", "DISCONNECT").contains(change.outcome().reason()));
        if (!snapshot.id().equals(battle) || message.baseline() || interrupted || snapshot.stage() == Battle.Stage.FAULTED) {
            discardQueue(); battle = snapshot.id(); reconcile(snapshot); return;
        }
        var changes = model.lastFacts();
        if (changes.isEmpty() && !busy()) { reconcile(snapshot); return; }
        Runnable release = model.retain(changes, snapshot); batches.add(release);
        for (var change : changes) schedule(change);
        steps.add(new Step(() -> reconcile(snapshot), changes.isEmpty() ? 0 : .18, ignored -> {}, () -> {
            if (batches.remove(release)) release.run();
        }));
    }
    private void reconcile(Battle.View snapshot) {
        if (view() != null && view().turn() != snapshot.turn()) turnBanner = 1;
        model.displayBaseline(snapshot);
        cards.values().forEach(card -> { card.retired = true; card.inFlight = false; card.burn = card.dissolve = 0; });
        for (var incoming : snapshot.cards()) object(incoming.id()).retired = false;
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
    private void schedule(BattleChange change) {
        var trace = change.action();
        if (trace != null && trace.kind() == BattleChange.ActionKind.ATTACK
                && (change.kind() == BattleChange.Kind.ACTION_STARTED || change.kind() == BattleChange.Kind.ACTION_FINISHED)) {
            boolean starting = change.kind() == BattleChange.Kind.ACTION_STARTED;
            float[] displacement = new float[2];
            steps.add(new Step(() -> {
                var source=cards.get(trace.source());var target=cards.get(trace.target());
                if(source!=null){
                    if(starting && target!=null){displacement[0]=(target.x()-source.x())*.52f;displacement[1]=(target.y()-source.y())*.52f;}
                    else {var base=layout.board(source.motion.pose(),view().reversed());displacement[0]=source.x()-base.x();displacement[1]=source.y()-base.y();}
                    movement.animate(source.id);
                }
            }, .18, progress -> {
                float t=starting?(float)(1-Math.pow(1-progress,3)):(float)(1-progress);
                movement.offset(trace.source(),displacement[0]*t,displacement[1]*t);
            }, () -> {if(!starting)movement.endAnimation(trace.source());}));
            return;
        }
        var delta = change.card();
        boolean moved = change.kind() == BattleChange.Kind.CARD_MOVED;
        var destination = delta == null || delta.after() == null ? null : delta.after().zone();
        boolean burn = moved && destination == Battle.Zone.ASH;
        boolean destroyed = moved && destination == Battle.Zone.VOID;
        boolean health = change.health() != null && change.kind() != BattleChange.Kind.FATIGUE;
        double duration = burn ? .72 : moved ? destroyed ? .25 : .28 : health ? .18 : change.kind() == BattleChange.Kind.FATIGUE ? .24 : 0;
        append(new Step(() -> {
            model.beginDisplay(change);
            if (delta == null) return;
            var visual = object(delta.id());
            visual.retired = visual.shown() == null || visual.shown().zone() == Battle.Zone.VOID && !destroyed;
            visual.inFlight = moved;
            if (moved && delta.before() != null && !visual.motion.placed() && layout != null) {
                var zone = delta.before().zone(); boolean own = delta.before().controller().equals(viewer);
                var origin = zone == Battle.Zone.PLAY_AREA ? layout.board(delta.before().pose(), view().reversed()) : layout.pile(zone, own);
                movement.seed(visual.id,origin);
            }
            if(change.kind()==BattleChange.Kind.CARD_POSITIONED)movement.displayedPosition(visual.id);
            if(moved)movement.animate(visual.id);
            if (burn && layout != null) movement.clampForBurn(visual.id);
            if (health) {
                visual.flash = 1;
                visual.healthDelta = change.kind() == BattleChange.Kind.DAMAGE_APPLIED ? -change.health().amount()
                        : change.kind() == BattleChange.Kind.HEALTH_RESTORED ? change.health().amount() : change.health().after() - change.health().before();
                visual.numberLife = .8f;
            }
        }, duration, progress -> {
            if (delta != null && burn) object(delta.id()).burn = (float)progress;
            if (delta != null && destroyed) object(delta.id()).dissolve = (float)progress;
        }, () -> {
            model.finishDisplay(change);
            if (delta == null) return;
            var visual = object(delta.id()); visual.inFlight = false;
            if(moved)movement.endAnimation(visual.id);
            if (burn || destroyed) { visual.retired = true; visual.burn = visual.dissolve = 0; }
        }, health ? change.group() : 0));
    }
    public void update(BattleLayout layout, int hover, long dragged) {
        this.layout = layout;
        movement.project(layout,view()!=null && view().reversed());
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
        var shown = view();
        if (shown == null) return;
        var own = hand(true); var enemy = hand(false);
        for (Card card : cards.values()) {
            card.numberLife = Math.max(0, card.numberLife - (float)dt);
            // One physical footprint in every zone, including capture and free flight.
            card.width = layout.cardWidth; card.height = layout.cardHeight;
            if (card.shown() == null || card.retired || card.burn > 0 || card.dissolve > 0) continue;
            BattleLayout.Point target;
            boolean mine = card.shown().controller().equals(viewer);
            if (card.shown().zone() == Battle.Zone.HAND) {
                var hand = mine ? own : enemy; int index = hand.indexOf(card);
                target = layout.hand(Math.max(0, index), hand.size(), mine, mine ? hover : -1);
            } else if (card.shown().zone() == Battle.Zone.PLAY_AREA && card.shown().pose() != null) {
                target = layout.board(card.shown().pose(), shown.reversed());
            } else target = layout.pile(card.shown().zone(), mine);
            if(card.inFlight && card.burn==0 && card.dissolve==0)movement.animatedTarget(card.id,target,dt);
            else movement.layout(card.id,target,dt,card.shown().zone()==Battle.Zone.HAND);
            card.flash = Math.max(0, card.flash - (float)dt * 3);
        }
    }
    public void collect(long held) {
        cards.entrySet().removeIf(entry -> entry.getKey() != held && !movement.owns(entry.getKey()) && entry.getValue().retired
                && entry.getValue().identity.confirmed() == null && !model.retained(entry.getKey()));
        movement.collect(cards.keySet());
        model.collect(new HashSet<>(cards.keySet()));
    }
    public List<Card> hand(boolean own) {
        return cards.values().stream().filter(card -> !card.retired && card.shown() != null && card.shown().zone() == Battle.Zone.HAND
                && card.shown().controller().equals(viewer) == own).sorted(Comparator.comparingLong(card -> card.shown().zoneOrder())).toList();
    }
    public List<Card> visibleCards() {
        return cards.values().stream().filter(card -> !card.retired && card.shown() != null && (card.inFlight
                || card.shown().zone() == Battle.Zone.HAND || card.shown().zone() == Battle.Zone.PLAY_AREA)).toList();
    }
}
