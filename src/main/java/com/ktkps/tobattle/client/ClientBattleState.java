package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.Message;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;

/** Recipient-filtered state, stable card identities and gesture results. No transforms or animation clock. */
public final class ClientBattleState {
    public enum GesturePhase { RESPONSE, CHOICE, RETURN, RETURNING }
    public record HandGesture(java.util.UUID correlation,java.util.UUID actor,GesturePhase phase) {}
    public static final class CardObject {
        private Battle.CardView confirmed, displayed, presentationBefore;
        private HandGesture gesture;
        private CardObject() {}
        /** Null when this identity is no longer present in the current snapshot. */
        public Battle.CardView confirmed() { return confirmed; }
        public Battle.CardView displayed() { return displayed; }
        /** Previous permitted appearance, only for the active display transition of this identity. */
        public Battle.CardView presentationBefore() { return presentationBefore; }
        public HandGesture gesture(){return gesture;}
    }

    private com.ktkps.tobattle.network.SceneProtocol.Targets targets;
    private long targetsAt;
    public void targets(com.ktkps.tobattle.network.SceneProtocol.Targets value){
        if(view==null||!value.battle().equals(view.id())||targets!=null&&targets.battle().equals(value.battle())&&value.sequence()<=targets.sequence())return;
        targets=value;targetsAt=System.nanoTime();
    }
    public java.util.Map<Long,java.util.List<Battle.AttackRay>> targets(){
        return !freshTargets()
                ?java.util.Map.of():targets.attacks();
    }
    private boolean freshTargets(){return targets!=null&&view!=null&&targets.battle().equals(view.id())&&System.nanoTime()-targetsAt<=500_000_000L;}
    public Set<Long> skippedAttacks(){return freshTargets()?targets.skipped():Set.of();}
    public Map<Long,Battle.IncomingDamage> incomingDamage(){return freshTargets()?targets.damage():Map.of();}
    private final Map<Long, CardObject> cards = new LinkedHashMap<>();
    public static final class TokenObject {
        private SlotTokens.Token confirmed,displayed;
        private BoardGeometry.Pose pose;
        private long poseGeneration,displayEpoch;
        public SlotTokens.Token confirmed(){return confirmed;}
        public SlotTokens.Token displayed(){return displayed;}
        public BoardGeometry.Pose pose(){return pose;}
        public long displayEpoch(){return displayEpoch;}
    }
    public record MotionObject(Battle.Zone zone,java.util.UUID controller){}
    private final Map<Long,TokenObject> tokens=new LinkedHashMap<>();
    public Map<Long,TokenObject> tokens(){return Collections.unmodifiableMap(tokens);}
    public MotionObject motion(long id){
        if(SlotTokens.isToken(id)){
            var token=tokens.get(id);return token!=null && token.confirmed!=null && token.confirmed.available()
                    ?new MotionObject(Battle.Zone.PLAY_AREA,token.confirmed.participant()):null;
        }
        var card=cards.get(id);return card!=null && card.confirmed!=null
                && (card.confirmed.zone()==Battle.Zone.PLAY_AREA || card.confirmed.zone()==Battle.Zone.HAND)
                ?new MotionObject(card.confirmed.zone(),card.confirmed.controller()):null;
    }
    public void tokenPose(long id,BoardGeometry.Pose pose,long generation){
        var token=tokens.get(id);
        if(token!=null && token.confirmed!=null && token.confirmed.available() && generation>=token.poseGeneration){
            token.pose=pose;token.poseGeneration=generation;
        }
    }
    private void refreshTokens(boolean display){
        var header=display?displayedView:view;
        var objects=cards.values().stream().map(c -> display?c.displayed:c.confirmed).filter(java.util.Objects::nonNull).toList();
        var projected=SlotTokens.project(header,viewer,objects);
        var previous=new HashSet<Long>();
        if(display)tokens.forEach((id,token) -> {if(token.displayed!=null && token.displayed.available())previous.add(id);token.displayed=null;});
        var incoming=new HashSet<Long>();
        for(var entry:projected){
            incoming.add(entry.id());var token=tokens.computeIfAbsent(entry.id(),ignored -> new TokenObject());
            if(display){
                // Availability transitions carry an epoch; movement may reset a returning token once.
                if(entry.available() && !previous.contains(entry.id()))token.displayEpoch++;
                token.displayed=entry;
            }else{
                if(!entry.available() || token.confirmed==null || !token.confirmed.available())token.pose=null;
                token.confirmed=entry;
            }
        }
        if(!display)tokens.forEach((id,token) -> {if(!incoming.contains(id)){token.confirmed=null;token.pose=null;}});
    }
    private Battle.View view, displayedView;
    private final BattleHistory history = new BattleHistory();
    private final Map<Long, Integer> retained = new HashMap<>();
    private long changeSequence;
    private java.util.UUID viewer;
    public BattleHistory history() { return history; }
    public Battle.View displayedView() { return displayedView; }
    private BattleProtocol.Ack lastAck;
    private List<BattleChange> lastFacts = List.of();
    private long sequence;
    private boolean available;
    private Message publication;
    private BattleProtocol.SessionInfo sessionInfo;
    private long sessionAt;
    public BattleProtocol.SessionInfo sessionInfo() { return sessionInfo; }
    public float secondsRemaining() {
        return sessionInfo == null ? -1 : Math.max(0, sessionInfo.remainingTicks() / 20f
                - (sessionInfo.paused() ? 0 : (System.nanoTime() - sessionAt) / 1_000_000_000f));
    }
    public Battle.View view() { return view; }
    public boolean available() { return available; }
    public BattleProtocol.Ack lastAck() { return lastAck; }
    public List<BattleChange> lastFacts() { return lastFacts; }
    public Message publication() { return publication; }
    public Map<Long, CardObject> cards() { return Collections.unmodifiableMap(cards); }
    private CardObject object(long id) { return cards.computeIfAbsent(id, ignored -> new CardObject()); }

