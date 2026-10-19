package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Screen layout and reversible camera transform, with no combat decisions. */
final class TableLayout {
    static final double WIDTH = 1000, HEIGHT = 700;
    record Box(double x, double y, double width, double height) {
        boolean contains(double px, double py) { return px >= x && py >= y && px < x + width && py < y + height; }
        double centerX() { return x + width / 2; }
        double centerY() { return y + height / 2; }
    }
    static final Box FIELD = new Box(145, 95, 710, 420);
    static final Box SACRIFICE = new Box(865, 535, 120, 105);
    record ZoneBox(Battle.Zone zone, UUID owner, Box box, String title, int count) {}
    record Slot(ClientBattleState.CardObject object, double x, double y, double width, double height, double angle) {}
    private final ClientBattleState model;
    private final UUID viewer;
    private final boolean reversed;
    private final double scale;
    TableLayout(ClientBattleState model, UUID viewer, double zoom) {
        this.model = model; this.viewer = viewer; reversed = model.view() != null && model.view().reversed(); scale = 1.5 * zoom;
    }
    double scale() { return scale; }
    double screenAngle(double angle) { return angle + (reversed ? 180 : 0); }
    BoardGeometry.Pose boardPose(double x, double y, double angle) {
        double sign = reversed ? -1 : 1;
        return new BoardGeometry.Pose(Math.clamp(sign * (x - FIELD.centerX()) / scale, -512, 512),
                Math.clamp(sign * (y - FIELD.centerY()) / scale, -512, 512), angle);
    }
    double boardX(double x) { return Math.clamp(x, FIELD.x + BoardGeometry.WIDTH * scale / 2, FIELD.x + FIELD.width - BoardGeometry.WIDTH * scale / 2); }
    double boardY(double y) { return Math.clamp(y, FIELD.y + BoardGeometry.HEIGHT * scale / 2, FIELD.y + FIELD.height - BoardGeometry.HEIGHT * scale / 2); }
    List<ZoneBox> zones() {
        UUID enemy = model.cards().values().stream().map(ClientBattleState.CardObject::shown).filter(card -> card != null && !card.controller().equals(viewer))
                .map(Battle.CardView::controller).findFirst().orElse(viewer);
        return List.of(zone(Battle.Zone.DRAW, enemy, 100, "Добор противника"), zone(Battle.Zone.DISCARD, enemy, 185, "Сброс противника"),
                zone(Battle.Zone.ASH, null, 280, "Общий пепел"), zone(Battle.Zone.DISCARD, viewer, 375, "Ваш сброс"), zone(Battle.Zone.DRAW, viewer, 460, "Ваш добор"));
    }
    private ZoneBox zone(Battle.Zone zone, UUID owner, double y, String title) {
        return new ZoneBox(zone, owner, new Box(20, y, 105, 65), title, cards(zone, owner).size());
    }
    List<ClientBattleState.CardObject> cards(Battle.Zone zone, UUID owner) {
        return model.cards().values().stream().filter(object -> object.shown != null && object.shown.zone() == zone
                && (owner == null || object.shown.controller().equals(owner))).toList();
    }
    List<Slot> slots(ZoneBox inspected, int page) {
        List<Slot> slots = new ArrayList<>();
        double sign = reversed ? -1 : 1;
        for (var object : cards(Battle.Zone.PLAY_AREA, null)) {
            var pose = object.shown.pose();
            slots.add(new Slot(object, FIELD.centerX() + sign * pose.x() * scale, FIELD.centerY() + sign * pose.y() * scale,
                    BoardGeometry.WIDTH * scale, BoardGeometry.HEIGHT * scale, screenAngle(pose.angle())));
        }
        hand(slots, cards(Battle.Zone.HAND, viewer), false);
        List<ClientBattleState.CardObject> enemyHand = model.cards().values().stream().filter(object -> object.shown != null
                && object.shown.zone() == Battle.Zone.HAND && !object.shown.controller().equals(viewer)).toList();
        hand(slots, enemyHand, true);
        for (ZoneBox zone : zones()) {
            List<ClientBattleState.CardObject> pile = cards(zone.zone, zone.owner);
            if (inspected != null && inspected.zone == zone.zone && java.util.Objects.equals(inspected.owner, zone.owner)) {
                int from = Math.min(page * 18, pile.size());
                for (int index = from; index < Math.min(from + 18, pile.size()); index++) {
                    int slot = index - from;
                    slots.add(new Slot(pile.get(index), 205 + slot % 6 * 118, 178 + slot / 6 * 120, 72, 104, 0));
                }
            } else {
                for (int index = Math.max(0, pile.size() - 3); index < pile.size(); index++) {
                    slots.add(new Slot(pile.get(index), zone.box.centerX() + index % 3 * 3, zone.box.centerY() + 8 - index % 3 * 2, 25, 36, 0));
                }
            }
        }
        return slots;
    }
    private static void hand(List<Slot> slots, List<ClientBattleState.CardObject> cards, boolean enemy) {
        double spacing = cards.size() <= 1 ? 0 : Math.min(enemy ? 36 : 70, 650.0 / (cards.size() - 1));
        for (int index = 0; index < cards.size(); index++) {
            slots.add(new Slot(cards.get(index), 500 + (index - (cards.size() - 1) / 2.0) * spacing,
                    enemy ? 48 : 610, enemy ? 30 : 66, enemy ? 44 : 96, enemy ? 180 : 0));
        }
    }
    static boolean hit(ClientBattleState.CardObject object, double x, double y) {
        double radians = Math.toRadians(object.angle), c = Math.cos(radians), s = Math.sin(radians);
        double dx = x - object.x, dy = y - object.y;
        return Math.abs(dx * c + dy * s) <= object.width / 2 && Math.abs(-dx * s + dy * c) <= object.height / 2;
    }
}
