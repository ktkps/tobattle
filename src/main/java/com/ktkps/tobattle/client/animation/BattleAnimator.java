package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.client.audio.BattleAudio.Cue;
import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.ktkps.tobattle.client.table.TableMovement;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol;
import java.util.*;

/** Compiles accepted changes into visual dependencies; never executes rules or constructs CardViews. */
public final class BattleAnimator {
    public static final class Card {
        public final long id;
        public final ClientBattleState.CardObject identity;
        public final TableMovement.Body motion;
        public float width = 72, height = 100, burn, dissolve;
        public float flip=1,scale=1;
        public CardStateTransition transition;
        public boolean retired, inFlight;
        private Card(long id, ClientBattleState.CardObject identity, TableMovement.Body motion) {
            this.id = id; this.identity = Objects.requireNonNull(identity); this.motion = motion;
        }
        public Battle.CardView shown() { return identity.displayed(); }
        public float x() { return motion.x(); }
        public float y() { return motion.y(); }
        public float angle() { return motion.angle(); }
    }
    private static final class Batch {
        private Runnable release;
        Batch(Runnable release) { this.release = release; }
        void release() { if (release != null) { var action = release; release = null; action.run(); } }
    }
    private record Attack(long source, long target, double originX, double originY, double x, double y) {}
    private record Offset(double x, double y) {}
    private final ClientBattleState model;
    private final TableMovement movement;
    private final CardArrangement arrangement;
    private final SlotTokenAnimations slotTokens;
    private final OpeningAnimator opening;
    private final UUID viewer;
    private final AnimationPlan plan = new AnimationPlan();
    private final Map<Long, Card> cards = new LinkedHashMap<>();
    private final Map<Long, Attack> attacks = new HashMap<>();
    private final Map<Long, Long> plannedAttacks = new HashMap<>();
    private final Map<Long,Long> plannedAbsorptions=new HashMap<>();
    private final Set<Batch> batches = new HashSet<>();
    private final Map<Long,DamageImpact> impacts=new LinkedHashMap<>();
    private final Map<Long,BurnTrail> burns=new LinkedHashMap<>();
    private AnimationPlan.Node tail;
    private UUID battle;
    private long clock;
    private TurnTransition turnTransition;
    private BattleResult result;
    private boolean announceResult;
    private final java.util.function.Consumer<Cue> audio;

