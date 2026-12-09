package com.ktkps.tobattle.client.table;

import net.minecraft.client.resources.language.I18n;
import com.ktkps.tobattle.client.ClientBattleConnection;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;

/** Temporary gestures and choices, separate from confirmed cards and animation timing. */
public final class BattleInteraction {
    private final ClientBattleConnection connection;
    private final UUID viewer;
    private BattleFrame frame;
    private boolean animating;
    private long held;
    private final TableMovement motion;
    private float startX, startY;
    private boolean moved;
    private UUID choice;
    private final List<Integer> selected = new ArrayList<>();
    private UUID request;
    private long awaiting;
    private final Deque<TableMovement.Rest> drops = new ArrayDeque<>();
    private String feedback = "";
    public BattleInteraction(ClientBattleConnection connection, TableMovement motion, UUID viewer) {
        this.connection = connection; this.motion = motion; this.viewer = viewer;
    }
    public void frame(BattleFrame frame) {this.frame=frame;}
    public void animating(boolean value) {animating=value;}
    public long held() { return held; }
    public boolean dragging() { return held != 0; }
    public String feedback() { return feedback; }
    public List<Integer> selected() { return List.copyOf(selected); }
    public Battle.ChoiceView choice() {
        var confirmed=connection.state().view(); var displayed=connection.state().displayedView();
        if(confirmed==null || displayed==null || confirmed.choice()==null || displayed.choice()==null
                || !confirmed.choice().token().equals(displayed.choice().token()))return null;
        return displayed.choice();
    }
    public boolean ready() { return connection.ready() && !animating && request == null && drops.isEmpty(); }
    /** Confirmed rules and outstanding commands gate the turn; presentation timing does not. */
    public boolean canEndTurn() {
        var state=connection.state().view();
        return connection.ready() && request==null && drops.isEmpty() && !motion.unresolvedHandMovement()
                && state!=null && state.stage()==Battle.Stage.ACTIVE && state.activePlayer().equals(viewer) && state.choice()==null;
    }
    public boolean canSurrender() { var view=connection.state().view();return connection.ready() && request == null && view!=null && view.stage()!=Battle.Stage.FINISHED && view.stage()!=Battle.Stage.FAULTED; }
    public boolean canOpening(){
        var state=connection.state().view();
        return canSurrender() && state!=null && state.stage()==Battle.Stage.MULLIGAN && state.opening()!=null && !state.opening().ready();
    }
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
            else if (connection.ready()) { motion.acknowledged(awaiting,false);request = null; awaiting = 0; feedback = I18n.get("battle.tobattle.resynced"); }
        }
        if(held!=0 && motion.captured()!=held){held=0;moved=false;}
        if(held<0){
            if(connection.state().motion(held)==null || frame==null || frame.token(held)==null)cancelGesture(false);
        }else if(held!=0){
            var object=connection.state().cards().get(held);var drawn=frame==null?null:frame.card(held);
            if(object==null || object.confirmed()==null || drawn==null || object.confirmed().zone()!=drawn.shown().zone())cancelGesture();
        }
    }

    public void advanceMotion() {
        drops.addAll(motion.advance());
        drops.removeIf(drop -> !motion.pending(drop));
        // Build each command from the latest confirmed revision, after the preceding ACK.
        // Waiting for that ACK never owns the pointer or stops another card's flight.
        while(connection.ready() && request==null && !drops.isEmpty()) {
            var drop=drops.removeFirst();resolveDrop(drop.card(),drop.lease());
        }
    }
    public boolean press(long id,float x,float y) {
        if(held!=0 || !activeFrame() || frame.layout()!=motionLayout || !connection.movementReady())return false;
        if(id>0&&choice()!=null&&boardChoice()){selectCard(id);return true;}
        var equippedHero=frame.equippedHero(id);
        if(equippedHero!=null&&!equippedHero.shown().controller().equals(viewer))return false;
        var snapshot=connection.state().view();
        BattleFrame.Geometry drawn;
        if(id<0){
            var token=frame.token(id);if(token==null || connection.state().motion(id)==null)return false;
            drawn=token.geometry();
        }else{
            var card=frame.card(id);var current=connection.state().cards().get(id);
            if(card==null || current==null || current.confirmed()==null || current.confirmed().zone()!=card.shown().zone())return false;
            if(card.shown().zone()==Battle.Zone.PLAY_AREA&&current.confirmed().visibleStats()!=null
                    &&current.confirmed().visibleStats().type()!=com.ktkps.tobattle.core.CardDefinition.Type.SPELL
                    &&!snapshot.activePlayer().equals(viewer))return false;
            if(card.shown().zone()==Battle.Zone.HAND && (current.gesture()!=null || !card.shown().controller().equals(viewer)
                    || !snapshot.activePlayer().equals(viewer) || snapshot.stage()!=Battle.Stage.ACTIVE || choice()!=null))return false;
            if(card.shown().zone()!=Battle.Zone.PLAY_AREA && card.shown().zone()!=Battle.Zone.HAND)return false;
            drawn=card.geometry();
        }
        if(!motion.capture(id,x,y,motionLayout.unproject(drawn.x(),drawn.y(),drawn.angle(),snapshot.reversed())))return false;
        held=id;startX=x;startY=y;moved=false;return true;
    }
    public void move(float x, float y) {
        if (held == 0) return;
        if (Math.hypot(x - startX, y - startY) > 5) moved = true;
        motion.drag(x, y);
    }
    public void release(float x,float y) {
        if (held == 0) return;
        move(x, y);
        var card = held; boolean wasMoved = moved; held = 0; moved = false;
        if (!wasMoved) { motion.cancel(false);selectCard(card); return; }
        motion.release();
    }
    private void resolveDrop(long id,com.ktkps.tobattle.network.SceneProtocol.Lease lease) {
        var object=connection.state().cards().get(id);
        if(object==null || object.confirmed()==null){motion.cancel(id);return;}
        var body=motion.body(id);
        if(object.confirmed().zone()==Battle.Zone.HAND){
            switch(motionLayout.drop(body.x(),body.y())){
                case CANCEL -> motion.cancel(id);
                case SACRIFICE -> sendDrop(BattleProtocol.Action.SACRIFICE,id,body.pose(),lease);
                case PLAY -> sendDrop(BattleProtocol.Action.PLAY,id,com.ktkps.tobattle.scene.SceneMotion.bound(body.pose()),lease);
            }
        }else if(object.confirmed().zone()==Battle.Zone.PLAY_AREA){
            sendDrop(BattleProtocol.Action.REPOSITION,id,com.ktkps.tobattle.scene.SceneMotion.bound(body.pose()),lease);
        }else motion.cancel(id);
    }
    private BattleLayout motionLayout=new BattleLayout(640,360);
    public void resize(BattleLayout layout){motionLayout=layout;}
    private void sendDrop(BattleProtocol.Action action,long card,com.ktkps.tobattle.core.BoardGeometry.Pose pose,com.ktkps.tobattle.network.SceneProtocol.Lease lease){
        try{
            var sent=connection.send(action,card,pose,null,List.of(),false,lease);
            if(action==BattleProtocol.Action.PLAY)connection.state().submitHandGesture(card,sent.request(),viewer);
            request=sent.request();awaiting=card;feedback="";
        }catch(IllegalStateException failure){feedback=failure.getMessage();motion.cancel(card);}
    }
    public void cancelGesture() {
        cancelGesture(true);
    }
    public void cancelGesture(boolean returnHand) {
        held=0;moved=false;
        motion.cancel(returnHand);
    }
    private static String refusal(String reason) {
        return switch (reason) {
            case "insufficient_energy" -> I18n.get("battle.tobattle.refusal.insufficient_energy");
            case "creature_limit" -> I18n.get("battle.tobattle.refusal.creature_limit");
            case "item_limit" -> I18n.get("battle.tobattle.refusal.item_limit");
            case "building_limit" -> I18n.get("battle.tobattle.refusal.building_limit");
            case "building_maximum_level" -> I18n.get("battle.tobattle.refusal.building_maximum_level");
            case "duplicate_building" -> I18n.get("battle.tobattle.refusal.duplicate_building");
            case "not_active_player" -> I18n.get("battle.tobattle.refusal.not_active_player");
            case "stale_command", "invalid_choice_token", "stale_gesture" -> I18n.get("battle.tobattle.refusal.stale_command");
            case "table_locked" -> I18n.get("battle.tobattle.refusal.table_locked");
            case "attack_not_ready" -> I18n.get("battle.tobattle.refusal.attack_not_ready");
            case "rate_limited" -> I18n.get("battle.tobattle.refusal.rate_limited");
            case "play_condition_failed" -> I18n.get("battle.tobattle.refusal.play_condition_failed");
            default -> I18n.get("battle.tobattle.refusal.denied");
        };
    }
    public void send(BattleProtocol.Action action, long card, com.ktkps.tobattle.core.BoardGeometry.Pose pose) {
        if(!activeFrame())return;
        boolean opening=action==BattleProtocol.Action.MULLIGAN_KEEP || action==BattleProtocol.Action.MULLIGAN_REPLACE;
        if(opening){var state=connection.state().view();if(state.stage()!=Battle.Stage.MULLIGAN || state.opening()==null || state.opening().ready()
                || action==BattleProtocol.Action.MULLIGAN_REPLACE && !state.opening().canReplace())return;}
        boolean allowed=action==BattleProtocol.Action.END_TURN?canEndTurn()
                :action==BattleProtocol.Action.SURRENDER || opening?canSurrender():ready();
        if (!allowed) return;
        if (action == BattleProtocol.Action.SURRENDER) { cancelGesture();drops.clear(); }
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
        if (!ready() || !choiceFrame(current) || index < 0 || index >= current.options().size()) return;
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
        if (!ready() || !choiceFrame(current) || (cancel ? !current.cancelable() : !canConfirm())) return;
        try {
            var sent = connection.send(BattleProtocol.Action.CHOOSE, 0, null, current.token(), cancel ? List.of() : List.copyOf(selected), cancel);
            request = sent.request(); feedback = "";
        } catch (IllegalStateException failure) { feedback = failure.getMessage(); }
    }
    private boolean activeFrame(){
        var current=connection.state().view();
        return frame!=null && frame.view()!=null && current!=null && frame.view().id().equals(current.id());
    }
    private boolean choiceFrame(Battle.ChoiceView choice){
        return activeFrame() && choice!=null && frame.choice()!=null && frame.choice().token().equals(choice.token());
    }
}
