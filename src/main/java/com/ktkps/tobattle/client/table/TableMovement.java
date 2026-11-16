package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.SceneProtocol;
import com.ktkps.tobattle.scene.SceneMotion;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;
import java.util.function.Consumer;

/** Sole owner of live transforms. All state is canonical; projection is a read operation. */
public final class TableMovement {
    public enum Owner { LAYOUT, CAPTURED, INERTIA, AWAITING_RESULT, ANIMATED, REMOTE }
    private record Sample(long time, SceneMotion.State state, boolean released) {}
    private record Pointer(long time, BoardGeometry.Pose pose, double x, double y) {}
    public record Rest(long card, SceneProtocol.Lease lease) {}
    public final class Body {
        private final long id;
        private SceneMotion.Bounds bounds=SceneMotion.BOARD_BOUNDS;
        private SceneMotion.State state=SceneMotion.State.still(new BoardGeometry.Pose(0,0,0));
        private Owner owner=Owner.LAYOUT;
        private Owner afterAnimation;
        private boolean placed, bounded, released, reported, locallyOwned, serverResting;
        private UUID gesture, resultRequest;
        private long generation, sequence, sent, began,tokenEpoch,order,serverOrder;
        public long order(){return order;}
        private long rotationTick;
        private double neutralAngle,heldAngle,heldSpin,tiltVelocity,mouseVelocity,rotationPointer;
        private double gripX,gripY,pointerX,pointerY,offsetX,offsetY;
        private final Deque<Sample> samples=new ArrayDeque<>();
        private final Deque<Pointer> pointers=new ArrayDeque<>();
        private Body(long id) {this.id=id;}
        public Owner owner() {return owner;}
        public boolean placed() {return placed;}
        public BoardGeometry.Pose pose() {return state.pose();}
        public BoardGeometry.Pose visualPose() {return new BoardGeometry.Pose(
                Math.clamp(state.pose().x()+offsetX,-512,512),Math.clamp(state.pose().y()+offsetY,-512,512),state.pose().angle());}
        private BattleLayout.Point projected() {return layout.board(visualPose(),reversed);}
        public float x() {return projected().x();}
        public float y() {return projected().y();}
        public float angle() {return projected().angle();}
    }
    private final UUID battle,viewer;
    private final ClientBattleState model;
    private final Consumer<SceneProtocol.Command> send;
    private final Map<Long,Body> bodies=new HashMap<>();
    private BattleLayout layout=new BattleLayout(640,360);
    private boolean reversed;
    private Body captured;
    private long clock,nextOrder;
    public TableMovement(UUID battle,UUID viewer,ClientBattleState model,Consumer<SceneProtocol.Command> send) {
        this.battle=battle;this.viewer=viewer;this.model=model;this.send=send;
    }
    public Body body(long id) {return bodies.computeIfAbsent(id,key -> {
        var body=new Body(key);body.order=++nextOrder;
        var token=model.tokens().get(key);if(token!=null)body.tokenEpoch=token.displayEpoch();return body;
    });}
    public void raise(long id){body(id).order=++nextOrder;}
    public void synchronize(){send.accept(new SceneProtocol.Command(battle,0,UUID.randomUUID(),0,0,SceneProtocol.Operation.SYNC,
            SceneMotion.State.still(new BoardGeometry.Pose(0,0,0)),SceneMotion.BOARD_BOUNDS,false));}
    private List<SlotTokens.Token> homeResidents(){
        return model.tokens().entrySet().stream().filter(e -> e.getValue().pose()==null)
                .filter(e -> {var body=bodies.get(e.getKey());return body==null || body.owner==Owner.LAYOUT || body.owner==Owner.ANIMATED;})
                .map(e -> e.getValue().displayed()).filter(Objects::nonNull).filter(SlotTokens.Token::available).toList();
    }
    public BoardGeometry.Pose tokenHome(SlotTokens.Token token){
        return SlotTokenLayout.home(token,layout,reversed,homeResidents());
    }
    public void arrangeTokens(double dt){
        for(var entry:model.tokens().entrySet()){
            long id=entry.getKey();var token=entry.getValue();var shown=token.displayed();
            var animated=bodies.get(id);
            if(animated!=null && animated.owner==Owner.ANIMATED){animated.tokenEpoch=token.displayEpoch();continue;}
            if(shown==null || !shown.available()){
                var body=bodies.get(id);
                if(model.motion(id)==null && body!=null && body.owner!=Owner.LAYOUT){cancel(id,false);settle(id);}continue;
            }
            var b=body(id);var target=token.pose()==null?tokenHome(shown):token.pose();
            if(b.tokenEpoch!=token.displayEpoch()){
                if(b.owner!=Owner.REMOTE){
                    if(b.locallyOwned)cancel(id,false);
                    settle(id);b.state=SceneMotion.State.still(target);b.placed=true;
                }
                b.tokenEpoch=token.displayEpoch();
            }
            if(b.owner==Owner.LAYOUT){
                b.state=!b.placed || token.pose()!=null?SceneMotion.State.still(target)
                        :SceneMotion.interpolate(b.state,SceneMotion.State.still(target),1-Math.exp(-18*dt));
                b.placed=true;
            }
        }
    }
    public void project(BattleLayout layout,boolean reversed) {this.layout=layout;this.reversed=reversed;}
    public long captured() {return captured==null?0:captured.id;}
    /** Only unresolved local hand movement can still turn into a play or sacrifice command. */
    public boolean unresolvedHandMovement() {
        return bodies.values().stream().anyMatch(body -> {
            var card=model.cards().get(body.id);
            return body.locallyOwned && card!=null && card.confirmed()!=null
                    && card.confirmed().zone()==Battle.Zone.HAND && card.confirmed().controller().equals(viewer)
                    && (body.owner==Owner.CAPTURED || body.owner==Owner.INERTIA || body.owner==Owner.AWAITING_RESULT);
        });
    }
    public boolean pending(Rest rest) {
        var b=bodies.get(rest.card());
        return b!=null && b.locallyOwned && b.owner==Owner.AWAITING_RESULT
                && Objects.equals(b.gesture,rest.lease().gesture()) && b.generation==rest.lease().generation();
    }
    public boolean owns(long id) {var b=bodies.get(id);return b!=null && b.owner!=Owner.LAYOUT;}
    public void layout(long id,BattleLayout.Point point,double dt,boolean hand) {
        var b=body(id);if(b.owner!=Owner.LAYOUT)return;
        var card=model.cards().get(id);if(card!=null&&card.displayed()!=null&&card.displayed().zone()==Battle.Zone.PLAY_AREA ){b.order=b.serverOrder>0?b.serverOrder:card.displayed().zoneOrder();nextOrder=Math.max(nextOrder,b.order);}
        var target=layout.unproject(point.x(),point.y(),point.angle(),reversed);
        if(!b.placed){b.state=SceneMotion.State.still(target);b.placed=true;return;}
        b.state=SceneMotion.interpolate(b.state,SceneMotion.State.still(target),1-Math.exp(-(hand?24:18)*dt));
    }
    /** Equipment follows its hero through this same transform owner, without another scene object. */
    public void attach(long id,BattleFrame.Geometry geometry){
        var b=body(id);
        if(b.owner!=Owner.LAYOUT)return;
        if(b.owner!=Owner.ANIMATED)b.owner=Owner.LAYOUT;b.locallyOwned=false;
        b.state=SceneMotion.State.still(layout.unproject(geometry.x(),geometry.y(),geometry.angle(),reversed));
        b.offsetX=b.offsetY=0;b.placed=true;
    }
    public void seed(long id,BattleLayout.Point point) {
        var b=body(id);if(!b.placed){b.state=SceneMotion.State.still(layout.unproject(point.x(),point.y(),point.angle(),reversed));b.placed=true;}
    }
    public void animationPose(long id,BoardGeometry.Pose from,BoardGeometry.Pose to,double progress) {
        var b=body(id);if(b.owner!=Owner.ANIMATED)return;
        b.state=SceneMotion.interpolate(SceneMotion.State.still(from),SceneMotion.State.still(to),progress);
    }
    /** Mandatory presentation supersedes free movement; only this subsystem writes the pose. */
    public void animate(long id) {
        var b=body(id);
        if(b.locallyOwned && !b.reported)cancel(id,false);
        b.locallyOwned=false;
        if(b.owner!=Owner.ANIMATED)b.afterAnimation=b.owner==Owner.REMOTE?Owner.REMOTE:null;
        b.owner=Owner.ANIMATED;b.state=SceneMotion.State.still(b.state.pose());
    }
    public void animationOffset(long id,double x,double y) {
        var b=bodies.get(id);if(b==null || b.owner!=Owner.ANIMATED)return;
        b.offsetX=x;b.offsetY=y;
    }
    public void endAnimation(long id) {
        var b=bodies.get(id);if(b==null)return;b.offsetX=b.offsetY=0;
        if(b.owner==Owner.ANIMATED){
            b.owner=b.afterAnimation==null?Owner.LAYOUT:b.afterAnimation;b.afterAnimation=null;
            if(b.owner==Owner.AWAITING_RESULT && !b.samples.isEmpty())b.state=SceneMotion.State.still(b.samples.getLast().state.pose());
        }
    }
    public void clampForBurn(long id) {
        var b=body(id);var p=b.projected();
        b.state=SceneMotion.State.still(layout.unproject(Math.clamp(p.x(),20,layout.width-20),Math.clamp(p.y(),30,layout.height-30),p.angle(),reversed));
    }
    public boolean capture(long id,float x,float y,BoardGeometry.Pose drawn) {
        var b=body(id);if(b.owner==Owner.ANIMATED || b.owner==Owner.AWAITING_RESULT)return false;
        // Another participant may recapture a released flight, never their active grip.
        if(b.owner==Owner.REMOTE && !b.released)return false;
        if(captured!=null)return false;
        if(b.locallyOwned)cancel(id,false);
        captured=b;
        var card=model.motion(id);if(card==null){captured=null;return false;}
        b.bounded=card.zone()==Battle.Zone.PLAY_AREA;
        b.bounds=SlotTokens.isToken(id)?layout.tokenBounds():SceneMotion.BOARD_BOUNDS;
        b.state=SceneMotion.State.still(drawn);
        b.owner=Owner.CAPTURED;b.gesture=UUID.randomUUID();b.resultRequest=null;b.generation=b.sequence=0;
        b.began=System.nanoTime();b.locallyOwned=true;b.serverResting=false;b.released=b.reported=false;b.samples.clear();b.pointers.clear();
        var pointer=layout.unproject(x,y,b.angle(),reversed);
        // Legacy grab offsets are screen-aligned: turning never swings the centre around the pointer.
        b.gripX=b.pose().x()-pointer.x();b.gripY=b.pose().y()-pointer.y();
        b.pointerX=pointer.x();b.pointerY=pointer.y();
        double upright=card.controller()==null || card.controller().equals(viewer)?0:180;
        b.neutralAngle=reversed?180-upright:upright;
        b.heldAngle=Math.IEEEremainder(b.pose().angle()-b.neutralAngle,360)*(reversed?-1:1);
        b.heldSpin=b.tiltVelocity=b.mouseVelocity=0;b.rotationTick=b.began;b.rotationPointer=pointer.x();
        b.state=SceneMotion.State.still(b.state.pose());remember(b,System.nanoTime());
        transmit(b,SceneProtocol.Operation.CLAIM);return true;
    }
    public void drag(float x,float y) {
        var b=captured;if(b==null || b.owner!=Owner.CAPTURED)return;
        var pointer=layout.unproject(x,y,b.angle(),reversed);
        placeGrip(b,pointer.x(),pointer.y(),b.pose().angle());
    }
    private void placeGrip(Body b,double x,double y,double angle) {
        var pose=new BoardGeometry.Pose(Math.clamp(x+b.gripX,-500,500),Math.clamp(y+b.gripY,-500,500),angle);
        b.pointerX=x;b.pointerY=y;
        b.state=SceneMotion.State.still(b.bounded?SceneMotion.bound(pose,SceneMotion.shape(b.id),b.bounds):pose);remember(b,System.nanoTime());
    }
    private void remember(Body b,long now) {
        b.pointers.addLast(new Pointer(now,b.state.pose(),b.pointerX,b.pointerY));
        while(b.pointers.size()>2 && now-b.pointers.getFirst().time>100_000_000L)b.pointers.removeFirst();
    }
    private void heldRotation(Body b,long now) {
        final long step=16_666_667L;
        // Recover a stalled UI without an unbounded catch-up loop.
        if(now-b.rotationTick>250_000_000L)b.rotationTick=now-250_000_000L;
        while(now-b.rotationTick>=step){
            b.rotationTick+=step;
            double pointer=pointerXAt(b,b.rotationTick);
            double dx=(pointer-b.rotationPointer)*SceneMotion.LEGACY_PIXELS_PER_UNIT;
            b.rotationPointer=pointer;
            // PhysicalCard.DRAGGING and TabletopBoard mouse EMA, with original coefficients.
            b.tiltVelocity=b.tiltVelocity*.40+(dx/(20*SceneMotion.ROTATION_STEP)*.38)*.60;
            b.mouseVelocity=b.mouseVelocity*.40+dx*.60;
            double target=Math.clamp(b.tiltVelocity*.45,-14,14);
            b.heldSpin=(b.heldSpin+(target-b.heldAngle)*.30)*.60;
            b.heldAngle+=b.heldSpin*(20*SceneMotion.ROTATION_STEP);
        }
        double partial=(now-b.rotationTick)/1e9;
        double target=Math.clamp(b.tiltVelocity*.45,-14,14);
        double nextSpin=(b.heldSpin+(target-b.heldAngle)*.30)*.60;
        double angle=b.neutralAngle+(b.heldAngle+nextSpin*partial*20)*(reversed?-1:1);
        placeGrip(b,b.pointerX,b.pointerY,angle);
    }
    private static double pointerXAt(Body b,long time) {
        var previous=b.pointers.getFirst();
        for(var next:b.pointers){
            if(next.time>=time){
                double t=Math.clamp((double)(time-previous.time)/Math.max(1,next.time-previous.time),0,1);
                return previous.x+(next.x-previous.x)*t;
            }
            previous=next;
        }
        return previous.x;
    }
    public void release() {
        var b=captured;if(b==null || b.owner!=Owner.CAPTURED)return;
        long now=System.nanoTime();heldRotation(b,now);remember(b,now);
        var velocity=pointerVelocity(b,now);
        // Legacy has distinct hand and board throws. Angular values there are degrees/50ms.
        double spin=b.bounded?b.heldSpin+Math.clamp(b.mouseVelocity*.9,-12,12)
                :Math.clamp(Math.clamp(b.mouseVelocity*2.2,-34,34)*.8,-14,14);
        spin*=20*(reversed?-1:1);
        b.state=new SceneMotion.State(velocity.pose(),velocity.vx(),velocity.vy(),spin);
        b.owner=Owner.INERTIA;b.released=true;
        if(b.generation>0)transmit(b,SceneProtocol.Operation.RELEASE);
        captured=null;
    }
    private SceneMotion.State pointerVelocity(Body b,long now) {
        var first=b.pointers.getFirst();double dt=(now-first.time)/1e9;
        // Pointer motion alone produces linear throw velocity; the held spring changes only the angle.
        double vx=dt>.002?(b.pointerX-first.x)/dt:0;
        double vy=dt>.002?(b.pointerY-first.y)/dt:0;
        double spin=dt>.002?Math.IEEEremainder(b.state.pose().angle()-first.pose.angle(),360)/dt:0;
        double speed=Math.hypot(vx,vy),factor=speed>SceneMotion.MAX_SPEED?SceneMotion.MAX_SPEED/speed:1;
        return new SceneMotion.State(b.state.pose(),vx*factor,vy*factor,Math.clamp(spin,-1440,1440));
    }
    private void transmit(Body b,SceneProtocol.Operation operation) {
        var sample=operation==SceneProtocol.Operation.SAMPLE?pointerVelocity(b,System.nanoTime()):b.state;
        var token=model.tokens().get(b.id);var point=b.projected();
        boolean docked=operation==SceneProtocol.Operation.SETTLE && token!=null && token.confirmed()!=null
                && SlotTokenLayout.nearHome(token.confirmed(),layout,reversed,point.x(),point.y(),homeResidents());
        send.accept(new SceneProtocol.Command(battle,b.id,b.gesture,b.generation,++b.sequence,operation,sample,b.bounds,docked));
        b.sent=System.nanoTime();
    }
    public void receive(SceneProtocol.Update update) {
        if(!battle.equals(update.battle()))return;
        var identity=model.motion(update.object());if(identity==null)return;
        var b=body(update.object());
        if(update.status()==SceneProtocol.Status.RESTORED){
            if(!SlotTokens.isToken(b.id) || update.generation()<b.generation || b.locallyOwned)return;
            model.tokenPose(b.id,update.docked()?null:update.state().pose(),update.generation());
            b.generation=update.generation();b.sequence=update.sequence();b.bounds=update.bounds();
            if(b.owner==Owner.ANIMATED){b.afterAnimation=null;b.samples.clear();return;}
            settle(b.id);return;
        }
        if(update.status()==SceneProtocol.Status.DENIED) {
            if(b.locallyOwned && update.gesture().equals(b.gesture)){
                if(!b.bounded)model.returnHandGesture(b.id,b.gesture);
                settle(b.id);
            }return;
        }
        if(update.order()>0&&update.generation()>=b.generation){b.serverOrder=b.order=update.order();nextOrder=Math.max(nextOrder,b.order);}
        if(update.status()==SceneProtocol.Status.DISPLACED){
            if(update.generation()<b.generation||identity.zone()!=Battle.Zone.PLAY_AREA)return;
            if(captured==b)captured=null;b.locallyOwned=false;b.bounded=true;b.released=true;
            if(update.generation()>b.generation)b.samples.clear();
            if(b.samples.isEmpty())b.samples.addLast(new Sample(System.nanoTime()-SceneMotion.BUFFER_NANOS,b.placed?b.state:update.state(),false));
            b.generation=update.generation();b.sequence=update.sequence();b.gesture=update.gesture();b.bounds=update.bounds();
            if(b.owner==Owner.ANIMATED)b.afterAnimation=Owner.REMOTE;else b.owner=Owner.REMOTE;
            b.samples.addLast(new Sample(System.nanoTime(),update.state(),false));
            while(b.samples.size()>16)b.samples.removeFirst();return;
        }
        boolean mine=update.owner().equals(viewer) && update.gesture().equals(b.gesture) && b.locallyOwned;
        // A late grant for an already cancelled local click must never become a remote grip.
        if(update.owner().equals(viewer) && !mine){
            if(update.status()==SceneProtocol.Status.GRANTED)
                send.accept(new SceneProtocol.Command(battle,update.object(),update.gesture(),update.generation(),update.sequence()+1,
                        SceneProtocol.Operation.CANCEL,update.state(),update.bounds(),false));
            return;
        }
        if(update.status()==SceneProtocol.Status.SETTLED){
            if(!SlotTokens.isToken(b.id) || update.generation()!=b.generation)return;
            model.tokenPose(b.id,update.docked()?null:mine?b.pose():update.state().pose(),update.generation());
            if(b.owner==Owner.ANIMATED){b.afterAnimation=null;b.samples.clear();return;}
            settle(b.id);return;
        }
        if(update.status()==SceneProtocol.Status.REVOKED || update.status()==SceneProtocol.Status.ENDED) {
            if(update.generation()!=b.generation)return;
            b.resultRequest=update.request();
            if(update.status()==SceneProtocol.Status.ENDED && !b.bounded)model.submitHandGesture(b.id,update.request(),update.owner());
            if(update.status()==SceneProtocol.Status.REVOKED && !b.bounded)model.returnHandGesture(b.id,b.gesture);
            if(b.owner==Owner.ANIMATED){
                b.afterAnimation=update.status()==SceneProtocol.Status.ENDED?Owner.AWAITING_RESULT:null;
                b.samples.clear();
                if(b.afterAnimation!=null)b.samples.addLast(new Sample(System.nanoTime(),update.state(),true));
                return;
            }
            if(update.status()==SceneProtocol.Status.ENDED){
                // Hold the streamed rest pose until its typed position/zone change reaches the display cursor.
                b.owner=Owner.AWAITING_RESULT;
                b.state=SceneMotion.State.still(mine&&!b.bounded?b.pose():update.state().pose());b.samples.clear();
                return;
            }
            settle(b.id);return;
        }
        if(mine){
            if(update.status()==SceneProtocol.Status.GRANTED){
                b.generation=update.generation();
                // Keep optimistic local transform; the grant never rewinds the pointer or flight.
                transmit(b,b.released?SceneProtocol.Operation.RELEASE:SceneProtocol.Operation.SAMPLE);
            }
            if(b.bounded&&b.id>0&&b.released&&(update.status()==SceneProtocol.Status.RELEASED||update.status()==SceneProtocol.Status.RESTING)){
                b.owner=Owner.REMOTE;b.serverResting=update.status()==SceneProtocol.Status.RESTING;
                b.sequence=update.sequence();b.samples.addLast(new Sample(System.nanoTime(),update.state(),false));
                while(b.samples.size()>16)b.samples.removeFirst();
            }
            return;
        }
        if(update.generation()<b.generation || update.generation()==b.generation && update.sequence()<=b.sequence)return;
        if(update.status()==SceneProtocol.Status.GRANTED || update.generation()>b.generation){
            if(captured==b)captured=null;
            b.locallyOwned=false;
            b.samples.clear();
            b.samples.addLast(new Sample(System.nanoTime()-SceneMotion.BUFFER_NANOS,b.placed?b.state:update.state(),false));
        }
        if(b.owner==Owner.ANIMATED)b.afterAnimation=Owner.REMOTE;
        else b.owner=Owner.REMOTE;
        b.generation=update.generation();b.sequence=update.sequence();b.bounds=update.bounds();
        b.gesture=update.gesture();b.released=update.status()==SceneProtocol.Status.RELEASED||update.status()==SceneProtocol.Status.RESTING;
        b.bounded=identity.zone()==Battle.Zone.PLAY_AREA;
        b.samples.addLast(new Sample(System.nanoTime(),update.state(),b.released));
        while(b.samples.size()>16)b.samples.removeFirst();
    }
    public List<Rest> advance() {
        long now=System.nanoTime();double dt=clock==0?0:(now-clock)/1e9;clock=now;
        var completed=new ArrayList<Rest>();
        for(var b:bodies.values()){
            if(b.owner==Owner.CAPTURED)heldRotation(b,now);
            if(b.owner==Owner.INERTIA)b.state=SceneMotion.advance(b.state,dt,b.bounded,SceneMotion.shape(b.id),b.bounds);
            if(b.owner==Owner.REMOTE){
                var identity=model.motion(b.id);
                if(identity==null || (identity.zone()==Battle.Zone.PLAY_AREA)!=b.bounded)settle(b.id);
                else remote(b,now);
            }
            if(!b.locallyOwned)continue;
            var identity=model.motion(b.id);
            if(identity==null || (identity.zone()==Battle.Zone.PLAY_AREA)!=b.bounded
                    || b.generation==0 && now-b.began>3_000_000_000L){cancel(b.id);continue;}
            if(b.owner==Owner.CAPTURED && b.generation>0 && now-b.sent>=SceneMotion.SAMPLE_NANOS)transmit(b,SceneProtocol.Operation.SAMPLE);
            var p=b.projected();
            boolean outside=!b.bounded && (p.x()+layout.cardWidth/2<0 || p.x()-layout.cardWidth/2>layout.width
                    || p.y()+layout.cardHeight/2<0 || p.y()-layout.cardHeight/2>layout.height);
            if(!b.reported && b.generation>0 && (b.bounded&&b.id>0?b.owner==Owner.REMOTE&&b.serverResting:b.owner==Owner.INERTIA&&(b.state.resting()||outside))){
                b.reported=true;b.owner=Owner.AWAITING_RESULT;b.state=SceneMotion.State.still(b.bounded&&b.id>0&&!b.samples.isEmpty()?b.samples.getLast().state.pose():b.state.pose());
                if(SlotTokens.isToken(b.id))transmit(b,SceneProtocol.Operation.SETTLE);
                else completed.add(new Rest(b.id,new SceneProtocol.Lease(b.gesture,b.generation)));
            }
        }
        completed.sort(Comparator.comparingLong(rest -> bodies.get(rest.card()).began));
        return List.copyOf(completed);
    }
    private void remote(Body b,long now) {
        if(b.samples.isEmpty())return;
        long time=now-SceneMotion.BUFFER_NANOS;
        while(b.samples.size()>1 && b.samples.stream().skip(1).findFirst().orElseThrow().time<=time)b.samples.removeFirst();
        var first=b.samples.getFirst();var second=b.samples.stream().skip(1).findFirst().orElse(null);
        if(second!=null && time>=first.time){
            b.state=SceneMotion.interpolate(first.state,second.state,(double)(time-first.time)/Math.max(1,second.time-first.time));
        }else{
            double seconds=Math.max(0,(time-first.time)/1e9);
            b.state=SceneMotion.advance(first.state,first.released?seconds:Math.min(seconds,SceneMotion.MAX_EXTRAPOLATION),b.bounded,SceneMotion.shape(b.id),b.bounds);
        }
        b.placed=true;
    }
    public void settle(long id) {
        var b=bodies.get(id);if(b==null)return;
        b.owner=Owner.LAYOUT;b.locallyOwned=false;b.afterAnimation=null;b.state=SceneMotion.State.still(b.pose());b.samples.clear();b.offsetX=b.offsetY=0;
        if(captured==b)captured=null;
    }
    public void publication(com.ktkps.tobattle.network.BattleProtocol.Message message) {
        if(message.baseline()){
            for(var b:bodies.values())if(b.locallyOwned)cancel(b.id,false);
            for(var b:bodies.values())if(b.owner==Owner.AWAITING_RESULT)b.owner=Owner.LAYOUT;
        }
        if(message.origin()==null)return;
        for(var b:bodies.values())if((b.owner==Owner.AWAITING_RESULT || b.afterAnimation==Owner.AWAITING_RESULT) && message.origin().request().equals(b.resultRequest)){
            boolean transition=message.facts().stream().anyMatch(c -> c.card()!=null && c.card().id()==b.id
                    && (c.kind()==com.ktkps.tobattle.core.BattleChange.Kind.CARD_POSITIONED
                    || c.kind()==com.ktkps.tobattle.core.BattleChange.Kind.CARD_MOVED));
            var identity=model.cards().get(b.id);
            if(!transition && (identity==null || identity.gesture()==null)){
                if(b.owner==Owner.ANIMATED)b.afterAnimation=null;else settle(b.id);
            }
        }
    }
    public void acknowledged(long id,boolean applied) {
        var b=bodies.get(id);if(b==null || !b.locallyOwned || b.owner!=Owner.AWAITING_RESULT)return;
        if(!applied)cancel(id,true);
        else b.locallyOwned=false; // Keep the rest pose until the display cursor reaches the accepted change.
    }
    public void displayedPosition(long id) {
        var b=bodies.get(id);if(b==null)return;
        if(b.owner==Owner.AWAITING_RESULT)settle(id);
        if(b.afterAnimation==Owner.AWAITING_RESULT)b.afterAnimation=null;
    }
    public void cancel() {
        cancel(true);
    }
    public void cancel(boolean returnHand) {
        var b=captured;if(b==null)return;
        cancel(b.id,returnHand);
    }
    public void cancel(long id) {
        cancel(id,true);
    }
    private void cancel(long id,boolean returnHand) {
        var b=bodies.get(id);if(b==null || !b.locallyOwned)return;
        // CANCEL with generation zero is sent after CLAIM on the same ordered connection.
        try {transmit(b,SceneProtocol.Operation.CANCEL);}
        finally {
            if(returnHand && !b.bounded)model.returnHandGesture(b.id,b.gesture);
            settle(b.id);
        }
    }
    public void reset() {
        for(var b:bodies.values())if(b.locallyOwned)cancel(b.id,false);
        for(var b:bodies.values())settle(b.id);
    }
    public void collect(Set<Long> retained) {bodies.entrySet().removeIf(e -> !retained.contains(e.getKey()) && !model.tokens().containsKey(e.getKey()) && e.getValue().owner==Owner.LAYOUT);}
    public void clear() {reset();bodies.clear();clock=0;}
}
