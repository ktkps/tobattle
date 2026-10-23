package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.table.SlotTokenLayout;
import com.ktkps.tobattle.client.table.TableMovement;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.core.EffectRuntime;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;

/** Slot presentation on the animator's dependency clock. Never allocates capacity or writes gameplay state. */
public final class SlotTokenAnimations {
    public record Visual(SlotTokens.Token shown,float scale,float opacity){}
    private record Snapshot(SlotTokens.Token token,BoardGeometry.Pose pose){}
    private record Flight(SlotTokens.Token token,BoardGeometry.Pose from,BoardGeometry.Pose to,long card,boolean returning){}
    private final ClientBattleState model;
    private final TableMovement movement;
    private final CardArrangement arrangement;
    private final Map<Long,Visual> visuals=new LinkedHashMap<>();
    SlotTokenAnimations(ClientBattleState model,TableMovement movement,CardArrangement arrangement){
        this.model=model;this.movement=movement;this.arrangement=arrangement;
    }
    Map<Long,Visual> visuals(){return Collections.unmodifiableMap(visuals);}
    void clear(){for(long id:List.copyOf(visuals.keySet()))movement.endAnimation(id);visuals.clear();}
    Transition transition(BattleChange change){
        var delta=change.card();
        boolean slots=delta!=null && (!Objects.equals(delta.before()==null?null:delta.before().slot(),delta.after()==null?null:delta.after().slot())
                || delta.before()!=null && delta.after()!=null && delta.before().slot()!=null && !delta.before().controller().equals(delta.after().controller()));
        boolean limit=change.resource()!=null && change.resource().resource()==EffectRuntime.Resource.CREATURE_LIMIT;
        return slots || limit?new Transition():null;
    }
    private Map<Long,Snapshot> snapshot(){
        Map<Long,Snapshot> result=new LinkedHashMap<>();
        model.tokens().forEach((id,object) -> {
            var token=object.displayed();if(token==null)return;
            var body=movement.body(id);
            var home=SlotTokenLayout.home(token,arrangement.layout(),arrangement.reversed());
            result.put(id,new Snapshot(token,body.placed()?body.visualPose():home));
        });
        return result;
    }
    final class Transition implements AnimationPlan.Effect {
        private Map<Long,Snapshot> before=Map.of();
        private final Map<Long,Flight> flights=new LinkedHashMap<>();
        void before(){before=snapshot();}
        /** Called at both edges of the display delta; VOID departures free their slot only at finish. */
        void changed(){
            var after=snapshot();var ids=new LinkedHashSet<>(before.keySet());ids.addAll(after.keySet());
            for(long id:ids){
                if(flights.containsKey(id))continue;
                var a=before.get(id);var b=after.get(id);
                boolean was=a!=null && a.token.available(),now=b!=null && b.token.available();
                if(was==now)continue;
                SlotTokens.Token token=now?b.token:a.token;
                long card=now?(a==null?0:a.token.occupant()):(b==null?0:b.token.occupant());
                var object=model.cards().get(card);
                BoardGeometry.Pose cardPose=object==null?null:movement.body(card).placed()?movement.body(card).visualPose()
                        :object.displayed()==null?null:object.displayed().pose();
                var home=SlotTokenLayout.home(token,arrangement.layout(),arrangement.reversed());
                var saved=model.tokens().get(id);
                var target=now?(saved!=null && saved.pose()!=null?saved.pose():home):cardPose==null?a.pose:cardPose;
                var origin=now?(cardPose==null?home:cardPose):a.pose;
                var flight=new Flight(token,origin,target,card,now);flights.put(id,flight);
                movement.seed(id,arrangement.layout().board(origin,arrangement.reversed()));
                movement.animate(id);movement.raise(id);
                movement.animationPose(id,origin,origin,0);
                visuals.put(id,new Visual(token,now?.15f:1,now?0:1));
            }
        }
        @Override public void sample(double progress){
            double p=progress*progress*(3-2*progress);
            flights.forEach((id,flight) -> {
                var target=flight.to;
                var object=model.tokens().get(id);
                if(flight.returning && object!=null && object.pose()!=null)target=object.pose();
                // The played card can still be travelling when the slot disappears from the display cursor.
                if(!flight.returning && flight.card>0 && movement.body(flight.card).placed())target=movement.body(flight.card).visualPose();
                movement.animationPose(id,flight.from,target,p);
                movement.animationOffset(id,0,-Math.sin(progress*Math.PI)*5);
                float scale=(float)(flight.returning?.15+.85*p:1-.88*p);
                float opacity=(float)(flight.returning?Math.min(1,progress*4):Math.min(1,(1-progress)*4));
                visuals.put(id,new Visual(flight.token,scale,opacity));
            });
        }
        @Override public void finish(){cancel();}
        @Override public void cancel(){
            flights.keySet().forEach(id -> {visuals.remove(id);movement.endAnimation(id);});flights.clear();
        }
    }
}