    /** Correlates the existing hand object with its command/stream result; never changes a zone or face. */
    public void submitHandGesture(long id,java.util.UUID request,java.util.UUID actor) {
        var card=cards.get(id);
        if(card==null || card.confirmed==null || card.confirmed.zone()!=Battle.Zone.HAND)return;
        if(card.gesture!=null && card.gesture.correlation().equals(request))return;
        card.gesture=new HandGesture(request,actor,GesturePhase.RESPONSE);
        if(publication!=null && (publication.origin()!=null && publication.origin().request().equals(request)
                || publication.ack()!=null && publication.ack().request().equals(request)))reduceGestures(publication);
    }
    public void returnHandGesture(long id,java.util.UUID gesture) {
        var card=cards.get(id);
        if(card==null || card.confirmed==null || card.confirmed.zone()!=Battle.Zone.HAND)return;
        if(card.gesture!=null && (card.gesture.phase()==GesturePhase.RETURN || card.gesture.phase()==GesturePhase.RETURNING))return;
        card.gesture=new HandGesture(card.gesture==null?gesture:card.gesture.correlation(),card.confirmed.controller(),GesturePhase.RETURN);
    }
    public Map<Long,HandGesture> takeReturns() {
        Map<Long,HandGesture> pending=new LinkedHashMap<>();
        cards.forEach((id,card) -> {
            if(card.gesture!=null && card.gesture.phase()==GesturePhase.RETURN){
                card.gesture=new HandGesture(card.gesture.correlation(),card.gesture.actor(),GesturePhase.RETURNING);
                pending.put(id,card.gesture);
            }
        });
        return Collections.unmodifiableMap(pending);
    }
    public void finishReturn(long id,java.util.UUID correlation) {
        var card=cards.get(id);
        if(card!=null && card.gesture!=null && card.gesture.correlation().equals(correlation))card.gesture=null;
    }
    public void clearGestures(){cards.values().forEach(card -> card.gesture=null);}
    private void reduceGestures(Message message) {
        if(message.baseline()){clearGestures();return;}
        for(var card:cards.values()){
            var gesture=card.gesture;if(gesture==null)continue;
            if(card.confirmed==null || card.confirmed.zone()!=Battle.Zone.HAND){card.gesture=null;continue;}
            var ack=message.ack();
            if(gesture.phase()==GesturePhase.RETURN || gesture.phase()==GesturePhase.RETURNING)continue;
            // A receipt without a snapshot confirms that this command did not change the card's zone.
            if(ack!=null && ack.request().equals(gesture.correlation())
                    && (ack.result()!=BattleProtocol.Result.APPLIED || message.kind()==BattleProtocol.Kind.RECEIPT)){
                card.gesture=new HandGesture(gesture.correlation(),gesture.actor(),GesturePhase.RETURN);continue;
            }
            if(message.snapshot()==null)continue;
            boolean ownResult=message.origin()!=null && message.origin().request().equals(gesture.correlation())
                    && message.origin().actor().equals(gesture.actor());
            if(gesture.phase()==GesturePhase.RESPONSE && ownResult){
                card.gesture=new HandGesture(gesture.correlation(),gesture.actor(),view.stage()==Battle.Stage.WAITING?GesturePhase.CHOICE:GesturePhase.RETURN);
            }else if(gesture.phase()==GesturePhase.CHOICE && view.stage()!=Battle.Stage.WAITING){
                card.gesture=new HandGesture(gesture.correlation(),gesture.actor(),GesturePhase.RETURN);
            }
        }
    }

