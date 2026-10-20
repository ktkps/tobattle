package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol.*;
import java.util.UUID;

/** Converts provisional gestures into the existing authoritative commands. */
public final class TableControls {
    private final ClientBattleConnection connection;
    private String notice = "";
    private long noticeUntil;
    private Request commandRequest;
    TableControls(ClientBattleConnection connection) { this.connection = connection; }
    private ClientBattleState model() { return connection.state(); }
    private TableGesture gesture() { return model().gesture; }
    public String notice() { return System.nanoTime() < noticeUntil ? notice : ""; }
    public void note(String text) { notice = text; noticeUntil = System.nanoTime() + 4_000_000_000L; }
    public boolean interactive() { return connection.ready() && !model().animator().busy() && model().view().stage() == Battle.Stage.ACTIVE; }
    public void begin(ClientBattleState.CardObject object, double x, double y, UUID actor) {
        if (!interactive() || gesture().active() || object.confirmed() == null) return;
        Battle.CardView card = object.confirmed(); TableGesture gesture = gesture();
        if (card.zone() != Battle.Zone.PLAY_AREA && !(card.zone() == Battle.Zone.HAND && card.controller().equals(actor)
                && model().view().activePlayer().equals(actor))) return;
        if (card.holder() != null) { note("Карта уже удерживается."); return; }
        gesture.clear(); gesture.object = object; gesture.source = card.zone(); gesture.x = x; gesture.y = y;
        gesture.down = true; gesture.offsetX = object.x - x; gesture.offsetY = object.y - y;
        if (card.zone() == Battle.Zone.HAND) gesture.phase = TableGesture.Phase.HAND;
        else {
            gesture.pose = card.pose(); gesture.phase = TableGesture.Phase.GRAB;
            gesture.request = connection.send(Action.GRAB, card.id(), null);
        }
    }
    public void pointer(double x, double y, BoardGeometry.Pose pose) {
        TableGesture gesture = gesture();
        if (!gesture.active() || !gesture.down) return;
        gesture.x = x; gesture.y = y;
        if (gesture.source == Battle.Zone.PLAY_AREA && pose != null) gesture.pose = pose;
    }
    public void drop(boolean board, boolean sacrifice, BoardGeometry.Pose pose) {
        TableGesture gesture = gesture();
        if (!gesture.active()) return;
        gesture.down = false;
        if (gesture.phase == TableGesture.Phase.HAND) {
            if (!interactive() || !board && !sacrifice) { gesture.clear(); return; }
            Action action = sacrifice ? Action.SACRIFICE : Action.PLAY;
            gesture.request = connection.send(action, gesture.object.confirmed().id(), sacrifice ? null : pose);
            gesture.phase = TableGesture.Phase.RESULT;
        }
    }
    public void rotate(double amount) {
        TableGesture gesture = gesture();
        if (gesture.source == Battle.Zone.PLAY_AREA && gesture.pose != null && gesture.down) {
            gesture.pose = new BoardGeometry.Pose(gesture.pose.x(), gesture.pose.y(), gesture.pose.angle() + amount);
        }
    }
    public void cancel() {
        TableGesture gesture = gesture();
        if (gesture.phase == TableGesture.Phase.HAND) gesture.clear();
        else if (gesture.active() && gesture.phase != TableGesture.Phase.RESULT) { gesture.cancelled = true; gesture.down = false; }
    }
    public void endTurn() {
        if (interactive() && !gesture().active()) commandRequest = connection.send(Action.END_TURN, 0, null);
    }
    public java.util.List<Integer> selection() { return java.util.List.copyOf(model().choiceSelection); }
    public Battle.ChoiceView choice() { return model().view() == null ? null : model().view().choice(); }
    public boolean choosing() { return connection.ready() && choice() != null && !model().animator().busy(); }
    public void toggleChoice(int index) {
        if (!choosing() || index < 0 || index >= choice().options().size()) return;
        var selected = model().choiceSelection;
        if (selected.contains(index)) selected.remove(Integer.valueOf(index));
        else if (selected.size() < choice().maximum()) selected.add(index);
    }
    public void confirmChoice(boolean cancel) {
        if (!choosing() || cancel && !choice().cancelable()) return;
        if (!cancel && (selection().size() < choice().minimum() || selection().size() > choice().maximum())) return;
        commandRequest = connection.send(Action.CHOOSE, 0, null, choice().token(), cancel ? java.util.List.of() : selection(), cancel);
    }
    public void toggleAttackSkip(ClientBattleState.CardObject object, UUID actor) {
        if (!interactive() || gesture().active() || object == null || object.confirmed() == null) return;
        Battle.CardView card = object.confirmed();
        Battle.Stats stats = card.visibleStats();
        if (card.zone() != Battle.Zone.PLAY_AREA || !actor.equals(card.controller()) || stats == null) return;
        if (!stats.attackReady() && !stats.attackSkipped()) return;
        commandRequest = connection.send(Action.TOGGLE_ATTACK_SKIP, card.id(), null);
    }
    public void surrender() {
        if (connection.ready() && !gesture().active() && (model().view().stage() == Battle.Stage.ACTIVE || model().view().stage() == Battle.Stage.WAITING)) {
            commandRequest = connection.send(Action.SURRENDER, 0, null);
        }
    }
    public void acknowledgeResult() {
        if (connection.ready() && model().animator().settled()
                && (model().view().stage() == Battle.Stage.FINISHED || model().view().stage() == Battle.Stage.FAULTED)) {
            commandRequest = connection.send(Action.ACKNOWLEDGE_RESULT, 0, null);
        }
    }
    public void tick(UUID actor) {
        if (commandRequest != null) {
            Ack receipt = connection.takeReceipt(commandRequest.request());
            if (receipt != null) { if (receipt.result() != Result.APPLIED) note(reason(receipt.reason())); commandRequest = null; }
            else if (connection.ready() || model().view() == null) commandRequest = null;
        }
        TableGesture gesture = gesture();
        if (!gesture.active()) return;
        if (gesture.cancelled) gesture.down = false;
        Battle.CardView card = gesture.object.confirmed();
        if (gesture.phase == TableGesture.Phase.RESULT) {
            if (gesture.request != null) {
                Ack receipt = connection.takeReceipt(gesture.request.request());
                if (receipt != null) {
                    gesture.request = null;
                    if (receipt.result() != Result.APPLIED) { note(reason(receipt.reason())); gesture.clear(); return; }
                } else if (connection.ready()) { gesture.request = null; gesture.clear(); return; }
            }
            if (gesture.request == null && (gesture.object.shown() == null || gesture.object.shown().zone() != gesture.source)) gesture.clear();
            return;
        }
        if (gesture.phase == TableGesture.Phase.HAND) {
            if (gesture.cancelled || !model().available() || card == null || model().view().stage() != Battle.Stage.ACTIVE
                    || !actor.equals(model().view().activePlayer())) gesture.clear();
            return;
        }
        if (gesture.request != null) {
            Ack receipt = connection.takeReceipt(gesture.request.request());
            if (receipt == null) {
                // A confirmed sync may have resolved an unknown request without its original receipt.
                if (connection.ready()) gesture.request = null;
                else return;
            } else {
                Action action = gesture.request.action(); gesture.request = null;
                if (receipt.result() != Result.APPLIED && action == Action.GRAB) { note(reason(receipt.reason())); gesture.clear(); return; }
                if (action == Action.RELEASE && receipt.result() == Result.APPLIED) { gesture.clear(); return; }
            }
        }
        if (card == null || !model().available() || model().view().stage() != Battle.Stage.ACTIVE) {
            if (card != null && actor.equals(card.holder())) gesture.cancelled = true;
            else gesture.clear();
            return;
        }
        if (!actor.equals(card.holder())) { gesture.clear(); return; }
        gesture.phase = TableGesture.Phase.BOARD;
        if (!connection.ready()) return;
        boolean changed = gesture.pose != null && !gesture.pose.equals(card.pose());
        long now = System.nanoTime();
        if (!gesture.cancelled && changed && (!gesture.down || now - gesture.sentAt > 100_000_000)) {
            gesture.request = connection.send(Action.MOVE, card.id(), gesture.pose); gesture.sentAt = now;
        } else if (!gesture.down) gesture.request = connection.send(Action.RELEASE, card.id(), null);
    }
    public static String reason(String code) {
        return switch (code) {
            case "insufficient_energy" -> "Недостаточно энергии.";
            case "creature_limit" -> "На столе нет места для существа.";
            case "stale_command" -> "Стол изменился. Попробуйте ещё раз.";
            case "card_already_held", "card_not_held_by_actor" -> "Карта уже недоступна для захвата.";
            case "rate_limited" -> "Сервер занят. Состояние обновляется.";
            case "execution_failed" -> "Партия остановлена из-за ошибки эффекта.";
            case "attack_not_ready" -> "Карта не готова атаковать.";
            case "not_an_allied_character" -> "Выберите своё существо или героя на столе.";
            case "invalid_choice_count" -> "Проверьте количество выбранных вариантов.";
            case "invalid_choice_option", "invalid_choice_token" -> "Этот выбор больше недоступен. Обновите стол.";
            case "choice_cancel_forbidden" -> "Этот выбор нельзя отменить.";
            case "play_condition_failed" -> "Условие розыгрыша этой карты не выполнено.";
            case "play_check_failed" -> "Ошибка проверки розыгрыша в датапаке.";
            case "card_not_in_permitted_zone" -> "Карту нельзя разыграть из этой области.";
            default -> "Сервер отклонил действие.";
        };
    }
}
