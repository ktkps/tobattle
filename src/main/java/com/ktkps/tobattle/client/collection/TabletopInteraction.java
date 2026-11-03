package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.BoardGeometry.Pose;
import com.ktkps.tobattle.scene.SceneMotion;
import java.util.*;

/** Legacy tabletop gestures projected over confirmed ownership. A full gesture produces one DROP result. */
public final class TabletopInteraction {
    public enum Press { NONE, TAKEN, TITLE, MENU }
    private final ClientCollection model;
    private final List<CardCollection.Pick> picks = new ArrayList<>();
    private final Map<UUID, Long> depth = new HashMap<>();
    private UUID source, copy, request, selected;
    private boolean ribbon, dragging;
    private double pressX, pressY, mouseX, mouseY, gripX, gripY;
    private long pressed, previous, order;
    private int width = 640, height = 360;
    private Object publication;
    public TabletopInteraction(ClientCollection model) { this.model = model; }
    public UUID selected() { return selected; }
    public boolean dragging() { return dragging; }
    public boolean awaiting() { return request != null; }
    public boolean gesturing() { return source != null; }
    public CardCollection.Pile pile(UUID id) { return model.update().collection().piles().stream().filter(p -> p.id().equals(id)).findFirst().orElse(null); }
    public CardCollection.Pile inspected() { return pile(model.update().collection().inspected()); }
    public TabletopInspector inspector() { var p = inspected(); return new TabletopInspector(width - 96, model.update().administrator()?82:8, 88, height - 8, p == null ? 0 : visible(p).size()); }
    public void resize(int width, int height) { this.width = width; this.height = height; }
    public double x(Pose p) { return (width - 104) / 2.0 + p.x() * 3.6; }
    public double y(Pose p) { return height / 2.0 + p.y() * 3.6; }
    public Pose point(double x, double y) { return new Pose(Math.clamp((x - (width - 104) / 2.0) / 3.6, -500, 500), Math.clamp((y - height / 2.0) / 3.6, -500, 500), 0); }
    public SceneMotion.Bounds bounds() { return new SceneMotion.Bounds(Math.clamp((width - 120) / 7.2, 16, 500), Math.clamp((height - 28) / 7.2, 16, 500)); }
    public Pose bound(Pose pose) { return SceneMotion.bound(pose, SceneMotion.Shape.CARD, bounds()); }
    public List<CardCollection.Copy> held() {
        List<CardCollection.Copy> result = new ArrayList<>();
        for (var pick : picks) {
            var p = pile(pick.pile()); if (p == null) return List.of();
            if (pick.copy() == null) result.addAll(p.cards());
            else { var c = p.cards().stream().filter(card -> card.id().equals(pick.copy())).findFirst(); if (c.isEmpty()) return List.of(); result.add(c.get()); }
        }
        return result;
    }
    public List<CardCollection.Copy> visible(CardCollection.Pile p) {
        if (picks.isEmpty()) return p.cards();
        Set<UUID> hidden = new HashSet<>(); held().forEach(c -> hidden.add(c.id()));
        return p.cards().stream().filter(c -> !hidden.contains(c.id())).toList();
    }
    public List<CardCollection.Pile> piles() {
        return model.update().collection().piles().stream().sorted(Comparator.comparingLong(p -> depth.getOrDefault(p.id(), 0L))).toList();
    }
    public CardCollection.Pile hit(double x, double y) {
        var candidates = piles();
        for (int index = candidates.size() - 1; index >= 0; index--) {
            var p = candidates.get(index); var cards = visible(p);
            if (p.id().equals(model.update().collection().inspected()) || cards.isEmpty()) continue;
            var pose = model.body(cards.getLast()).pose(); double rad = Math.toRadians(pose.angle());
            double dx = x - x(pose), dy = y - y(pose);
            if (Math.abs(dx * Math.cos(rad) + dy * Math.sin(rad)) <= 36 && Math.abs(-dx * Math.sin(rad) + dy * Math.cos(rad)) <= 50) return p;
        }
        return null;
    }
    public void tick(long now) {
        if (model.update() != publication) {
            publication = model.update();
            if (request != null && request.equals(model.update().request())) reset();
            else if (source != null && (pile(source) == null || dragging && held().isEmpty())) cancel();
        }
        for (var p : model.update().collection().piles()) for (var c : p.cards()) {
            var body = model.body(c); body.bounds(bounds());
            if (!body.captured && !body.flying && !p.id().equals(model.update().collection().inspected())) body.place(bound(body.pose()));
        }
        if (source != null && !dragging && !awaiting() && !ribbon && now - pressed >= 300_000_000L) begin(true, now);
    }
    /** Poll the pointer each frame: a secondary click can stop Minecraft's left-button drag callbacks. */
    public void tick(long now, double x, double y) { move(x,y,now); tick(now); }
    public CardCollection.Copy hovered(double x, double y) {
        var inspected=inspected(); var tray=inspector();
        if(inspected!=null && tray.contains(x,y)) {
            int at=tray.cardAt(x,y);var cards=visible(inspected);
            return at>=0 && at<cards.size()?cards.get(at):null;
        }
        var p=hit(x,y);return p==null?null:visible(p).getLast();
    }
    public Press press(double x, double y, int button, long now) {
        mouseX = x; mouseY = y;
        if (model.busy() || awaiting()) return Press.TAKEN;
        if (button == 1 && dragging) { gather(x, y); return Press.TAKEN; }
        if (source != null) return Press.TAKEN;
        var inspected = inspected(); var tray = inspector();
        if (inspected != null && tray.contains(x, y)) {
            var cards = visible(inspected); int at = tray.cardAt(x, y);
            if (tray.ribbon(x, y)) {
                selected = inspected.id(); if (button == 1) return Press.MENU;
                if (button == 0) { prepare(inspected, null, true, x, y, now); return Press.TAKEN; }
            } else if (button == 0 && at >= 0 && at < cards.size()) { prepare(inspected, cards.get(at).id(), false, x, y, now); return Press.TAKEN; }
            return Press.TAKEN;
        }
        var target = hit(x, y); if (target == null) return Press.NONE;
        selected = target.id();
        if (button == 1) return Press.MENU;
        if (button != 0) return Press.NONE;
        depth.put(target.id(), ++order); var cards = visible(target);
        prepare(target, cards.size() == 1 ? cards.getFirst().id() : null, false, x, y, now);
        if (cards.size() == 1) begin(false, now);
        return Press.TAKEN;
    }
    private void prepare(CardCollection.Pile p, UUID card, boolean ribbon, double x, double y, long now) {
        source = selected = p.id(); copy = card; this.ribbon = ribbon; pressX = x; pressY = y; pressed = previous = now;
    }
    private void begin(boolean whole, long now) {
        var p = pile(source); if (p == null) { reset(); return; }
        if (ribbon) whole = true;
        UUID card = copy == null ? p.cards().getLast().id() : copy;
        picks.add(new CardCollection.Pick(p.id(), whole ? null : card)); dragging = true;
        var body = model.body(held().getLast());
        // A lifted top card is centred under the pointer. A whole pile/single preserves the original grip.
        boolean onFelt = !p.id().equals(model.update().collection().inspected());
        gripX = onFelt && (whole || p.cards().size() == 1) ? pressX - x(body.pose()) : 0;
        gripY = onFelt && (whole || p.cards().size() == 1) ? pressY - y(body.pose()) : 0;
        body.grab(); previous = now;
    }
    public void move(double x, double y, long now) {
        mouseX = x; mouseY = y;
        if (source == null || awaiting()) return;
        if (!dragging && Math.hypot(x - pressX, y - pressY) >= 4) begin(ribbon, now);
        if (!dragging || held().isEmpty()) return;
        var body = model.body(held().getLast()); body.drag(point(x - gripX, y - gripY), Math.max(.001, (now - previous) / 1e9)); previous = now;
    }
    private void gather(double x, double y) {
        if (picks.size() >= CardCollection.MAX_GESTURE_PICKS) return;
        CardCollection.Copy card = null; UUID pileId = null;
        var inspected = inspected(); var tray = inspector();
        if (inspected != null && tray.contains(x, y)) {
            int at = tray.cardAt(x, y); var cards = visible(inspected);
            if (at >= 0 && at < cards.size()) { card = cards.get(at); pileId = inspected.id(); }
        } else {
            var target = hit(x, y); if (target != null) { card = visible(target).getLast(); pileId = target.id(); }
        }
        if (card != null) picks.addFirst(new CardCollection.Pick(pileId, card.id()));
    }
    public Press release(double x, double y, int button, long now) {
        if (button != 0 || source == null || awaiting()) return Press.NONE;
        if (!dragging) { boolean title = ribbon && inspector().ribbon(x, y); reset(); return title ? Press.TITLE : Press.TAKEN; }
        move(x, y, now); var cards = held(); if (cards.isEmpty()) { cancel(); return Press.TAKEN; }
        var body = model.body(cards.getLast()); var tray = inspector(); var inspected = inspected();
        UUID target; int index = -1; boolean inspect = false; Pose pose;
        // Keep the original pile identity when it is entirely held; otherwise allocate a new destination.
        var original = pile(source); Set<UUID> ids = new HashSet<>(); cards.forEach(c -> ids.add(c.id()));
        target = original.cards().stream().allMatch(c -> ids.contains(c.id())) ? original.id() : UUID.randomUUID();
        if (tray.contains(x, y) && cards.size() >= 2 && (inspected == null || tray.ribbon(x, y))) {
            inspect = true; pose = bound(point(tray.x() - 68, tray.y() + 90)); body.place(pose);
        } else if (tray.contains(x, y) && !tray.ribbon(x,y) && inspected != null) {
            target = inspected.id(); index = tray.insertAt(y); inspect = true; pose = inspected.pose(); body.place(pose);
        } else {
            var hit = hit(x, y);
            if (hit != null) { target = hit.id(); pose = hit.pose(); body.place(pose); }
            else pose = bound(body.release());
        }
        request = model.drop(List.copyOf(picks), target, index, pose, inspect);
        if (request == null) cancel();
        return Press.TAKEN;
    }
    public void cancel() {
        for (var pick : picks) { var p = pile(pick.pile()); if (p != null) for (var c : p.cards()) model.body(c).place(bound(p.pose())); }
        reset();
    }
    private void reset() { source = copy = request = null; dragging = ribbon = false; picks.clear(); }
}