    boolean apply(Message message) {
        if (message.sequence() <= sequence) return false;
        if (message.kind() == BattleProtocol.Kind.STATE && view != null && view.id().equals(message.battle())
                && message.snapshot().revision() < view.revision()) throw new IllegalArgumentException("Snapshot revision regressed");
        Map<Long, Battle.CardView> incoming = new LinkedHashMap<>();
        if (message.kind() == BattleProtocol.Kind.STATE) {
            for (Battle.CardView card : message.snapshot().cards()) {
                validateCard(card);
                if (card == null || incoming.put(card.id(), card) != null) throw new IllegalArgumentException("Invalid snapshot card");
            }
            var choice = message.snapshot().choice();
            if (choice != null) {
                if(choice.source()<0 || choice.source()!=0 && !incoming.containsKey(choice.source()))throw new IllegalArgumentException("Invalid choice source");
                if (message.snapshot().stage() != Battle.Stage.WAITING || choice.token() == null || choice.options().size() > 256
                        || choice.minimum() < 0 || choice.maximum() < choice.minimum() || choice.maximum() > 256)
                    throw new IllegalArgumentException("Invalid pending choice");
                for (int i = 0; i < choice.options().size(); i++) {
                    var option = choice.options().get(i);
                    if (option.index() != i || option.card() < 0 || option.card() != 0 && !incoming.containsKey(option.card())
                            || (option.face() == null) != (option.stats() == null)) throw new IllegalArgumentException("Invalid choice option");
                }
            }
        }
        long orderedChange = 0;
        for (var change : message.facts()) {
            if (change.sequence() <= orderedChange) throw new IllegalArgumentException("Change sequence regressed");
            orderedChange = change.sequence();
            if (change.card() != null) { validateCard(change.card().before()); validateCard(change.card().after()); }
            validateCard(change.source());
        }
        sequence = message.sequence(); publication = message; lastFacts = List.of();
        if (message.ack() != null) lastAck = message.ack();
        if (message.kind() == BattleProtocol.Kind.CLOSED) clearBattle();
        else if (message.kind() == BattleProtocol.Kind.UNAVAILABLE) unavailable();
        else if (message.kind() == BattleProtocol.Kind.STATE) {
            if (view == null || !view.id().equals(message.battle())) {
                cards.clear();tokens.clear(); retained.clear(); history.clear(); changeSequence = 0; displayedView = null; lastAck = message.ack();
            }
            cards.values().forEach(object -> object.confirmed = null);
            incoming.values().forEach(card -> object(card.id()).confirmed = card);
            var accepted = new java.util.ArrayList<BattleChange>();
            long previous = changeSequence;
            for (var fact : message.facts()) {
                if (fact.sequence() <= previous) continue;
                if (fact.card() != null) object(fact.card().id());
                if (fact.source() != null) object(fact.source().id());
                accepted.add(fact);
            }
            if (!accepted.isEmpty()) changeSequence = accepted.getLast().sequence();
            viewer = message.viewer(); view = message.snapshot(); available = true; lastFacts = List.copyOf(accepted);
            // Current visibility revocation is owned here, independently of the animation queue.
            for (var entry : incoming.entrySet()) {
                var object = object(entry.getKey());
                if (entry.getValue().face() == null) {
                    if(object.displayed != null)object.displayed=hidden(object.displayed);
                    if(object.presentationBefore != null)object.presentationBefore=hidden(object.presentationBefore);
                }
            }
            sessionInfo = message.session(); sessionAt = System.nanoTime();
            refreshTokens(false);
            if(message.baseline())tokens.values().forEach(t -> t.pose=null);
        }
        reduceGestures(message);
        return true;
    }
    private static void validateCard(Battle.CardView card) {
        if (card == null) return;
        if (card.id() <= 0 || card.zoneOrder() < 0 || card.controller() == null || card.zone() == null
                || (card.visibleDefinition() == null) != (card.visibleStats() == null)
                || (card.face() == null) != (card.visibleStats() == null)
                || (card.pose() != null) != (card.zone() == Battle.Zone.PLAY_AREA)
                || card.slot()!=null && card.zone()!=Battle.Zone.PLAY_AREA) throw new IllegalArgumentException("Invalid change card");
    }
    private static Battle.CardView hidden(Battle.CardView card) {
        return new Battle.CardView(card.id(), card.controller(), card.zone(), null, null, card.pose(), null, null, card.zoneOrder(),card.slot());
    }
    private Battle.CardView permitted(Battle.CardView card) {
        if (card == null) return null;
        var object = cards.get(card.id());
        return object != null && object.confirmed != null && object.confirmed.face() == null ? hidden(card) : card;
    }
    /** Display cursor reduction; consumers never construct substitute card views or search ahead. */
    public void beginDisplay(BattleChange change) {
        // History follows the same display cursor as cards; queued facts must not appear ahead of play.
        history.accept(change);
        if (change.card() != null) {
            var delta = change.card(); var after = delta.after();
            object(delta.id()).presentationBefore=permitted(delta.before());
            object(delta.id()).displayed = permitted(after == null || after.zone() == Battle.Zone.VOID ? delta.before() : after);
            refreshTokens(true);
        }
        if (displayedView == null || change.turn() == null && change.choice() == null && change.resource() == null
                && change.outcome() == null && change.kind() != BattleChange.Kind.HERO_REPLACED && change.kind()!=BattleChange.Kind.FATIGUE) return;
        var old = displayedView;
        var stage = old.stage(); var active = old.activePlayer(); long turn = old.turn(), hero = old.hero();
        var choice = old.choice(); var winner = old.winner(); boolean draw = old.draw();
        Map<String, Integer> own = old.resources(), enemy = old.opponentResources();
        if(change.kind()==BattleChange.Kind.FATIGUE){
            var participant=change.card().after()!=null?change.card().after().controller():change.card().before().controller();
            var values=new LinkedHashMap<>(participant.equals(viewer)?own:enemy);
            values.put("next_fatigue_damage",Math.addExact(change.health().amount(),1));
            if(participant.equals(viewer))own=Map.copyOf(values);else enemy=Map.copyOf(values);
        }
        if (change.turn() != null) { stage = change.turn().after(); active = change.turn().active(); turn = change.turn().number(); }
        if (change.choice() != null) choice = change.choice().after();
        if (change.outcome() != null) { stage = Battle.Stage.FINISHED; winner = change.outcome().winner(); draw = change.outcome().draw(); }
        if (change.kind() == BattleChange.Kind.HERO_REPLACED && change.card().after() != null && change.card().after().controller().equals(viewer)) hero = change.card().id();
        if (change.resource() != null) {
            var resource = change.resource();
            String key = switch (resource.resource()) {
                case ENERGY -> "energy"; case MAXIMUM_ENERGY -> "maximum_energy"; case ENERGY_CAP -> "energy_cap";
                case CREATURE_LIMIT -> "creature_limit"; case HAND_LIMIT -> "hand_limit"; case ITEM_LIMIT -> "item_limit";case TOKEN -> "token:" + resource.token();
            };
            var values = new LinkedHashMap<>(resource.participant().equals(viewer) ? own : enemy); values.put(key, resource.after());
            if (resource.participant().equals(viewer)) own = Map.copyOf(values); else enemy = Map.copyOf(values);
        }
        displayedView = new Battle.View(old.id(), old.revision(), stage, turn, active, hero, old.reversed(), winner, draw, own, old.cards(), choice, enemy,stage==Battle.Stage.MULLIGAN?old.opening():null);
        refreshTokens(true);
    }

