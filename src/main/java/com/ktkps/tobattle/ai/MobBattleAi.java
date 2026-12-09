package com.ktkps.tobattle.ai;

import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.network.SceneProtocol;
import com.ktkps.tobattle.scene.SceneMotion;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** A deliberately simple controller. Admission and resolution always belong to the battle. */
public final class MobBattleAi {
    public interface Host {
        Battle.View view();
        Battle.AvailableActions availableActions();
        Battle.BotAdvice botAdvice();
        BattleTactics.Position tacticalPosition();
        BattleTactics.Deployment tacticalDeployment(long card);
        default long presentationReadyTick(){return 0;}
        Ack submit(Request request);
        void motion(SceneProtocol.Command command);
        SceneProtocol.Lease lease(long card,UUID gesture);
    }
    private final UUID actor,battle;
    private final Host host;
    private long nextTick,turn=-1;
    private int actions,planningSteps;
    private final BoardTactics.Style style;
    private boolean burned;
    private Throw gesture;
    private Move movement;
    private Decision decision;
    private BattleTactics.Position checkedPosition;
    private record Decision(long card,long revision,BattleTactics.Position position,BoardTactics.Search search) {}
    private final Set<Long> attemptedMoves=new HashSet<>();
    private final Set<Long> attemptedPlays=new HashSet<>();
    private record Move(long card,UUID id,SceneProtocol.Lease lease,long start,long revision,BoardGeometry.Pose from,BoardGeometry.Pose to) {}
    private record Throw(long card,UUID id,SceneProtocol.Lease lease,long start,int side,int direction) {}
    private static int actionDelay(){return ThreadLocalRandom.current().nextInt(40,56);}
    public MobBattleAi(UUID actor,UUID battle,Host host){this(actor,battle,host,BoardTactics.Style.BALANCED);}
    public MobBattleAi(UUID actor,UUID battle,Host host,BoardTactics.Style style){this.actor=actor;this.battle=battle;this.host=host;this.style=Objects.requireNonNull(style);}
    public boolean tick(long tick){
        var view=host.view();
        if(view==null||!battle.equals(view.id())||view.stage()==Battle.Stage.FINISHED||view.stage()==Battle.Stage.FAULTED){cancel();return false;}
        if(view.stage()==Battle.Stage.MULLIGAN){
            if(!view.opening().ready())submit(view,Action.MULLIGAN_KEEP,0,null);
            return true;
        }
        if(view.turn()!=turn){
            turn=view.turn();actions=0;planningSteps=240;burned=false;attemptedMoves.clear();attemptedPlays.clear();checkedPosition=null;
            if(actor.equals(view.activePlayer()))nextTick=tick+actionDelay();
        }
        if(movement!=null){advanceMove(view,tick);return true;}
        if(gesture!=null){
            if(view.stage()!=Battle.Stage.ACTIVE||!actor.equals(view.activePlayer())||view.cards().stream().noneMatch(c->c.id()==gesture.card()&&c.zone()==Battle.Zone.HAND)){cancel();}
            else {advanceThrow(view,tick);return true;}
        }
        if(decision!=null){advanceDecision(view,tick);return true;}
        // Idle polling must not consume the thinking pause before the mob's next decision.
        if(view.choice()==null && (view.stage()!=Battle.Stage.ACTIVE || !actor.equals(view.activePlayer())))return true;
        if(tick<Math.max(nextTick,host.presentationReadyTick()))return true;
        nextTick=tick+actionDelay();
        if(view.choice()!=null){
            var choice=view.choice();int count=Math.min(choice.options().size(),Math.max(choice.minimum(),Math.min(1,choice.maximum())));
            var preferred=host.botAdvice().choices();boolean cancel=preferred.size()<choice.minimum()&&choice.cancelable();
            host.submit(new Request(battle,UUID.randomUUID(),view.revision(),Action.CHOOSE,0,null,choice.token(),cancel?List.of():preferred.stream().limit(count).toList(),cancel));
            return true;
        }
        if(view.stage()!=Battle.Stage.ACTIVE||!actor.equals(view.activePlayer()))return true;
        var hero=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow();
        if(actions<16&&hero.visibleStats().weapon()==0){
            var item=view.cards().stream().filter(c->c.controller().equals(actor)&&c.zone()==Battle.Zone.PLAY_AREA&&c.visibleStats()!=null
                    &&c.visibleStats().type()==CardDefinition.Type.ITEM&&!attemptedMoves.contains(c.id()))
                    .max(Comparator.comparingInt((Battle.CardView c)->c.visibleStats().attack()).thenComparingInt(c->c.visibleStats().durability())).orElse(null);
            if(item!=null){beginMove(view,item.id(),hero.pose(),tick);return true;}
        }
        var available=host.availableActions();
        var advice=host.botAdvice();
        var card=view.cards().stream().filter(c->available.plays().contains(c.id())&&!advice.avoidPlays().contains(c.id())&&!attemptedPlays.contains(c.id())&&(planningSteps>0||!deployable(c.visibleStats().type()))).min(Comparator.comparingInt((Battle.CardView c)->c.face()==null?0:c.face().cost()).thenComparingLong(Battle.CardView::zoneOrder)).orElse(null);
        if(card!=null&&actions<16){
            if(deployable(card.visibleStats().type())){
                var deployment=host.tacticalDeployment(card.id());
                var position=deployment.position();
                if(deployment.upgradeTarget()!=0){
                    var target=position.units().stream().filter(u->u.id()==deployment.upgradeTarget()).findFirst().orElseThrow();
                    attemptedPlays.add(card.id());actions++;submit(view,Action.PLAY,card.id(),target.pose());return true;
                }
                decision=new Decision(card.id(),view.revision(),position,BoardTactics.deployment(position,card.id(),style));
            }else{attemptedPlays.add(card.id());actions++;submit(view,Action.PLAY,card.id(),placement(view,card));}
            return true;
        }
        if(actions<16&&planningSteps>0){
            var position=host.tacticalPosition();
            if(!position.equals(checkedPosition)){
                decision=new Decision(0,view.revision(),position,BoardTactics.movement(position,attemptedMoves,style));return true;
            }
        }
        if(actions<16&&!burned&&available.sacrifices().size()>1){
            burned=true;
            var sacrifice=view.cards().stream().filter(c->available.sacrifices().contains(c.id())).max(Comparator.comparingInt((Battle.CardView c)->c.face()==null?0:c.face().cost())).orElseThrow();
            int side=view.reversed()?-1:1;UUID id=UUID.randomUUID();
            host.motion(new SceneProtocol.Command(battle,sacrifice.id(),id,0,0,SceneProtocol.Operation.CLAIM,SceneMotion.State.still(new BoardGeometry.Pose(0,side*75,view.reversed()?180:0)),SceneMotion.BOARD_BOUNDS,false));
            var lease=host.lease(sacrifice.id(),id);
            if(lease!=null)gesture=new Throw(sacrifice.id(),id,lease,tick,side,Math.floorMod(Long.hashCode(turn)^actor.hashCode(),3));
            return true;
        }
        submit(view,Action.END_TURN,0,null);return true;
    }
    private static boolean deployable(CardDefinition.Type type){return type==CardDefinition.Type.CREATURE||type==CardDefinition.Type.STRUCTURE;}
    private void submit(Battle.View view,Action action,long card,BoardGeometry.Pose pose){host.submit(new Request(battle,UUID.randomUUID(),view.revision(),action,card,pose));}
    private static BoardGeometry.Pose placement(Battle.View view,Battle.CardView card){
        var hero=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow().pose();
        int side=view.reversed()?-1:1;double angle=view.reversed()?180:0;
        var type=card.visibleStats().type();
        BoardGeometry.Pose result;
        if(deployable(type))throw new IllegalArgumentException("Placement requires tactical facts");
        else if(type==CardDefinition.Type.ITEM)result=new BoardGeometry.Pose(hero.x()+12,hero.y()+side*8,angle);
        else result=new BoardGeometry.Pose(0,side*8,angle);
        // Vary the proposed landing point, without moving existing objects.
        var random=ThreadLocalRandom.current();
        double spread=type==CardDefinition.Type.SPELL?18:4;
        double offsetY=random.nextDouble(-spread/2,spread/2);
        return SceneMotion.bound(new BoardGeometry.Pose(result.x()+random.nextDouble(-spread,spread),result.y()+offsetY,result.angle()));
    }
    private void advanceDecision(Battle.View view,long tick){
        var d=decision;
        if(view.stage()!=Battle.Stage.ACTIVE||view.choice()!=null||!actor.equals(view.activePlayer())||view.revision()!=d.revision()){
            decision=null;nextTick=tick+actionDelay();return;
        }
        boolean done=false;
        for(int i=0;i<4&&!done&&planningSteps>0;i++){done=d.search().step();planningSteps--;}
        if(planningSteps<=0)d.search().finish();
        else if(!done)return;
        decision=null;nextTick=tick+actionDelay();
        var fresh=d.card()==0?host.tacticalPosition():host.tacticalDeployment(d.card()).position();
        if(!fresh.equals(d.position()))return;
        if(d.card()!=0){
            attemptedPlays.add(d.card());var pose=d.search().landing();
            if(pose!=null){actions++;submit(view,Action.PLAY,d.card(),pose);}return;
        }
        checkedPosition=fresh;var plan=d.search().move();if(plan==null){nextTick=tick;return;}
        beginMove(view,plan.card(),plan.pose(),tick);
    }
    private void beginMove(Battle.View view,long card,BoardGeometry.Pose target,long tick){
        attemptedMoves.add(card);actions++;
        var from=view.cards().stream().filter(c->c.id()==card).findFirst().orElseThrow().pose();
        UUID id=UUID.randomUUID();
        host.motion(new SceneProtocol.Command(battle,card,id,0,0,SceneProtocol.Operation.CLAIM,SceneMotion.State.still(from),SceneMotion.BOARD_BOUNDS,false));
        var lease=host.lease(card,id);
        if(lease!=null)movement=new Move(card,id,lease,tick,view.revision(),from,target);
    }
    private void advanceMove(Battle.View view,long tick){
        var m=movement;
        if(view.stage()!=Battle.Stage.ACTIVE||view.choice()!=null||!actor.equals(view.activePlayer())||view.revision()!=m.revision()
                ||!m.lease().equals(host.lease(m.card(),m.id()))||!itemEquip(view,m)&&!BoardTactics.clear(host.tacticalPosition(),m.card(),m.to())
                ||view.cards().stream().noneMatch(c->c.id()==m.card()&&c.zone()==Battle.Zone.PLAY_AREA)){
            cancelMove();nextTick=tick+actionDelay();return;
        }
        long elapsed=tick-m.start();double t=Math.clamp(elapsed/8.0,0,1);t=t*t*(3-2*t);
        var pose=new BoardGeometry.Pose(m.from().x()+(m.to().x()-m.from().x())*t,m.from().y()+(m.to().y()-m.from().y())*t,m.from().angle());
        host.motion(new SceneProtocol.Command(battle,m.card(),m.id(),m.lease().generation(),elapsed+1,
                elapsed<8?SceneProtocol.Operation.SAMPLE:SceneProtocol.Operation.RELEASE,SceneMotion.State.still(pose),SceneMotion.BOARD_BOUNDS,false));
        if(elapsed>=8){
            host.submit(new Request(battle,UUID.randomUUID(),view.revision(),Action.REPOSITION,m.card(),m.to(),null,List.of(),false,m.lease()));
            movement=null;nextTick=tick+actionDelay();
        }
    }
    private boolean itemEquip(Battle.View view,Move move){return view.cards().stream().anyMatch(c->c.id()==move.card()&&c.controller().equals(actor)&&c.visibleStats()!=null&&c.visibleStats().type()==CardDefinition.Type.ITEM);}
    private void cancelMove(){
        if(movement==null)return;var m=movement;
        host.motion(new SceneProtocol.Command(battle,m.card(),m.id(),m.lease().generation(),100,SceneProtocol.Operation.CANCEL,SceneMotion.State.still(m.from()),SceneMotion.BOARD_BOUNDS,false));
        movement=null;
    }
    private void advanceThrow(Battle.View view,long tick){
        var g=gesture;long elapsed=tick-g.start();double angle=g.side()<0?180:0;
        var center=new BoardGeometry.Pose(0,g.side()*8,angle);
        if(elapsed<=6){double t=Math.clamp(elapsed/6.0,0,1);motion(g,elapsed+1,SceneProtocol.Operation.SAMPLE,SceneMotion.State.still(new BoardGeometry.Pose(0,g.side()*(75-67*t),angle)));}
        else if(elapsed>=8&&elapsed<20){
            if(elapsed==8)motion(g,9,SceneProtocol.Operation.RELEASE,new SceneMotion.State(center,g.direction()==0?-900:g.direction()==1?900:0,g.direction()==2?-g.side()*900:0,0));
        }else if(elapsed>=20){host.submit(new Request(battle,UUID.randomUUID(),view.revision(),Action.SACRIFICE,g.card(),null,null,List.of(),false,g.lease()));gesture=null;nextTick=tick+actionDelay();actions++;}
    }
    private void motion(Throw g,long sequence,SceneProtocol.Operation operation,SceneMotion.State state){host.motion(new SceneProtocol.Command(battle,g.card(),g.id(),g.lease().generation(),sequence,operation,state,SceneMotion.BOARD_BOUNDS,false));}
    private void cancel(){decision=null;cancelMove();if(gesture!=null){motion(gesture,100,SceneProtocol.Operation.CANCEL,SceneMotion.State.still(new BoardGeometry.Pose(0,0,0)));gesture=null;}}
}
