package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol.*;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;

/** Plays permitted facts in order; it never calculates a game result. */
public final class BattleAnimator {
    private final ClientBattleState model;
    private final ArrayDeque<Message> queue = new ArrayDeque<>();
    private Message current;
    private Battle.View shownView;
    private int index, queuedFacts;
    private long nextAt;
    private long updatedAt;
    private UUID fatigueParticipant;
    private int fatigueAmount;
    private long fatigueUntil;
    BattleAnimator(ClientBattleState model) { this.model = model; }
    public Battle.View shownView() { return shownView; }
    public String fatigueNotice(UUID viewer) {
        if (fatigueParticipant == null || System.nanoTime() >= fatigueUntil) return "";
        return (viewer.equals(fatigueParticipant) ? "Усталость: " : "Усталость противника: ") + fatigueAmount + " урона";
    }
    public boolean busy() { return current != null || !queue.isEmpty() || System.nanoTime() < nextAt; }
    public boolean settled() {
        return !busy() && model.cards().values().stream().noneMatch(card -> card.shown == null && card.alpha > .02 || card.lunge > .02);
    }
    void accept(Message message, boolean reset) {
        if (reset) { reset(message.snapshot()); model.gesture.cancelled = true; return; }
        queue.addLast(message); queuedFacts += message.facts().size();
        if (queue.size() > 64 || queuedFacts > 8192) {
            reset(model.view()); model.presentationLost();
        }
    }
    public void advance(long now) {
        double dt = updatedAt == 0 ? .05 : Math.min(.1, (now - updatedAt) / 1e9);
        updatedAt = now;
        try { advanceFacts(now); }
        catch (RuntimeException failure) { if (model.view() != null) reset(model.view()); model.presentationLost(); }
        fade(dt);
    }
    private void advanceFacts(long now) {
        for (int work = 0; work < 128 && now >= nextAt; work++) {
            if (current == null) {
                current = queue.pollFirst(); index = 0;
                if (current == null) { model.collectRetired(); return; }
                queuedFacts -= current.facts().size();
            }
            if (index == current.facts().size()) { reconcile(current.snapshot()); current = null; continue; }
            Fact fact = current.facts().get(index++);
            long duration = apply(fact, now);
            // Consecutive members of one damage group share the visual impact.
            if (fact.name().equals("damage_applied")) {
                while (index < current.facts().size() && current.facts().get(index).name().equals("damage_applied")
                        && java.util.Objects.equals(fact.values().get("group"), current.facts().get(index).values().get("group"))) apply(current.facts().get(index++), now);
            }
            nextAt = now + duration * 1_000_000;
        }
    }
    private long apply(Fact fact, long now) {
        Map<String, String> values = fact.values();
        ClientBattleState.CardObject object = model.cards().get(id(values, "card"));
        if (fact.card() != null) { object = model.object(fact.card()); object.present(fact.card().zone() == Battle.Zone.VOID ? null : fact.card()); }
        switch (fact.name()) {
            case "fatigue" -> {
                fatigueParticipant = UUID.fromString(values.get("participant"));
                fatigueAmount = Integer.parseInt(values.get("amount"));
                fatigueUntil = now + 1_800_000_000L;
                return 300;
            }
            case "attack_started" -> {
                var attacker = model.cards().get(id(values, "attacker"));
                if (attacker != null) {
                    attacker.attackTo = model.cards().get(id(values, "target")); attacker.strike = 1;
                    if (attacker.shown != null) {
                        Battle.CardView card = attacker.shown;
                        attacker.present(new Battle.CardView(card.id(), card.controller(), card.zone(), card.visibleDefinition(), card.visibleStats(),
                                card.pose(), card.holder(), card.face(), null));
                    }
                }
                return 180;
            }
            case "attack_finished" -> {
                var attacker = model.cards().get(id(values, "attacker"));
                if (attacker != null) attacker.strike = 0;
                return 140;
            }
            case "damage_applied" -> {
                if (object != null && object.shown != null) { health(object, Integer.parseInt(values.get("after"))); object.flashUntil = now + 260_000_000; }
                return 160;
            }
            case "health_restored" -> {
                if (object != null && object.shown != null) health(object, object.shown.visibleStats().health() + Integer.parseInt(values.get("amount")));
                return 120;
            }
            case "weapon_worn" -> {
                if (object != null && object.shown != null && object.shown.visibleStats() != null) {
                    Battle.Stats stats = object.shown.visibleStats();
                    object.present(copy(object.shown, object.shown.zone(), object.shown.pose(), new Battle.Stats(
                            stats.type(), stats.attack(), stats.health(), stats.maximumHealth(), Integer.parseInt(values.get("durability")),
                            stats.attackAllowed(), stats.entryAttackAllowed(), stats.targetPriority(), stats.attackReady(), stats.attackSkipped())));
                    object.flashUntil = now + 260_000_000;
                }
                return 120;
            }
            case "card_moved" -> {
                if (object != null && object.shown != null) {
                    Battle.CardView card = object.shown;
                    object.present(copy(card, card.zone(), new BoardGeometry.Pose(Double.parseDouble(values.get("x")), Double.parseDouble(values.get("y")), Double.parseDouble(values.get("angle"))), card.visibleStats()));
                }
            }
            case "card_grabbed", "card_released" -> {
                if (object != null && object.shown != null) {
                    Battle.CardView card = object.shown;
                    object.present(new Battle.CardView(card.id(), card.controller(), card.zone(), card.visibleDefinition(), card.visibleStats(), card.pose(),
                            fact.name().equals("card_grabbed") ? java.util.UUID.fromString(values.get("actor")) : null, card.face(), card.attackTarget()));
                }
            }
            case "card_drawn" -> {
                if (object != null && object.shown != null) object.present(copy(object.shown, Battle.Zone.HAND, null, object.shown.visibleStats()));
            }
            case "card_entered_board", "card_summoned", "card_burned" -> { return 160; }
            case "card_departed" -> {
                if (object != null && object.shown != null) {
                    Battle.Zone zone = Battle.Zone.valueOf(values.get("to"));
                    object.present(zone == Battle.Zone.VOID ? null : copy(object.shown, zone, null, object.shown.visibleStats()));
                }
                return 160;
            }
            default -> { }
        }
        return 0;
    }
    private static void health(ClientBattleState.CardObject object, int health) {
        Battle.Stats stats = object.shown.visibleStats();
        object.present(copy(object.shown, object.shown.zone(), object.shown.pose(), new Battle.Stats(stats.type(), stats.attack(), health,
                stats.maximumHealth(), stats.durability(), stats.attackAllowed(), stats.entryAttackAllowed(), stats.targetPriority(),
                stats.attackReady(), stats.attackSkipped())));
    }
    private static Battle.CardView copy(Battle.CardView card, Battle.Zone zone, BoardGeometry.Pose pose, Battle.Stats stats) {
        return new Battle.CardView(card.id(), card.controller(), zone, card.visibleDefinition(), stats, pose, card.holder(), card.face(), card.attackTarget());
    }
    private static long id(Map<String, String> values, String key) { return values.containsKey(key) ? Long.parseLong(values.get(key)) : -1; }
    private void reconcile(Battle.View view) {
        model.cards().values().forEach(object -> { object.present(null); object.strike = 0; });
        for (Battle.CardView card : view.cards()) model.object(card).present(card);
        model.presentationOrder(view.cards());
        shownView = view;
    }
    private void reset(Battle.View view) {
        clear(); reconcile(view);
        model.cards().values().forEach(object -> object.alpha = object.shown == null ? 0 : 1);
        model.collectRetired();
    }
    public void place(ClientBattleState.CardObject object, double x, double y, double width, double height, double angle, double dt, boolean direct) {
        double blend = direct || !object.positioned ? 1 : 1 - Math.exp(-dt * 15);
        object.x += (x - object.x) * blend; object.y += (y - object.y) * blend;
        object.width += (width - object.width) * blend; object.height += (height - object.height) * blend;
        double delta = ((angle - object.angle + 540) % 360) - 180;
        object.angle = ((object.angle + delta * blend) % 360 + 360) % 360; object.positioned = true;
    }
    public void fade(double dt) {
        double blend = 1 - Math.exp(-dt * 14);
        for (var object : model.cards().values()) {
            object.alpha += ((object.shown == null ? 0 : 1) - object.alpha) * blend;
            object.lunge += (object.strike - object.lunge) * blend;
            if (object.strike == 0 && object.lunge < .001) { object.lunge = 0; object.attackTo = null; }
        }
    }
    void clear() {
        queue.clear(); current = null; index = queuedFacts = 0; nextAt = 0; shownView = null;
        fatigueParticipant = null; fatigueUntil = 0;
        for (var object : model.cards().values()) { object.attackTo = null; object.lunge = object.strike = 0; }
    }
}
