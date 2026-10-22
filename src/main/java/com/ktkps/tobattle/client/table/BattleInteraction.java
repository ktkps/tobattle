package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.client.ClientBattleConnection;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;

/** Temporary gestures and choices, separate from confirmed cards and animation timing. */
public final class BattleInteraction {
    private final ClientBattleConnection connection;
    private final BattleAnimator animator;
    private BattleAnimator.Card held;
    private final TableMovement motion;
    private float startX, startY;
    private boolean moved;
    private UUID choice;
    private final List<Integer> selected = new ArrayList<>();
    private UUID request;
    private long awaiting;
    private String feedback = "";
    public BattleInteraction(ClientBattleConnection connection, BattleAnimator animator) {
        this.connection = connection; this.animator = animator;this.motion=animator.movement();
    }
    public long held() { return held != null ? held.id : motion.local()!=0 ? motion.local() : awaiting; }
    public boolean dragging() { return held != null && moved || motion.flying(); }
    public String feedback() { return feedback; }
    public List<Integer> selected() { return List.copyOf(selected); }
    public Battle.ChoiceView choice() {
        var confirmed=connection.state().view(); var displayed=animator.view();
        if(confirmed==null || displayed==null || confirmed.choice()==null || displayed.choice()==null
                || !confirmed.choice().token().equals(displayed.choice().token()))return null;
        return displayed.choice();
    }
    public boolean ready() { return connection.ready() && !animator.busy() && request == null && !motion.flying(); }
    public boolean canSurrender() { return connection.ready() && request == null; }
    /** Called after a display barrier as well as before input; selections never migrate to another token. */
    public void displayed() {
        var current = choice();
        UUID token = current == null ? null : current.token();
        if (!Objects.equals(token, choice)) { choice = token; selected.clear(); }
    }
    public void update() {
        displayed();
        if (request != null) {
            var receipt = connection.takeReceipt(request);
            if (receipt != null) {
                if (receipt.result() != BattleProtocol.Result.APPLIED) feedback = refusal(receipt.reason());
                else feedback = "";
                motion.acknowledged(awaiting,receipt.result()==BattleProtocol.Result.APPLIED);request = null; awaiting = 0;
            }
            else if (connection.ready()) { if(motion.local()==awaiting)motion.settle(awaiting);request = null; awaiting = 0; feedback = "Состояние восстановлено с сервера."; }
        }
        if(held!=null && motion.local()!=held.id){held=null;moved=false;}
        if (held != null && (held.identity == null || held.identity.confirmed() == null
                || held.identity.confirmed().zone() != held.shown().zone())) cancelGesture();
        var completed = motion.advance();
        if (completed != null) resolveDrop(animator.card(completed.card()), completed.lease());
    }

    public boolean press(BattleAnimator.Card card, float x, float y) {
        if (card == null || card.shown() == null || !connection.ready() || request!=null) return false;
        var snapshot = connection.state().view();
        if (card.shown().zone() == Battle.Zone.HAND && (!card.shown().controller().equals(animator.viewer())
                || !snapshot.activePlayer().equals(animator.viewer()) || snapshot.stage() != Battle.Stage.ACTIVE || choice() != null)) return false;
        if (card.shown().zone() != Battle.Zone.PLAY_AREA && card.shown().zone() != Battle.Zone.HAND) return false;
        if (card.shown().zone() == Battle.Zone.PLAY_AREA) animator.raise(card.id);
        if(!motion.capture(card.id,x,y))return false;
        held = card; startX = x; startY = y; moved = false;
        return true;
    }
    public void move(float x, float y) {
        if (held == null) return;
        if (Math.hypot(x - startX, y - startY) > 5) moved = true;
        if (moved) {
            motion.drag(x, y);
        }
    }
    public void rotate(double amount) { if (held != null) { motion.rotate(amount); moved = true; } }
    public void release(float x, float y, BattleLayout layout) {
        if (held == null) return;
        move(x, y);
        var card = held; boolean wasMoved = moved; held = null; moved = false;
        if (!wasMoved) { motion.cancel();selectCard(card.id); return; }
        motion.release();
    }
    private void resolveDrop(BattleAnimator.Card card, com.ktkps.tobattle.network.SceneProtocol.Lease lease) {
        if(card==null || !connection.ready() || request!=null){motion.cancel();return;}
        var layout=motionLayout;
        if(card.shown().zone()==Battle.Zone.HAND){
            switch(layout.drop(card.x(),card.y())){
                case CANCEL -> motion.cancel();
                case SACRIFICE -> sendDrop(BattleProtocol.Action.SACRIFICE,card,card.motion.pose(),lease);
                case PLAY -> sendDrop(BattleProtocol.Action.PLAY,card,com.ktkps.tobattle.scene.SceneMotion.bound(card.motion.pose()),lease);
            }
        }else if(card.shown().zone()==Battle.Zone.PLAY_AREA){
            sendDrop(BattleProtocol.Action.REPOSITION,card,com.ktkps.tobattle.scene.SceneMotion.bound(card.motion.pose()),lease);
        }else motion.cancel();
    }
    private BattleLayout motionLayout=new BattleLayout(640,360);
    public void resize(BattleLayout layout){motionLayout=layout;}
    private void sendDrop(BattleProtocol.Action action,BattleAnimator.Card card,com.ktkps.tobattle.core.BoardGeometry.Pose pose,com.ktkps.tobattle.network.SceneProtocol.Lease lease){
        try{
            var sent=connection.send(action,card.id,pose,null,List.of(),false,lease);
            request=sent.request();awaiting=card.id;feedback="";
        }catch(IllegalStateException failure){feedback=failure.getMessage();motion.cancel();}
    }
    public void cancelGesture() {
        held=null;moved=false;
        if(!motion.awaiting() || motion.local()!=awaiting || awaiting==0)motion.cancel();
    }
    private static String refusal(String reason) {
        return switch (reason) {
            case "insufficient_energy" -> "Недостаточно энергии.";
            case "creature_limit" -> "Достигнут предел существ на столе.";
            case "not_active_player" -> "Сейчас нельзя разыграть эту карту.";
            case "stale_command", "invalid_choice_token", "stale_gesture" -> "Ситуация на столе изменилась. Повторите действие.";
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
