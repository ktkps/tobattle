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
        Ack submit(Request request);
        void motion(SceneProtocol.Command command);
        SceneProtocol.Lease lease(long card,UUID gesture);
    }
    private final UUID actor,battle;
    private final Host host;
    private long nextTick,turn=-1;
    private int actions;
    private boolean burned;
    private Throw gesture;
    private record Throw(long card,UUID id,SceneProtocol.Lease lease,long start,int side,int direction) {}
    private static int actionDelay(){return ThreadLocalRandom.current().nextInt(40,65);}
    public MobBattleAi(UUID actor,UUID battle,Host host){this.actor=actor;this.battle=battle;this.host=host;}
    public boolean tick(long tick){
        var view=host.view();
        if(view==null||!battle.equals(view.id())||view.stage()==Battle.Stage.FINISHED||view.stage()==Battle.Stage.FAULTED){cancel();return false;}
        if(view.stage()==Battle.Stage.MULLIGAN){
            if(!view.opening().ready())submit(view,Action.MULLIGAN_KEEP,0,null);
            return true;
        }
        if(view.turn()!=turn){
            turn=view.turn();actions=0;burned=false;
            if(actor.equals(view.activePlayer()))nextTick=tick+actionDelay();
        }
        if(gesture!=null){
            if(view.stage()!=Battle.Stage.ACTIVE||!actor.equals(view.activePlayer())||view.cards().stream().noneMatch(c->c.id()==gesture.card()&&c.zone()==Battle.Zone.HAND)){cancel();}
            else {advanceThrow(view,tick);return true;}
        }
        // Idle polling must not consume the thinking pause before the mob's next decision.
        if(view.choice()==null && (view.stage()!=Battle.Stage.ACTIVE || !actor.equals(view.activePlayer())))return true;
        if(tick<nextTick)return true;
        nextTick=tick+actionDelay();
        if(view.choice()!=null){
            var choice=view.choice();int count=Math.min(choice.options().size(),Math.max(choice.minimum(),Math.min(1,choice.maximum())));
            host.submit(new Request(battle,UUID.randomUUID(),view.revision(),Action.CHOOSE,0,null,choice.token(),choice.options().stream().limit(count).map(Battle.ChoiceOption::index).toList(),false));
            return true;
        }
        if(view.stage()!=Battle.Stage.ACTIVE||!actor.equals(view.activePlayer()))return true;
        var available=host.availableActions();
        var card=view.cards().stream().filter(c->available.plays().contains(c.id())).min(Comparator.comparingInt((Battle.CardView c)->c.face()==null?0:c.face().cost()).thenComparingLong(Battle.CardView::zoneOrder)).orElse(null);
        if(card!=null&&actions++<16){submit(view,Action.PLAY,card.id(),placement(view,card,available));return true;}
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
    private void submit(Battle.View view,Action action,long card,BoardGeometry.Pose pose){host.submit(new Request(battle,UUID.randomUUID(),view.revision(),action,card,pose));}
    public static BoardGeometry.Pose placement(Battle.View view,Battle.CardView card,Battle.AvailableActions available){
        var hero=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow().pose();
        int side=view.reversed()?-1:1;double angle=view.reversed()?180:0;
        var type=card.visibleStats().type();
        BoardGeometry.Pose result;
        if(type==CardDefinition.Type.BUILDING){boolean shared=available.buildingSlots().get(card.id())==Battle.BuildingSlot.SHARED;result=new BoardGeometry.Pose(shared?76:104,shared?0:hero.y(),angle);}
        else if(type==CardDefinition.Type.CREATURE){
            var occupied=new HashSet<Integer>();view.cards().stream().filter(c->c.controller().equals(card.controller())&&c.slot()!=null&&c.slot().kind()==Battle.SlotKind.CREATURE).forEach(c->occupied.add(c.slot().index()));
            int slot=0;while(occupied.contains(slot))slot++;result=new BoardGeometry.Pose(hero.x()+28*(slot+1),hero.y(),angle);
        }else if(type==CardDefinition.Type.WEAPON)result=new BoardGeometry.Pose(hero.x()+12,hero.y()+side*8,angle);
        else result=new BoardGeometry.Pose(0,side*8,angle);
        // Vary the proposed landing point, without moving existing objects or changing facing.
        var random=ThreadLocalRandom.current();
        double spread=type==CardDefinition.Type.SPELL?18:4;
        double offsetY=type==CardDefinition.Type.BUILDING?0:random.nextDouble(-spread/2,spread/2);
        return SceneMotion.bound(new BoardGeometry.Pose(result.x()+random.nextDouble(-spread,spread),result.y()+offsetY,result.angle()));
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
    private void cancel(){if(gesture!=null){motion(gesture,100,SceneProtocol.Operation.CANCEL,SceneMotion.State.still(new BoardGeometry.Pose(0,0,0)));gesture=null;}}
}