    public BattleAnimator(ClientBattleState model, UUID viewer, TableMovement movement, CardArrangement arrangement,
                          java.util.function.Consumer<Cue> audio) {
        this.model = model; this.viewer = viewer; this.movement = movement; this.arrangement = arrangement;
        this.slotTokens=new SlotTokenAnimations(model,movement,arrangement);
        this.opening=new OpeningAnimator(model,movement,arrangement,() -> hand(true));
        this.audio=audio;
    }
    public UUID viewer() { return viewer; }
    public Battle.View view() { return model.displayedView(); }
    public TableMovement movement() { return movement; }
    public Map<Long,SlotTokenAnimations.Visual> tokenVisuals(){return slotTokens.visuals();}
    public OpeningPresentation opening(){return opening.presentation();}
    public Collection<Card> cards() { return Collections.unmodifiableCollection(cards.values()); }
    public Card card(long id) { return cards.get(id); }
    public boolean busy() { return plan.busy(); }
    public boolean locked(long id) {return plan.active(id) || attacks.values().stream().anyMatch(attack -> attack.source==id || attack.target==id)
            || impacts.values().stream().anyMatch(impact -> impact.card()==id);}
    public List<DamageImpact> impacts() {return List.copyOf(impacts.values());}
    public List<BurnTrail> burns() {return List.copyOf(burns.values());}
    public TurnTransition turnTransition() { return turnTransition; }
    public BattleResult result(){return result;}
    public List<BattleHistory.Entry> actionHistory() { return model.history().entries(); }
    public void raise(long id) { movement.raise(id); }
    private Card object(long id) {
        return cards.computeIfAbsent(id, key -> {
            return new Card(key, model.cards().get(key), movement.body(key));
        });
    }
    private void cancelPlan() {
        try { plan.cancel(); }
        finally {
            opening.reset(false);
            tail = null; turnTransition=null;result=null;announceResult=false; impacts.clear();burns.clear(); attacks.clear(); plannedAttacks.clear();plannedAbsorptions.clear();slotTokens.clear(); batches.forEach(Batch::release); batches.clear();
            for (var card : cards.values()) {
                movement.endAnimation(card.id); card.burn = card.dissolve = 0;card.transition=null;
                card.inFlight = false;
                card.flip=card.scale=1;
            }
        }
    }
    public void clear() { cancelPlan(); cards.clear(); battle = null; clock = 0; }
    public void recover() {
        cancelPlan();
        if (model.view() != null) { battle = model.view().id(); reconcile(model.view());opening.reset(model.view().stage()==Battle.Stage.MULLIGAN); }
    }
    public void accept(BattleProtocol.Message message) {
        if (message.kind() == BattleProtocol.Kind.CLOSED) { clear(); return; }
        if (message.snapshot() == null) return;
        var snapshot = message.snapshot(); var changes = model.lastFacts();
        if(snapshot.stage()==Battle.Stage.MULLIGAN)opening.synchronize(message.session());
        boolean interrupt = changes.stream().anyMatch(change -> change.outcome() != null
                && Set.of("SURRENDER", "DISCONNECT").contains(change.outcome().reason()));
        if (!snapshot.id().equals(battle) || message.baseline() || interrupt || snapshot.stage() == Battle.Stage.FAULTED) {
            boolean fresh=!snapshot.id().equals(battle);
            cancelPlan(); battle = snapshot.id(); reconcile(snapshot);
            opening.reset(snapshot.stage()==Battle.Stage.MULLIGAN);
            if(fresh && snapshot.stage()==Battle.Stage.MULLIGAN)tail=plan.add(Set.of(),.36,List.of(),opening.transition(null));
            if(interrupt && snapshot.stage()==Battle.Stage.FINISHED)announceResult=true;
            return;
        }
        if (changes.isEmpty() && !busy()) { reconcile(snapshot); return; }
        // A batch pins every referenced identity until its fence, including nested attack sources.
        var batch = new Batch(model.retain(changes, snapshot)); batches.add(batch);
        List<AnimationPlan.Node> frontier = tail == null ? List.of() : List.of(tail);
        var deaths = deathWindows(changes);
        for (int index = 0; index < changes.size();) {
            int end = deaths.getOrDefault(index, index);
            var first = changes.get(index);
            if(end==index && first.kind()==BattleChange.Kind.CARD_MOVED && (first.cause().equals("MULLIGAN_RETURN") || first.cause().equals("MULLIGAN_DRAW")))
                while(end+1<changes.size() && changes.get(end+1).kind()==first.kind() && changes.get(end+1).cause().equals(first.cause()))end++;
            if (end == index && health(first) && first.group() > 0) {
                while (end + 1 < changes.size() && health(changes.get(end + 1))
                        && changes.get(end + 1).group() == first.group()) end++;
            }
            if (end == index) {
                frontier = List.of(add(first, frontier));
            } else {
                // Independent identities share the predecessor. Writes to the same identity remain ordered.
                Map<Long, AnimationPlan.Node> lanes = new LinkedHashMap<>();
                for (int current = index; current <= end; current++) {
                    var change = changes.get(current); long id = change.card().id();
                    var dependencies = lanes.containsKey(id) ? List.of(lanes.get(id)) : frontier;
                    lanes.put(id, add(change, dependencies));
                }
                frontier = List.of(plan.add(Set.copyOf(lanes.keySet()), 0, List.copyOf(lanes.values()), new AnimationPlan.Effect() {}));
            }
            index = end + 1;
        }
        tail = plan.add(Set.of(), 0, frontier, new AnimationPlan.Effect() {
            @Override public void finish() {
                reconcile(snapshot); batch.release(); batches.remove(batch);
            }
        });
    }
    private static boolean health(BattleChange change) {
        return change.card() != null && (change.kind() == BattleChange.Kind.DAMAGE_APPLIED
                || change.kind() == BattleChange.Kind.HEALTH_RESTORED || change.kind() == BattleChange.Kind.CARD_CHANGED);
    }
    /** Explicit death-group markers connect their preceding movement; no future faces or inferred deaths. */
    private static Map<Integer, Integer> deathWindows(List<BattleChange> changes) {
        Map<Long, Integer> moves = new HashMap<>();
        Map<Long, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < changes.size(); i++) {
            var change = changes.get(i);
            if (change.kind() == BattleChange.Kind.CARD_MOVED) moves.put(change.card().id(), i);
            if (change.kind() == BattleChange.Kind.CREATURE_DIED && change.group() > 0) {
                var start = moves.get(change.card().id());
                if (start != null) { var indices = groups.computeIfAbsent(change.group(), ignored -> new ArrayList<>()); indices.add(start); indices.add(i); }
            }
        }
        Map<Integer, Integer> windows = new LinkedHashMap<>();
        for (var indices : groups.values()) {
            int start = Collections.min(indices), end = Collections.max(indices);
            Set<Long> ids = new HashSet<>();
            indices.forEach(index -> ids.add(changes.get(index).card().id()));
            boolean independent = true;
            for (int i = start; i <= end; i++) {
                var change = changes.get(i);
                if (change.card() == null || !ids.contains(change.card().id()) || !switch (change.kind()) {
                    case CARD_MOVED, CARD_BURNED, CARD_DEPARTED, CREATURE_DIED -> true;
                    default -> false;
                }) { independent = false; break; }
            }
            if (independent) windows.put(start, end);
        }
        return windows;
    }
    private AnimationPlan.Node add(BattleChange change, List<AnimationPlan.Node> dependencies) {
        if(change.turn()!=null && change.turn().before()==Battle.Stage.MULLIGAN && change.turn().after()==Battle.Stage.START){
            var preview=plan.add(Set.of(),.25,dependencies,new AnimationPlan.Effect(){});
            return plan.add(Set.of(),.85,List.of(preview),opening.transition(change));
        }
        if(change.kind()==BattleChange.Kind.BUILDING_UPGRADED && change.source()!=null)
            plannedAbsorptions.put(change.source().id(),change.card().id());
        if(change.kind()==BattleChange.Kind.CARD_MOVED && change.cause().equals("BUILDING_ABSORBED")){
            var target=plannedAbsorptions.remove(change.card().id());
            if(target!=null)return plan.add(Set.of(change.card().id(),target),.58,dependencies,absorb(change,target));
        }
        var trace = change.action();
        if (trace != null && trace.kind() == BattleChange.ActionKind.ATTACK
                && (change.kind() == BattleChange.Kind.ACTION_STARTED || change.kind() == BattleChange.Kind.ACTION_FINISHED)) {
            if (change.kind() == BattleChange.Kind.ACTION_STARTED) plannedAttacks.put(trace.id(), trace.source());
            else plannedAttacks.remove(trace.id());
            return plan.add(trace.target() > 0 && trace.target() != trace.source() ? Set.of(trace.source(), trace.target()) : Set.of(trace.source()), .26,
                    dependencies, attack(change));
        }
        if (change.outcome() != null && !plannedAttacks.isEmpty()) {
            // Lethal resolution may terminate a server action before ACTION_FINISHED is emitted.
            dependencies = List.of(plan.add(Set.copyOf(plannedAttacks.values()), .26, dependencies, returnAttacks()));
            plannedAttacks.clear();
        }
        double seconds = switch (change.kind()) {
            case CARD_MOVED -> change.card().after() == null || change.card().after().zone() == Battle.Zone.VOID ? .25
                    : change.card().after().zone() == Battle.Zone.ASH ? BurnTrail.DURATION
                    : closedPileDraw(change)? .54 : change.card().after().zone()==Battle.Zone.PLAY_AREA?.32:.28;
            case DAMAGE_APPLIED, HEALTH_RESTORED, CARD_CHANGED -> .22;
            case FATIGUE -> .24;
            case CARD_CREATED -> change.card().before() == null && change.card().after() != null
                    && (change.card().after().zone() == Battle.Zone.PLAY_AREA || change.card().after().zone() == Battle.Zone.HAND) ? .18 : 0;
            case CARD_REVEALED -> .14;
            default -> 0;
        };
        var transition=CardStateTransition.start(change);
        if(transition!=null)seconds=Math.max(seconds,transition.duration());
        var slots=slotTokens.transition(change);
        var effect=change(change,seconds);
        AnimationPlan.Effect composed=slots==null?effect:new AnimationPlan.Effect(){
            @Override public void enter(){slots.before();effect.enter();slots.changed();}
            @Override public void sample(double progress){effect.sample(progress);}
            @Override public void finish(){effect.finish();slots.changed();}
            @Override public void cancel(){try{effect.cancel();}finally{slots.cancel();}}
        };
        var node=plan.add(change.card() == null ? Set.of() : Set.of(change.card().id()), seconds, dependencies,composed);
        return slots==null?node:plan.add(change.card()==null?Set.of():Set.of(change.card().id()),.36,List.of(node),slots);
    }
    private AnimationPlan.Effect absorb(BattleChange change,long targetId){
        return new AnimationPlan.Effect(){
            private Card copy,target;
            private BoardGeometry.Pose from,to;
            @Override public void enter(){
                model.beginDisplay(change);
                copy=object(change.card().id());target=object(targetId);
                if(copy.shown()==null || target.shown()==null){copy=null;target=null;return;}
                if(!copy.motion.placed())movement.seed(copy.id,arrangement.origin(copy.shown()));
                if(!target.motion.placed())movement.seed(target.id,arrangement.target(target.shown()));
                from=copy.motion.visualPose();to=target.motion.visualPose();
                copy.retired=false;copy.inFlight=true;
                movement.animate(copy.id);movement.animate(target.id);raise(copy.id);audio.accept(Cue.PLAY);
                target.transition=new CardStateTransition(CardStateTransition.Kind.UPGRADE,CardStateTransition.Tone.BOOST,0);
            }
            @Override public void sample(double progress){
                if(copy==null)return;
                double p=Math.clamp((progress-.12)/.78,0,1),smooth=p*p*(3-2*p);
                movement.animationPose(copy.id,from,to,smooth);
                movement.animationOffset(copy.id,0,-Math.sin(p*Math.PI)*7);
                copy.scale=(float)(1-.96*smooth);copy.dissolve=(float)Math.clamp((progress-.7)/.3,0,1);
                target.scale=1+(float)Math.sin(Math.clamp((progress-.45)/.55,0,1)*Math.PI)*.09f;
                target.transition=target.transition.sample(progress);
            }
            @Override public void finish(){
                model.finishDisplay(change);
                if(copy!=null){copy.retired=true;audio.accept(Cue.BOOST);}cancel();
            }
            @Override public void cancel(){
                if(copy!=null){copy.inFlight=false;copy.scale=1;copy.dissolve=0;movement.endAnimation(copy.id);}
                if(target!=null){target.scale=1;target.transition=null;movement.endAnimation(target.id);}
            }
        };
    }
    private AnimationPlan.Effect returnAttacks() {
        return new AnimationPlan.Effect() {
            private final Map<Long, Offset> returning = new LinkedHashMap<>();
            @Override public void enter() {
                for (var attack : attacks.values()) {
                    var source = cards.get(attack.source); if (source == null) continue;
                    var base = source.motion.pose(); var drawn = source.motion.visualPose();
                    returning.put(source.id, new Offset(drawn.x() - base.x(), drawn.y() - base.y()));
                }
            }
            @Override public void sample(double progress) {
                returning.forEach((id, offset) -> movement.animationOffset(id, offset.x() * (1 - ease(progress)), offset.y() * (1 - ease(progress))));
            }
            @Override public void finish() {
                var participants=new HashSet<Long>();
                attacks.values().forEach(attack -> {participants.add(attack.source);participants.add(attack.target);});
                attacks.clear();participants.forEach(movement::endAnimation);
            }
            @Override public void cancel() { returning.keySet().forEach(movement::endAnimation); }
        };
    }
    private AnimationPlan.Effect attack(BattleChange change) {
        var trace = change.action(); boolean starting = change.kind() == BattleChange.Kind.ACTION_STARTED;
        return new AnimationPlan.Effect() {
            private Attack motion;
            @Override public void enter() {
                model.beginDisplay(change);
                var source = cards.get(trace.source()); var target = cards.get(trace.target());
                // Counter-damage may retire the attacker before ACTION_FINISHED. Its target still needs releasing.
                if(!starting){
                    motion=attacks.get(trace.id());
                    if(motion!=null && source!=null && !source.retired)movement.animate(source.id);
                    return;
                }
                if (source == null || source.retired) return;
                if (target != null && !target.retired) {
                    audio.accept(Cue.ATTACK);
                    var base = source.motion.pose(); var from = source.motion.visualPose(); var to = target.motion.visualPose();
                    double dx=to.x()-from.x(),dy=to.y()-from.y(),length=Math.hypot(dx,dy);
                    // Reach the target's edge, leaving only a small overlap for a readable impact.
                    double travel=length>.001?Math.max(0,length-8)/length:0;
                    motion = new Attack(source.id,target.id,from.x() - base.x(), from.y() - base.y(),dx*travel,dy*travel);
                    attacks.put(trace.id(), motion);
                    movement.animate(target.id);
                    raise(source.id);
                }
                if (motion != null) movement.animate(source.id);
            }
            @Override public void sample(double progress) {
                if (motion == null) return;
                // A short anticipation, a fast strike, then a softer separate return after damage.
                double value=starting?(progress<.28?-.075*ease(progress/.28):-.075+1.075*ease((progress-.28)/.72))
                        :1-(progress*progress*(3-2*progress));
                movement.animationOffset(motion.source, motion.originX + motion.x * value, motion.originY + motion.y * value);
            }
            @Override public void finish() {
                model.finishDisplay(change);
                if (!starting) {
                    attacks.remove(trace.id());
                    if (motion != null) movement.animationOffset(motion.source, motion.originX, motion.originY);
                    if(motion!=null)for(long id:new long[]{motion.source,motion.target})
                        if(attacks.values().stream().noneMatch(attack -> attack.source==id || attack.target==id))movement.endAnimation(id);
                }
            }
            @Override public void cancel() {
                movement.endAnimation(trace.source());if(trace.target()>0)movement.endAnimation(trace.target());
            }
        };
    }
    private AnimationPlan.Effect change(BattleChange change, double seconds) {
        var delta = change.card();
        boolean moved = change.kind() == BattleChange.Kind.CARD_MOVED;
        var destination = delta == null || delta.after() == null ? null : delta.after().zone();
        boolean burn = moved && destination == Battle.Zone.ASH;
        boolean destroy = moved && (destination == null || destination == Battle.Zone.VOID);
        boolean appear = change.kind() == BattleChange.Kind.CARD_CREATED && seconds > 0;
        boolean draw=closedPileDraw(change);
        boolean play=moved && destination==Battle.Zone.PLAY_AREA;
        boolean revealPlay=play && delta.before()!=null && delta.before().face()==null && delta.after().face()!=null;
        var transition=CardStateTransition.start(change);
        return new AnimationPlan.Effect() {
            private Card card;
            private BoardGeometry.Pose from;
            @Override public void enter() {
                var previous = view(); long previousTurn = previous == null ? -1 : previous.turn();
                model.beginDisplay(change);
                if (view() != null && view().turn() != previousTurn) {
                    boolean own=view().activePlayer().equals(viewer);
                    turnTransition=new TurnTransition(view().turn(),own,0);
                    audio.accept(own?Cue.OWN_TURN:Cue.ENEMY_TURN);
                }
                if(change.outcome()!=null) {
                    turnTransition=null;
                    announceResult=true;
                }
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED && change.health().amount()>0)audio.accept(Cue.DAMAGE);
                if(change.kind()==BattleChange.Kind.HEALTH_RESTORED && change.health().amount()>0)audio.accept(Cue.HEAL);
                if (delta == null) return;
                card = object(delta.id());
                card.transition=transition;
                if(transition!=null)switch(transition.kind()){
                    case STATS -> audio.accept(transition.tone()==CardStateTransition.Tone.WEAKEN?Cue.WEAKEN:Cue.BOOST);
                    case TRANSFORM -> audio.accept(Cue.TRANSFORM);
                    case HERO_ARRIVAL -> audio.accept(Cue.HERO_ARRIVAL);
                    default -> {}
                }
                card.retired = card.shown() == null || card.shown().zone() == Battle.Zone.VOID && !destroy;
                if (!card.motion.placed() && delta.before() != null) movement.seed(card.id, arrangement.origin(delta.before()));
                if (appear) {
                    movement.seed(card.id, arrangement.target(card.shown())); movement.animate(card.id); card.dissolve = 1;
                }
                if (moved) {
                    if(burn)audio.accept(Cue.BURN);
                    else if(destroy)audio.accept(Cue.DESTROY);
                    else if(destination==Battle.Zone.PLAY_AREA)audio.accept(Cue.PLAY);
                    else if(destination==Battle.Zone.HAND && delta.before()!=null && delta.before().zone()==Battle.Zone.DRAW)audio.accept(Cue.DRAW);
                    card.inFlight = true; movement.animate(card.id);
                    if(draw || revealPlay)card.flip=0;
                    if (burn) movement.clampForBurn(card.id);
                    from = card.motion.pose();
                }
                if (change.kind() == BattleChange.Kind.CARD_POSITIONED) movement.displayedPosition(card.id);
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED && change.health().amount()>0)
                    impacts.put(change.sequence(),new DamageImpact(change.sequence(),card.id,card.motion.visualPose(),
                            change.health().amount(),change.health().after()<=0,0));
                if(burn)burns.put(change.sequence(),new BurnTrail(change.sequence(),card.id,card.motion.pose(),
                        !card.shown().controller().equals(viewer),0));
            }
            @Override public void sample(double progress) {
                if (card == null) return;
                if(transition!=null)card.transition=transition.sample(progress);
                if (burn) {
                    card.burn = (float)progress;
                    var trail=burns.get(change.sequence());
                    if(trail!=null)burns.put(change.sequence(),new BurnTrail(trail.sequence(),trail.card(),trail.pose(),trail.reverseFace(),
                            Math.max(trail.age(),(float)progress*BurnTrail.DURATION)));
                }
                else if (destroy) card.dissolve = (float)progress;
                else if (appear) card.dissolve = (float)(1 - progress);
                else if (moved && delta.after() != null) {
                    movement.animationPose(card.id, from, arrangement.canonical(arrangement.target(delta.after())), ease(progress));
                    if(draw){
                        double arc=Math.sin(progress*Math.PI)*8*(card.shown().controller().equals(viewer)?-1:1)*(arrangement.reversed()?-1:1);
                        movement.animationOffset(card.id,0,arc);
                    }
                    if(draw || revealPlay){
                        double t=Math.clamp((progress-.16)/.64,0,1);card.flip=(float)(t*t*(3-2*t));
                    }
                    if(play)card.scale=1+(float)Math.sin(progress*Math.PI)*.075f;
                }
            }
            @Override public void finish() {
                model.finishDisplay(change);
                if (card == null) return;
                if (moved) { card.inFlight = false;card.flip=card.scale=1; movement.endAnimation(card.id); }
                if (appear) { card.dissolve = 0; movement.endAnimation(card.id); }
                if (burn || destroy) { card.retired = true; card.burn = card.dissolve = 0; }
                card.transition=null;
            }
            @Override public void cancel() {
                if(card!=null)card.transition=null;
                if (card != null && (moved || appear)){card.flip=card.scale=1;movement.endAnimation(card.id);}
            }
        };
    }
    private static boolean closedPileDraw(BattleChange change) {
        var delta=change.card();
        return change.kind()==BattleChange.Kind.CARD_MOVED && delta!=null && delta.before()!=null && delta.after()!=null
                && (delta.before().zone()==Battle.Zone.DRAW || delta.before().zone()==Battle.Zone.DISCARD) && delta.after().zone()==Battle.Zone.HAND;
    }
    private void enqueueReturns() {
        var pending=model.takeReturns();if(pending.isEmpty())return;
        var before=tail==null?List.<AnimationPlan.Node>of():List.of(tail);
        var ends=new ArrayList<AnimationPlan.Node>();
        pending.forEach((id,gesture) -> ends.add(plan.add(Set.of(id),.32,before,new AnimationPlan.Effect(){
            private Card card;
            private BoardGeometry.Pose from;
            @Override public void enter(){
                var identity=model.cards().get(id);
                if(identity==null || identity.gesture()==null || !identity.gesture().correlation().equals(gesture.correlation())
                        || identity.confirmed()==null || identity.confirmed().zone()!=Battle.Zone.HAND
                        || identity.displayed()==null || identity.displayed().zone()!=Battle.Zone.HAND)return;
                card=object(id);card.retired=false;card.inFlight=true;card.flip=1;
                from=card.motion.pose();movement.animate(id);raise(id);audio.accept(Cue.RETURN);
            }
            @Override public void sample(double progress){
                if(card==null)return;
                movement.animationPose(id,from,arrangement.canonical(arrangement.target(card.shown())),ease(progress));
                movement.animationOffset(id,0,Math.sin(progress*Math.PI)*3*(arrangement.reversed()?-1:1));
            }
            @Override public void finish(){
                if(card!=null){card.inFlight=false;movement.endAnimation(id);}
                model.finishReturn(id,gesture.correlation());
            }
            @Override public void cancel(){
                if(card!=null){card.inFlight=false;movement.endAnimation(id);}
                model.finishReturn(id,gesture.correlation());
            }
        })));
        tail=plan.add(Set.of(),0,ends,new AnimationPlan.Effect(){});
    }
    private static double ease(double value) { return 1 - Math.pow(1 - value, 3); }
    private void reconcile(Battle.View snapshot) {
        model.displayBaseline(snapshot);
        cards.values().forEach(card -> { card.retired = true; card.inFlight = false; });
        for (var incoming : snapshot.cards()) object(incoming.id()).retired = false;
    }
    private void arrange(double dt) {
        var layout = arrangement.layout();
        movement.project(layout, arrangement.reversed());
        for (var card : cards.values()) {
            card.width = layout.cardWidth; card.height = layout.cardHeight;
            if(opening()!=null && card.shown()!=null && card.shown().controller().equals(viewer)
                    && (card.shown().zone()==Battle.Zone.HAND || card.inFlight)){
                float mix=opening().strength();
                card.width=layout.cardWidth+(layout.openingCardWidth()-layout.cardWidth)*mix;
                card.height=layout.cardHeight+(layout.openingCardWidth()*200/144-layout.cardHeight)*mix;
            }
            if (card.shown() == null || card.retired) continue;
            // Layout is subordinate to capture, inertia, waiting, remote movement and mandatory animation.
            movement.layout(card.id, arrangement.target(card.shown()), dt,
                    card.shown().zone() == Battle.Zone.HAND);
        }
    }
    public double advance(BattleLayout layout) {
        arrangement.resize(layout); movement.project(layout, arrangement.reversed());
        enqueueReturns();
        long now = System.nanoTime(); double dt = clock == 0 ? 0 : Math.max(0, (now - clock) / 1e9); clock = now;
        impacts.replaceAll((id,impact) -> new DamageImpact(impact.sequence(),impact.card(),impact.pose(),impact.amount(),impact.fatal(),impact.age()+(float)dt));
        impacts.values().removeIf(impact -> impact.age()>=DamageImpact.DURATION);
        burns.replaceAll((id,trail) -> new BurnTrail(trail.sequence(),trail.card(),trail.pose(),trail.reverseFace(),trail.age()+(float)dt));
        burns.values().removeIf(trail -> trail.age()>=BurnTrail.DURATION+BurnTrail.TAIL);
        if(turnTransition!=null){
            float progress=turnTransition.progress()+(float)dt/TurnTransition.DURATION;
            turnTransition=progress>=1?null:new TurnTransition(turnTransition.number(),turnTransition.own(),progress);
        }
        if(result!=null)result=new BattleResult(result.kind(),Math.min(60,result.age()+(float)dt),result.skipped());
        plan.advance(now / 1e9);
        if(result==null && view()!=null && view().stage()==Battle.Stage.FINISHED && !busy() && impacts.isEmpty() && burns.isEmpty()){
            var kind=view().draw()?BattleResult.Kind.DRAW:viewer.equals(view().winner())?BattleResult.Kind.VICTORY:BattleResult.Kind.DEFEAT;
            result=new BattleResult(kind,0);
            if(announceResult && kind!=BattleResult.Kind.DRAW)audio.accept(kind==BattleResult.Kind.VICTORY?Cue.VICTORY:Cue.DEFEAT);
            announceResult=false;
        }
        return dt;
    }
    public void skipResultAnimation(){if(result!=null&&!result.skipped())result=new BattleResult(result.kind(),result.age(),true);}
    public void skipTerminalPresentation(){
        var snapshot=model.view();
        if(snapshot==null||snapshot.stage()!=Battle.Stage.FINISHED&&snapshot.stage()!=Battle.Stage.FAULTED)return;
        cancelPlan();battle=snapshot.id();reconcile(snapshot);
        if(snapshot.stage()==Battle.Stage.FINISHED){var kind=snapshot.draw()?BattleResult.Kind.DRAW:viewer.equals(snapshot.winner())?BattleResult.Kind.VICTORY:BattleResult.Kind.DEFEAT;result=new BattleResult(kind,1,true);}
    }
    public void arrange(BattleLayout layout,int hover,double dt) {
        arrangement.configure(layout,hover);arrange(dt);
    }
    public void collect(long held) {
        cards.entrySet().removeIf(entry -> entry.getKey() != held && !movement.owns(entry.getKey()) && entry.getValue().retired
                && entry.getValue().identity.confirmed() == null && !model.retained(entry.getKey()));
        movement.collect(cards.keySet()); model.collect(cards.keySet());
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