    public void finishDisplay(BattleChange change) {
        if (change.card() != null) {
            var card=object(change.card().id());card.displayed=permitted(change.card().after());card.presentationBefore=null;
            refreshTokens(true);
        }
    }
    public void displayBaseline(Battle.View snapshot) {
        displayedView = snapshot; cards.values().forEach(card -> {card.displayed=null;card.presentationBefore=null;});
        snapshot.cards().forEach(card -> object(card.id()).displayed = permitted(card));
        refreshTokens(true);
    }
    /** The presentation queue pins identities until its batch fence, not until the end of battle. */
    public Runnable retain(List<BattleChange> changes, Battle.View snapshot) {
        Set<Long> ids = new HashSet<>(); snapshot.cards().forEach(card -> ids.add(card.id()));
        for (var change : changes) {
            if (change.card() != null) ids.add(change.card().id());
            if (change.source() != null) ids.add(change.source().id());
            if (change.action() != null) {
                ids.add(change.action().source());
                if (change.action().target() > 0) ids.add(change.action().target());
            }
        }
        ids.forEach(id -> retained.merge(id, 1, Integer::sum));
        return () -> ids.forEach(id -> retained.computeIfPresent(id, (key, count) -> count <= 1 ? null : count - 1));
    }
    public boolean retained(long id) { return retained.containsKey(id); }
    public void collect(Set<Long> visualOwners) {
        cards.entrySet().removeIf(entry -> entry.getValue().confirmed == null && !retained(entry.getKey()) && !visualOwners.contains(entry.getKey()));
    }
    void unavailable() { available = false; lastFacts = List.of(); }
    private void clearBattle() { view = displayedView = null; cards.clear();tokens.clear(); retained.clear(); history.clear(); changeSequence = 0; lastFacts = List.of(); available = false; sessionInfo = null; }
    void clear() { clearBattle(); lastAck = null; publication = null; sequence = 0; }
}
