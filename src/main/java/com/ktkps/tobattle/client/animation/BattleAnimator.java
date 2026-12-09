package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.client.audio.BattleAudio.Cue;
import com.ktkps.tobattle.client.audio.BattleSound;
import com.ktkps.tobattle.client.audio.BattleSoundPlan;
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
        public float flip=1,scale=1,equipmentPulse,lift,pitch;
        public CardStateTransition transition;
        public boolean retired, inFlight, deathPresented;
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
    private static final class Attack {
        final long source,target;final CardClash path;final com.ktkps.tobattle.core.CardSide incoming;
        final Map<Long,Battle.IncomingDamage> forecast;final Set<Long> fatal=new HashSet<>();boolean recovered,contactShown,landed;
        Attack(long source,long target,CardClash path,com.ktkps.tobattle.core.CardSide incoming,Map<Long,Battle.IncomingDamage> forecast){this.source=source;this.target=target;this.path=path;this.incoming=incoming;this.forecast=Map.copyOf(forecast);}
        long source(){return source;}long target(){return target;}com.ktkps.tobattle.core.CardSide incoming(){return incoming;}
    }
    private final ClientBattleState model;
    private final TableMovement movement;
    private final CardArrangement arrangement;
    private final SlotTokenAnimations slotTokens;
    private final OpeningAnimator opening;
    private final UUID viewer;
    private final AnimationPlan plan = new AnimationPlan();
    private final EffectFlights effectFlights;
    private final Map<Long, Card> cards = new LinkedHashMap<>();
    private final Map<Long, Attack> attacks = new HashMap<>();
    private static final class Ejection {
        final CardImpactFlight flight;final long began;boolean landed;
        Ejection(CardImpactFlight flight,long began){this.flight=flight;this.began=began;}
        CardImpactFlight flight(){return flight;}long began(){return began;}
    }
    private final Map<Long,Ejection> ejections=new HashMap<>();
    private final Map<Long, BattleChange.Trace> plannedAttacks = new HashMap<>();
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
    private final java.util.function.Consumer<BattleSound> audio;

    public BattleAnimator(ClientBattleState model, UUID viewer, TableMovement movement, CardArrangement arrangement,
                          java.util.function.Consumer<BattleSound> audio) {
        effectFlights=new EffectFlights(id->{var c=cards.get(id);return c==null||c.retired?null:c.motion.pose();});
        this.model = model; this.viewer = viewer; this.movement = movement; this.arrangement = arrangement;
        this.slotTokens=new SlotTokenAnimations(model,movement,arrangement);
        this.opening=new OpeningAnimator(model,movement,arrangement,() -> hand(true));
        this.audio=audio;
    }
    private long localSound;
    private void sound(Cue cue){audio.accept(new BattleSound(cue,0,++localSound,0,null));}
    private void sound(Cue cue,BattleChange change){audio.accept(BattleSound.of(cue,change));}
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
    public Map<Long,List<Battle.AttackRay>> executingTargets(){
        var result=new LinkedHashMap<Long,List<Battle.AttackRay>>();
        for(var attack:attacks.values())if(attack.incoming()!=null)
            result.put(attack.source(),List.of(new Battle.AttackRay(com.ktkps.tobattle.core.CardSide.FRONT,attack.target(),attack.incoming()==null?com.ktkps.tobattle.core.CardSide.FRONT:attack.incoming())));
        return Map.copyOf(result);
    }
    public List<EffectFlights.Visual> effectFlights(){return effectFlights.visuals();}
    public List<DamageImpact> impacts() {return List.copyOf(impacts.values());}
    public Map<Long,Battle.IncomingDamage> executingDamage(){
        var result=new LinkedHashMap<Long,Battle.IncomingDamage>();for(var attack:attacks.values())if(!attack.contactShown)result.putAll(attack.forecast);return Map.copyOf(result);
    }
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
            opening.reset(false);effectFlights.clear();
            tail = null; turnTransition=null;result=null;announceResult=false; impacts.clear();burns.clear(); attacks.clear();ejections.clear(); plannedAttacks.clear();plannedAbsorptions.clear();slotTokens.clear(); batches.forEach(Batch::release); batches.clear();
            for (var card : cards.values()) {
                movement.endAnimation(card.id); card.burn = card.dissolve = 0;card.transition=null;
                card.inFlight = false;card.deathPresented=false;
                card.flip=card.scale=1;card.equipmentPulse=card.lift=card.pitch=0;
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
        var soundPlan=new BattleSoundPlan(changes);var attackDamage=attackDamage(changes);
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
                frontier = List.of(add(first, frontier,soundPlan,attackDamage));
            } else {
                // Independent identities share the predecessor. Writes to the same identity remain ordered.
                Map<Long, AnimationPlan.Node> lanes = new LinkedHashMap<>();
                for (int current = index; current <= end; current++) {
                    var change = changes.get(current); long id = change.card().id();
                    var dependencies = lanes.containsKey(id) ? List.of(lanes.get(id)) : frontier;
                    lanes.put(id, add(change, dependencies,soundPlan,attackDamage));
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
    /** During a committed clash the wind-up may show its already-disclosed receipts, never recompute damage. */
    private static Map<Long,Map<Long,Battle.IncomingDamage>> attackDamage(List<BattleChange> changes){
        var result=new LinkedHashMap<Long,Map<Long,Battle.IncomingDamage>>();
        for(var change:changes){
            var trace=change.action();if(change.kind()!=BattleChange.Kind.DAMAGE_APPLIED||change.health().amount()<=0||trace==null||trace.kind()!=BattleChange.ActionKind.ATTACK)continue;
            long card=change.card().id();if(card!=trace.source()&&card!=trace.target())continue;
            var group=result.computeIfAbsent(trace.id(),ignored->new LinkedHashMap<>());var prior=group.get(card);
            group.put(card,new Battle.IncomingDamage(Math.addExact(prior==null?0:prior.amount(),change.health().amount()),change.health().fatal()||prior!=null&&prior.lethal()));
        }
        return result;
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
    private AnimationPlan.Node add(BattleChange change, List<AnimationPlan.Node> dependencies,BattleSoundPlan soundPlan,Map<Long,Map<Long,Battle.IncomingDamage>> attackDamage) {
        if(change.turn()!=null && change.turn().before()==Battle.Stage.MULLIGAN && change.turn().after()==Battle.Stage.START){
            var preview=plan.add(Set.of(),.25,dependencies,new AnimationPlan.Effect(){});
            return plan.add(Set.of(),.85,List.of(preview),opening.transition(change));
        }
        if(change.kind()==BattleChange.Kind.BUILDING_UPGRADED && change.source()!=null)
            plannedAbsorptions.put(change.source().id(),change.card().id());
        if(change.kind()==BattleChange.Kind.CARD_MOVED && change.cause().equals("BUILDING_ABSORBED")){
            var target=plannedAbsorptions.remove(change.card().id());
            if(target!=null)return plan.add(Set.of(change.card().id(),target),CardAbsorption.DURATION,dependencies,absorb(change,target,false));
        }
        if(change.kind()==BattleChange.Kind.CARD_UPDATED&&change.cause().equals("ITEM_EQUIPPED")){
            long hero=change.card().id(),item=change.card().after().visibleStats().weapon();
            return plan.add(Set.of(hero,item),CardAbsorption.DURATION,dependencies,absorb(change,hero,true,item));
        }
        var trace = change.action();
        if (trace != null && trace.kind() == BattleChange.ActionKind.ATTACK
                && (change.kind() == BattleChange.Kind.ACTION_STARTED || change.kind() == BattleChange.Kind.ACTION_FINISHED)) {
            if (change.kind() == BattleChange.Kind.ACTION_STARTED) plannedAttacks.put(trace.id(), trace);
            else plannedAttacks.remove(trace.id());
            return plan.add(trace.target() > 0 && trace.target() != trace.source() ? Set.of(trace.source(), trace.target()) : Set.of(trace.source()), change.kind()==BattleChange.Kind.ACTION_STARTED?CardClash.APPROACH:CardClash.RECOVERY,
                    dependencies, attack(change,attackDamage.getOrDefault(trace.id(),Map.of())));
        }
        if (change.outcome() != null && !plannedAttacks.isEmpty()) {
            // Lethal resolution may terminate a server action before ACTION_FINISHED is emitted.
            dependencies = List.of(plan.add(plannedAttacks.values().stream().flatMap(t->java.util.stream.Stream.of(t.source(),t.target())).collect(java.util.stream.Collectors.toSet()), CardClash.RECOVERY, dependencies, returnAttacks()));
            plannedAttacks.clear();
        }
        boolean combatDeparture=change.kind()==BattleChange.Kind.CARD_MOVED&&change.card()!=null&&change.card().after()!=null
                &&(change.card().after().zone()==Battle.Zone.VOID||change.card().after().zone()==Battle.Zone.ASH)
                &&plannedAttacks.values().stream().anyMatch(t->t.source()==change.card().id()||t.target()==change.card().id());
        if(combatDeparture){boolean alreadyHit=attackDamage.values().stream().map(m->m.get(change.card().id())).anyMatch(d->d!=null&&d.lethal());
            dependencies=List.of(plan.add(Set.of(change.card().id()),CardImpactFlight.DURATION-(alreadyHit?CardClash.RECOVERY:0),dependencies,knockback(change.card().id(),change)));
        }
        var flight=effectFlights.travel(change);
        if(flight!=null)dependencies=List.of(plan.add(Set.of(change.card().id()),0,dependencies,flight));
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
        if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED&&plannedAttacks.values().stream().anyMatch(t->t.source()==change.card().id()||t.target()==change.card().id()))seconds=CardClash.RECOVERY;
        if(change.action()!=null&&change.action().kind()==BattleChange.ActionKind.ATTACK&&!health(change)&&change.card()!=null
                &&(change.kind()==BattleChange.Kind.CARD_UPDATED||change.kind()==BattleChange.Kind.CARD_RECALCULATED||change.kind()==BattleChange.Kind.WEAPON_WORN))seconds=0;
        if(change.cause().equals("EQUIPMENT_UPDATED"))seconds=0;
        var slots=slotTokens.transition(change);
        var effect=change(change,seconds,soundPlan);
        AnimationPlan.Effect composed=slots==null?effect:new AnimationPlan.Effect(){
            @Override public void enter(){slots.before();effect.enter();slots.changed();}
            @Override public void sample(double progress){effect.sample(progress);}
            @Override public void finish(){effect.finish();slots.changed();}
            @Override public void cancel(){try{effect.cancel();}finally{slots.cancel();}}
        };
        Set<Long> objects=change.card()==null?Set.of():Set.of(change.card().id());
        if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED){var clash=plannedAttacks.values().stream().filter(t->t.source()==change.card().id()||t.target()==change.card().id()).max(Comparator.comparingLong(BattleChange.Trace::id)).orElse(null);if(clash!=null)objects=Set.of(clash.source(),clash.target());}
        var node=plan.add(objects, seconds, dependencies,composed);
        var end=slots==null?node:plan.add(change.card()==null?Set.of():Set.of(change.card().id()),.36,List.of(node),slots);
        if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED&&change.health().fatal()&&change.card().portrait().visibleStats()!=null
                &&change.card().portrait().visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.HERO){
            var knocked=plan.add(Set.of(change.card().id()),CardImpactFlight.DURATION-CardClash.RECOVERY,List.of(end),knockback(change.card().id(),change));
            return plan.add(Set.of(change.card().id()),.4,List.of(knocked),defeatedHero(change.card().id()));
        }
        return end;
    }
    private void eject(long id,BattleChange change){
        if(ejections.containsKey(id))return;var card=cards.get(id);if(card==null||card.retired)return;
        var attack=activeAttack(id);double[] away;
        if(attack!=null)away=attack.path.away(id==attack.source);
        else{double a=Math.toRadians(card.motion.visualPose().angle());away=new double[]{-Math.sin(a),Math.cos(a)};}
        long seed=(battle==null?0:battle.getMostSignificantBits()^battle.getLeastSignificantBits())^id*0x9e3779b97f4a7c15L^change.root()^(change.action()==null?change.sequence():change.action().id());
        movement.animate(id);card.scale=1;ejections.put(id,new Ejection(CardImpactFlight.create(card.motion.visualPose(),away[0],away[1],seed),clock));
    }
    private AnimationPlan.Effect knockback(long id,BattleChange change){return new AnimationPlan.Effect(){
        @Override public void enter(){eject(id,change);}
        @Override public void cancel(){movement.endAnimation(id);}
    };}
    private AnimationPlan.Effect defeatedHero(long id){return new AnimationPlan.Effect(){
        @Override public void sample(double progress){var card=cards.get(id);if(card!=null)card.dissolve=(float)progress;}
        @Override public void finish(){ejections.remove(id);var card=cards.get(id);if(card!=null){card.deathPresented=true;card.retired=true;card.dissolve=0;card.scale=1;var stats=card.shown().visibleStats();if(stats!=null&&stats.weapon()!=0){var weapon=cards.get(stats.weapon());if(weapon!=null)weapon.retired=true;}}movement.endAnimation(id);}
        @Override public void cancel(){movement.endAnimation(id);}
    };}
    private AnimationPlan.Effect absorb(BattleChange change,long targetId,boolean equipment){return absorb(change,targetId,equipment,change.card().id());}
    private AnimationPlan.Effect absorb(BattleChange change,long targetId,boolean equipment,long sourceId){
        return new AnimationPlan.Effect(){
            private Card copy,target;
            private BoardGeometry.Pose from,to;
            private boolean reveal;
            @Override public void enter(){
                model.beginDisplay(change);
                copy=object(sourceId);target=object(targetId);
                if(copy.shown()==null || target.shown()==null){copy=null;target=null;return;}
                if(!copy.motion.placed())movement.seed(copy.id,arrangement.origin(copy.shown()));
                if(!target.motion.placed())movement.seed(target.id,arrangement.target(target.shown()));
                from=copy.motion.visualPose();to=target.motion.visualPose();
                if(equipment)to=equipmentAnchor(target);
                reveal=change.card().before()!=null&&change.card().before().face()==null&&change.card().after()!=null&&change.card().after().face()!=null;
                if(reveal)copy.flip=0;
                copy.retired=false;copy.inFlight=true;
                movement.animate(copy.id);movement.animate(target.id);raise(copy.id);
                if(!equipment)target.transition=new CardStateTransition(CardStateTransition.Kind.UPGRADE,CardStateTransition.Tone.BOOST,0);
            }
            @Override public void sample(double progress){
                if(copy==null)return;
                var motion=CardAbsorption.sample(progress);
                if(equipment)to=equipmentAnchor(target);
                movement.animationPose(copy.id,from,to,motion.travel());
                movement.animationOffset(copy.id,0,motion.arc());
                copy.scale=motion.scale();copy.dissolve=motion.dissolve();
                if(reveal)copy.flip=motion.reveal();
                if(equipment)target.equipmentPulse=motion.pulse();
                else{
                    target.scale=1+motion.pulse()*.09f;
                    target.transition=target.transition.sample(progress);
                }
            }
            @Override public void finish(){
                model.finishDisplay(change);
                if(copy!=null){copy.retired=!equipment;sound(equipment?Cue.EQUIP:Cue.UPGRADE,change);}cancel();
            }
            @Override public void cancel(){
                if(copy!=null){copy.inFlight=false;copy.flip=copy.scale=1;copy.dissolve=0;movement.endAnimation(copy.id);}
                if(target!=null){target.equipmentPulse=0;if(!equipment){target.scale=1;target.transition=null;}movement.endAnimation(target.id);}
            }
        };
    }
    private BoardGeometry.Pose equipmentAnchor(Card hero){
        var point=com.ktkps.tobattle.client.table.WeaponAttachment.geometry(
                new com.ktkps.tobattle.client.table.BattleFrame.Geometry(hero.x(),hero.y(),hero.angle(),hero.width,hero.height),
                !hero.shown().controller().equals(viewer));
        return arrangement.canonical(new BattleLayout.Point(point.x(),point.y(),point.angle()));
    }
    private Attack activeAttack(long card){return attacks.entrySet().stream().filter(e->e.getValue().source==card||e.getValue().target==card).max(Map.Entry.comparingByKey()).map(Map.Entry::getValue).orElse(null);}
    private void pose(long id,BoardGeometry.Pose position){var card=cards.get(id);if(card!=null&&!card.retired)movement.animationPose(id,position,position,1);}
    private void recover(Attack attack,double progress){
        if(attack.recovered)return;var frame=attack.path.recover(progress);
        if(!attack.fatal.contains(attack.source))pose(attack.source,frame.source());
        if(!attack.fatal.contains(attack.target))pose(attack.target,frame.target());
        for(long id:new long[]{attack.source,attack.target})if(!attack.fatal.contains(id))surface(id,CardClash.recoveryLift(progress),CardClash.recoveryPitch(progress));
        if(progress>=CardClash.LANDING&&!attack.landed){attack.landed=true;if(!attack.fatal.contains(attack.source)||!attack.fatal.contains(attack.target))sound(Cue.LAND);}
        if(progress>=1)attack.recovered=true;
    }
    private void releaseAttack(Attack attack){
        for(long id:new long[]{attack.source,attack.target})if(attacks.values().stream().noneMatch(other->other.source==id||other.target==id)){if(!ejections.containsKey(id))surface(id,0,0);movement.endAnimation(id);}
    }
    private void surface(long id,float lift,float pitch){var card=cards.get(id);if(card!=null){card.lift=lift;card.pitch=pitch;}}
    private AnimationPlan.Effect returnAttacks(){return new AnimationPlan.Effect(){
        @Override public void sample(double progress){attacks.values().forEach(attack->recover(attack,progress));}
        @Override public void finish(){var pending=List.copyOf(attacks.values());attacks.clear();pending.forEach(BattleAnimator.this::releaseAttack);}
        @Override public void cancel(){finish();}
    };}
    private AnimationPlan.Effect attack(BattleChange change,Map<Long,Battle.IncomingDamage> forecast){
        var trace=change.action();boolean starting=change.kind()==BattleChange.Kind.ACTION_STARTED;
        return new AnimationPlan.Effect(){
            private Attack motion;
            private boolean swung;
            @Override public void enter(){
                model.beginDisplay(change);var source=cards.get(trace.source());var target=cards.get(trace.target());
                if(!starting){motion=attacks.get(trace.id());return;}
                if(source==null||target==null||source.retired||target.retired)return;
                motion=new Attack(source.id,target.id,CardClash.between(source.motion.visualPose(),target.motion.visualPose()),trace.incoming(),forecast);
                attacks.put(trace.id(),motion);movement.animate(source.id);movement.animate(target.id);raise(target.id);raise(source.id);
            }
            @Override public void sample(double progress){
                if(motion==null)return;
                if(starting&&motion.path.strikeProgress(progress)>=.72&&!swung){swung=true;sound(Cue.SWING,change);}
                if(starting){var frame=motion.path.approach(progress);pose(motion.source,frame.source());pose(motion.target,frame.target());double p=motion.path.strikeProgress(progress);surface(motion.source,CardClash.approachLift(progress),CardClash.approachPitch(p));surface(motion.target,CardClash.approachLift(p),CardClash.approachPitch(p));}
                else recover(motion,progress);
            }
            @Override public void finish(){model.finishDisplay(change);if(!starting&&motion!=null){attacks.remove(trace.id());releaseAttack(motion);}}
            @Override public void cancel(){attacks.remove(trace.id());if(motion!=null)releaseAttack(motion);}
        };
    }
    private AnimationPlan.Effect change(BattleChange change, double seconds,BattleSoundPlan soundPlan) {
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
                    sound(own?Cue.OWN_TURN:Cue.ENEMY_TURN,change);
                }
                if(change.outcome()!=null) {
                    turnTransition=null;
                    announceResult=true;
                }
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED && change.health().amount()>0)sound(Cue.DAMAGE,change);
                if(change.kind()==BattleChange.Kind.HEALTH_RESTORED && change.health().amount()>0)sound(Cue.HEAL,change);
                if (delta == null) return;
                card = object(delta.id());
                card.transition=transition;
                if(transition!=null)switch(transition.kind()){
                    case STATS -> {var cue=soundPlan.stats(change);if(cue!=null)sound(cue,change);}
                    case TRANSFORM -> sound(Cue.TRANSFORM,change);
                    case HERO_ARRIVAL -> {}
                    default -> {}
                }
                // Later stat receipts cannot resurrect a hero whose death has already been shown.
                // A real revival or zone transition explicitly starts visible presentation again.
                if(card.deathPresented&&(moved||!deadHero(card.shown())))card.deathPresented=false;
                card.retired = card.shown() == null || card.shown().zone() == Battle.Zone.VOID && !destroy || deathRetired(card);
                if (!card.motion.placed() && delta.before() != null) movement.seed(card.id, arrangement.origin(delta.before()));
                if (appear) {
                    movement.seed(card.id, arrangement.target(card.shown())); movement.animate(card.id); card.dissolve = 1;
                }
                if (moved) {
                    if(destination!=Battle.Zone.VOID&&destination!=Battle.Zone.ASH)ejections.remove(card.id);
                    boolean creature=delta.before()!=null&&delta.before().visibleStats()!=null&&delta.before().visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.CREATURE;
                    if((burn||destroy)&&creature)sound(Cue.DEATH,change);
                    if(burn)sound(Cue.BURN,change);
                    else if(destroy&&!creature)sound(Cue.DESTROY,change);
                    else if(destination==Battle.Zone.HAND && delta.before()!=null && delta.before().zone()==Battle.Zone.DRAW)sound(Cue.DRAW,change);
                    card.inFlight = true; movement.animate(card.id);
                    if(draw || revealPlay)card.flip=0;
                    if (burn) movement.clampForBurn(card.id);
                    from = card.motion.pose();
                }
                if (change.kind() == BattleChange.Kind.CARD_POSITIONED) movement.displayedPosition(card.id);
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED && change.health().amount()>0)
                    impacts.put(change.sequence(),new DamageImpact(change.sequence(),card.id,card.motion.visualPose(),
                            change.health().amount(),change.health().fatal(),0));
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED){var attack=activeAttack(card.id);if(attack!=null)attack.contactShown=true;}
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED&&change.health().fatal()){
                    var attack=activeAttack(card.id);if(attack!=null)attack.fatal.add(card.id);
                    if(attack!=null||card.shown().visibleStats()!=null&&card.shown().visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.HERO)eject(card.id,change);
                }
                if(burn)burns.put(change.sequence(),new BurnTrail(change.sequence(),card.id,card.motion.pose(),
                        !card.shown().controller().equals(viewer),0));
            }
            @Override public void sample(double progress) {
                if (card == null) return;
                if(change.kind()==BattleChange.Kind.DAMAGE_APPLIED){var attack=activeAttack(card.id);if(attack!=null)recover(attack,progress);}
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
                if((play||appear)&&destination==Battle.Zone.PLAY_AREA){
                    var after=delta.after();var stats=after.visibleStats();
                    sound(stats!=null&&stats.type()==com.ktkps.tobattle.core.CardDefinition.Type.CREATURE?Cue.CREATURE
                            :stats!=null&&stats.type()==com.ktkps.tobattle.core.CardDefinition.Type.HERO?Cue.HERO_ARRIVAL:Cue.PLAY,change);
                }else if(moved&&destination==Battle.Zone.HAND&&delta.before()!=null&&delta.before().zone()==Battle.Zone.PLAY_AREA)sound(Cue.RETURN,change);
                if (moved) { card.inFlight = false;card.flip=card.scale=1;card.lift=card.pitch=0; movement.endAnimation(card.id); }
                if (appear) { card.dissolve = 0; movement.endAnimation(card.id); }
                if (burn || destroy) { card.retired = true; card.burn = card.dissolve = 0;card.scale=1;ejections.remove(card.id); }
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
                from=card.motion.pose();movement.animate(id);raise(id);sound(Cue.RETURN);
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
    private static boolean deadHero(Battle.CardView card){return card!=null&&card.visibleStats()!=null
            &&card.visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.HERO&&card.visibleStats().health()<=0;}
    private boolean deathRetired(Card card){
        if(card.deathPresented)return true;
        var hero=com.ktkps.tobattle.client.table.WeaponAttachment.hero(card.shown(),model.cards().values().stream()
                .map(ClientBattleState.CardObject::displayed).filter(Objects::nonNull).toList());
        return hero!=null&&cards.containsKey(hero.id())&&cards.get(hero.id()).deathPresented;
    }
    private void reconcile(Battle.View snapshot) {
        model.displayBaseline(snapshot);
        cards.values().forEach(card -> { card.retired = true; card.inFlight = false;card.deathPresented=false; });
        for(var incoming:snapshot.cards())object(incoming.id()).deathPresented=snapshot.stage()==Battle.Stage.FINISHED&&deadHero(incoming);
        for (var incoming : snapshot.cards()){
            var hero=com.ktkps.tobattle.client.table.WeaponAttachment.hero(incoming,snapshot.cards());
            object(incoming.id()).retired=snapshot.stage()==Battle.Stage.FINISHED&&((incoming.visibleStats()!=null
                &&incoming.visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.HERO&&incoming.visibleStats().health()<=0)
                ||hero!=null&&hero.visibleStats().health()<=0);
        }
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
        var shown=cards.values().stream().filter(c->!c.retired&&c.shown()!=null).map(Card::shown).toList();
        for(var weapon:cards.values()){
            if(weapon.retired||weapon.inFlight||weapon.shown()==null)continue;
            if(weapon.motion.owner()!=TableMovement.Owner.LAYOUT)continue;
            var attached=com.ktkps.tobattle.client.table.WeaponAttachment.hero(weapon.shown(),shown);
            if(attached==null)continue;var hero=cards.get(attached.id());
            var geometry=com.ktkps.tobattle.client.table.WeaponAttachment.geometry(
                    new com.ktkps.tobattle.client.table.BattleFrame.Geometry(hero.x(),hero.y(),hero.angle(),hero.width*hero.scale,hero.height*hero.scale),
                    !attached.controller().equals(viewer));
            movement.attach(weapon.id,geometry);weapon.width=geometry.width();weapon.height=geometry.height();
        }
    }
    public double advance(BattleLayout layout) {return advance(layout,System.nanoTime());}
    double advance(BattleLayout layout,long now) {
        arrangement.resize(layout); movement.project(layout, arrangement.reversed());
        enqueueReturns();
        double dt = clock == 0 ? 0 : Math.max(0, (now - clock) / 1e9); clock = now;
        impacts.replaceAll((id,impact) -> new DamageImpact(impact.sequence(),impact.card(),impact.pose(),impact.amount(),impact.fatal(),impact.age()+(float)dt));
        impacts.values().removeIf(impact -> impact.age()>=DamageImpact.DURATION);
        burns.replaceAll((id,trail) -> new BurnTrail(trail.sequence(),trail.card(),trail.pose(),trail.reverseFace(),trail.age()+(float)dt));
        burns.values().removeIf(trail -> trail.age()>=BurnTrail.DURATION+BurnTrail.TAIL);
        if(turnTransition!=null){
            float progress=turnTransition.progress()+(float)dt/TurnTransition.DURATION;
            turnTransition=progress>=1?null:new TurnTransition(turnTransition.number(),turnTransition.own(),progress);
        }
        if(result!=null)result=new BattleResult(result.kind(),Math.min(60,result.age()+(float)dt),result.skipped());
        effectFlights.advance(dt);
        plan.advance(now / 1e9);
        for(var entry:ejections.entrySet()){
            var card=cards.get(entry.getKey());if(card==null||card.retired)continue;
            double seconds=(now-entry.getValue().began())/1e9;var sample=entry.getValue().flight().sample(seconds);pose(card.id,sample.pose());card.scale=1;surface(card.id,sample.lift()*7,(float)(12.6*Math.clamp(1-(seconds-CardClash.CONTACT_HOLD)/.34,0,1)));
            if(seconds>=CardClash.CONTACT_HOLD+.34&&!entry.getValue().landed){entry.getValue().landed=true;sound(Cue.LAND);}
        }
        if(result==null && view()!=null && view().stage()==Battle.Stage.FINISHED && !busy() && impacts.isEmpty() && burns.isEmpty()){
            var kind=view().draw()?BattleResult.Kind.DRAW:viewer.equals(view().winner())?BattleResult.Kind.VICTORY:BattleResult.Kind.DEFEAT;
            result=new BattleResult(kind,0);
            if(announceResult && kind!=BattleResult.Kind.DRAW)sound(kind==BattleResult.Kind.VICTORY?Cue.VICTORY:Cue.DEFEAT);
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
