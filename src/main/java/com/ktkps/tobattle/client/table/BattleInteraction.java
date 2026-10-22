package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.ClientBattleConnection;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;

/** Temporary gestures and choices, separate from confirmed cards and animation timing. */
public final class BattleInteraction {
    private final ClientBattleConnection connection;
    private final BattlePresentation presentation;
    private BattlePresentation.Card held;
    private final TableMotion motion = new TableMotion();
    private float startX, startY, offsetX, offsetY;
    private boolean moved;
    private UUID choice;
    private final List<Integer> selected = new ArrayList<>();
    private UUID request;
    private long awaiting;
    private String feedback = "";
    public BattleInteraction(ClientBattleConnection connection, BattlePresentation presentation) {
        this.connection = connection; this.presentation = presentation;
    }
    public long held() { return held != null ? held.id : motion.flying() != null ? motion.flying().id : awaiting; }
    public boolean dragging() { return held != null && moved || motion.flying() != null; }
    public String feedback() { return feedback; }
    public List<Integer> selected() { return List.copyOf(selected); }
    public Battle.ChoiceView choice() { var view = connection.state().view(); return view == null ? null : view.choice(); }
    public boolean ready() { return connection.ready() && !presentation.busy() && request == null && motion.flying() == null; }
    public boolean canSurrender() { return connection.ready() && request == null; }
    public void update() {
        var current = choice();
        UUID token = current == null ? null : current.token();
        if (!Objects.equals(token, choice)) { choice = token; selected.clear(); }
        if (request != null) {
            var receipt = connection.takeReceipt(request);
            if (receipt != null) {
                if (receipt.result() != BattleProtocol.Result.APPLIED) feedback = refusal(receipt.reason());
                else feedback = "";
                request = null; awaiting = 0;
            }
            else if (connection.ready()) { request = null; awaiting = 0; feedback = "Состояние восстановлено с сервера."; }
        }
        if (held != null && (held.identity == null || held.identity.confirmed() == null
                || held.identity.confirmed().zone() != held.shown().zone())) cancelGesture();
        var completed = motion.update();
        if (completed != null) resolveDrop(completed, motion.layout());
    }

    public boolean press(BattlePresentation.Card card, float x, float y) {
        motion.recapture(card);
        if (!ready() || card == null || card.shown() == null) return false;
        var snapshot = connection.state().view();
        if (card.shown().zone() == Battle.Zone.HAND && (!card.shown().controller().equals(presentation.viewer())
                || !snapshot.activePlayer().equals(presentation.viewer()) || snapshot.stage() != Battle.Stage.ACTIVE || choice() != null)) return false;
        if (card.shown().zone() != Battle.Zone.PLAY_AREA && card.shown().zone() != Battle.Zone.HAND) return false;
        if (card.shown().zone() == Battle.Zone.PLAY_AREA) presentation.raise(card.id);
        held = card; startX = x; startY = y; offsetX = card.x - x; offsetY = card.y - y; moved = false;
        motion.begin(x, y);
        return true;
    }
    public void move(float x, float y) {
        if (held == null) return;
        if (Math.hypot(x - startX, y - startY) > 5) moved = true;
        if (moved) {
            motion.sample(x, y);
            held.x = x + offsetX; held.y = y + offsetY;
        }
    }
    public void rotate(double amount) { if (held != null) { held.angle += (float)amount * 10; moved = true; } }
    public void release(float x, float y, BattleLayout layout) {
        if (held == null) return;
        move(x, y);
        var card = held; boolean wasMoved = moved; held = null; moved = false;
        if (!wasMoved) { selectCard(card.id); return; }
        if (ready() && motion.release(card, layout, presentation.view().reversed())) return;
        resolveDrop(card, layout);
    }
    private void resolveDrop(BattlePresentation.Card card, BattleLayout layout) {
        if (!ready()) return;
        if (card.shown().zone() == Battle.Zone.HAND) {
            switch (layout.drop(card.x, card.y)) {
                case CANCEL -> { }
                case SACRIFICE -> send(BattleProtocol.Action.SACRIFICE, card.id, null);
                case PLAY -> send(BattleProtocol.Action.PLAY, card.id, layout.pose(card.x, card.y, card.angle, presentation.view().reversed()));
            }
        } else if (card.shown().zone() == Battle.Zone.PLAY_AREA) {
            // Played objects always return to the shared table bounds.
            send(BattleProtocol.Action.REPOSITION, card.id, layout.pose(card.x, card.y, card.angle, presentation.view().reversed()));
        }
    }
    public void cancelGesture() { held = null; motion.cancel(); moved = false; }
    private static String refusal(String reason) {
        return switch (reason) {
            case "insufficient_energy" -> "Недостаточно энергии.";
            case "creature_limit" -> "Достигнут предел существ на столе.";
            case "not_active_player" -> "Сейчас нельзя разыграть эту карту.";
            case "stale_command", "invalid_choice_token" -> "Ситуация на столе изменилась. Повторите действие.";
            case "table_locked" -> "Дождитесь завершения текущего действия.";
            case "attack_not_ready" -> "Эта карта пока не готова атаковать.";
            case "rate_limited" -> "Подождите немного и повторите действие.";
            case "play_condition_failed" -> "Условия розыгрыша не выполнены.";
            default -> "Сервер не разрешил это действие.";
        };
    }
    public void send(BattleProtocol.Action action, long card, com.ktkps.tobattle.core.BoardGeometry.Pose pose) {
        if (action == BattleProtocol.Action.SURRENDER ? !canSurrender() : !ready()) return;
        if (action == BattleProtocol.Action.SURRENDER) cancelGesture();
        try { var sent = connection.send(action, card, pose); request = sent.request(); awaiting = card; feedback = ""; }
        catch (IllegalStateException failure) { feedback = failure.getMessage(); }
    }
    public boolean boardChoice() {
        var current = choice();
        return current != null && !current.options().isEmpty() && current.options().stream().allMatch(option -> {
            var object = connection.state().cards().get(option.card());
            return object != null && object.confirmed() != null && object.confirmed().zone() == Battle.Zone.PLAY_AREA;
        });
    }
    public boolean candidate(long card) { var current = choice(); return current != null && current.options().stream().anyMatch(option -> option.card() == card); }
    public boolean selectedCard(long card) {
        var current = choice(); return current != null && current.options().stream().anyMatch(option -> option.card() == card && selected.contains(option.index()));
    }
    private void selectCard(long card) {
        var current = choice();
        if (current == null || !boardChoice()) return;
        current.options().stream().filter(option -> option.card() == card).findFirst().ifPresent(option -> select(option.index()));
    }
    public void select(int index) {
        var current = choice();
        if (!ready() || current == null || index < 0 || index >= current.options().size()) return;
        if (selected.contains(index)) selected.remove(Integer.valueOf(index));
        else {
            if (current.maximum() == 1) selected.clear();
            if (selected.size() < current.maximum()) selected.add(index);
        }
        if (current.maximum() == 1 && current.minimum() == 1 && selected.size() == 1) choose(false);
    }
    public boolean canConfirm() {
        var current = choice(); return ready() && current != null && selected.size() >= current.minimum() && selected.size() <= current.maximum();
    }
    public void choose(boolean cancel) {
        var current = choice();
        if (!ready() || current == null || (cancel ? !current.cancelable() : !canConfirm())) return;
        try {
            var sent = connection.send(BattleProtocol.Action.CHOOSE, 0, null, current.token(), cancel ? List.of() : List.copyOf(selected), cancel);
            request = sent.request(); feedback = "";
        } catch (IllegalStateException failure) { feedback = failure.getMessage(); }
    }
}
