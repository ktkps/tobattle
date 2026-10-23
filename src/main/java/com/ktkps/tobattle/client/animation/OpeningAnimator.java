package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.table.TableMovement;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry;
import java.util.*;
import java.util.function.Supplier;

/** Intro and cascading hand arrival, scheduled by the existing AnimationPlan. */
final class OpeningAnimator {
    private final ClientBattleState model;
    private final TableMovement movement;
    private final CardArrangement arrangement;
    private final Supplier<List<BattleAnimator.Card>> hand;
    private OpeningPresentation shown;
    private long deadline;
    OpeningAnimator(ClientBattleState model,TableMovement movement,CardArrangement arrangement,Supplier<List<BattleAnimator.Card>> hand){
        this.model=model;this.movement=movement;this.arrangement=arrangement;this.hand=hand;
    }
    void synchronize(com.ktkps.tobattle.network.BattleProtocol.SessionInfo info){if(info!=null)deadline=System.nanoTime()+info.remainingTicks()*50_000_000L;}
    OpeningPresentation presentation(){return shown==null?null:new OpeningPresentation(shown.phase(),shown.progress(),Math.clamp((deadline-System.nanoTime())/1e9f,0,7));}
    void reset(boolean active){arrangement.opening(active);shown=active?new OpeningPresentation(OpeningPresentation.Phase.WAIT,1):null;}
    AnimationPlan.Effect transition(BattleChange closing){
        boolean exit=closing!=null;
        return new AnimationPlan.Effect(){
            private List<BattleAnimator.Card> cards=List.of();
            private final Map<Long,BoardGeometry.Pose> from=new HashMap<>();
            @Override public void enter(){
                cards=List.copyOf(hand.get());
                if(exit)model.beginDisplay(closing);
                arrangement.opening(!exit);
                for(int i=0;i<cards.size();i++){
                    var card=cards.get(i);var point=arrangement.target(card.shown());
                    var start=exit?card.motion.pose():arrangement.canonical(new com.ktkps.tobattle.client.table.BattleLayout.Point(point.x(),-90,0));
                    movement.seed(card.id,point);movement.animate(card.id);movement.animationPose(card.id,start,start,0);
                    from.put(card.id,start);card.inFlight=true;
                }
                shown=new OpeningPresentation(exit?OpeningPresentation.Phase.EXIT:OpeningPresentation.Phase.ENTER,0);
            }
            @Override public void sample(double progress){
                shown=new OpeningPresentation(exit?OpeningPresentation.Phase.EXIT:OpeningPresentation.Phase.ENTER,(float)progress);
                for(int i=0;i<cards.size();i++){
                    var card=cards.get(i);
                    double p=exit?Math.clamp((progress-.18-i*.035)/.6,0,1):Math.clamp((progress-i*.025)/.8,0,1);
                    double eased=exit?p*p*(3-2*p):1-Math.pow(1-p,3);
                    movement.animationPose(card.id,from.get(card.id),arrangement.canonical(arrangement.target(card.shown())),eased);
                    if(!exit)card.dissolve=(float)(1-p);
                }
            }
            @Override public void finish(){
                if(exit)model.finishDisplay(closing);cancel();
                shown=exit?null:new OpeningPresentation(OpeningPresentation.Phase.WAIT,1);
            }
            @Override public void cancel(){for(var card:cards){card.inFlight=false;card.dissolve=0;movement.endAnimation(card.id);}}
        };
    }
}
