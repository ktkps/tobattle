package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry.Pose;
import com.ktkps.tobattle.core.EffectVisual;
import java.util.*;
import java.util.function.LongFunction;

/** Presentation clock and captured visible endpoints. It never applies damage or chooses targets. */
public final class EffectFlights {
    public static final double WAVE_SPEED=210,TAIL=.16;
    public record Visual(long group,long source,EffectVisual style,Pose from,Pose to,double age,double arrival,double end,boolean arrived){}
    private static final class Flight {
        final long sequence,group,source;final EffectVisual style;
        Pose from,to;double age,arrival,end;boolean arrived;
        Flight(BattleChange change){sequence=change.sequence();group=change.group()>0?change.group():change.sequence();source=change.source().id();style=change.health().visual();}
        Visual view(){return new Visual(group,source,style,from,to,age,arrival,end,arrived);}
    }
    private final Map<Long,Flight> flights=new LinkedHashMap<>();
    private final LongFunction<Pose> poses;
    public EffectFlights(LongFunction<Pose> poses){this.poses=poses;}
    AnimationPlan.Effect travel(BattleChange change){
        if(change.kind()!=BattleChange.Kind.DAMAGE_APPLIED||change.health().amount()<=0||change.health().visual()==null
                ||change.source()==null||change.source().face()==null)return null;
        return new AnimationPlan.Effect(){
            final Flight flight=new Flight(change);
            @Override public void enter(){
                flight.from=poses.apply(flight.source);flight.to=poses.apply(change.card().id());
                if(flight.from==null||flight.to==null)return;
                double distance=Math.hypot(flight.to.x()-flight.from.x(),flight.to.y()-flight.from.y());
                flight.arrival=flight.style.kind()==EffectVisual.Kind.WAVE?.08+distance/WAVE_SPEED:.3;
                flight.end=flight.style.kind()==EffectVisual.Kind.WAVE?Math.max(flight.arrival,.08+Math.hypot(Math.abs(flight.from.x())+com.ktkps.tobattle.core.BoardGeometry.HALF_WIDTH,Math.abs(flight.from.y())+com.ktkps.tobattle.core.BoardGeometry.HALF_HEIGHT)/WAVE_SPEED)+TAIL:flight.arrival+TAIL;
                if(flights.size()<2048)flights.put(flight.sequence,flight);
            }
            @Override public double duration(double planned){return flight.arrival;}
            @Override public void sample(double progress){flight.age=progress*flight.arrival;}
            @Override public void finish(){flight.arrived=true;}
            @Override public void cancel(){flights.remove(flight.sequence);}
        };
    }
    public void advance(double dt){
        for(var flight:flights.values())if(flight.arrived)flight.age+=dt;
        flights.values().removeIf(flight->flight.arrived&&flight.age>=flight.end);
    }
    public List<Visual> visuals(){return flights.values().stream().map(Flight::view).toList();}
    public void clear(){flights.clear();}
}
