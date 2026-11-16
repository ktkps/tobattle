package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.SceneProtocol.*;
import com.ktkps.tobattle.scene.SceneMotion;
import com.ktkps.tobattle.scene.SlotTokens;
import java.util.*;
import java.util.function.BiConsumer;

/** Shared leases/physics for cards and scene tokens. Token positions never enter battle rules. */
final class BattleScene {
    private static final class Flight {
        UUID owner,gesture,request;
        long generation,sequence,tick,order;
        boolean released,docked;
        Battle.Zone zone;
        SceneMotion.State state;
        SceneMotion.Bounds bounds;
        final Set<UUID> viewers=new HashSet<>();
    }
    private static final class Rate {long window;int packets,claims;}
    private final Battle battle;
    private final UUID battleId;
    private final List<UUID> members;
    private final BiConsumer<UUID,Update> send;
    private final Map<Long,Flight> flights=new HashMap<>(),restedTokens=new HashMap<>();
    private final Map<UUID,Rate> rates=new HashMap<>();
    private long generation,targetSequence;
    private final BiConsumer<UUID,Targets> sendTargets;
    BattleScene(Battle battle,List<UUID> members,BiConsumer<UUID,Update> send,BiConsumer<UUID,Targets> sendTargets){this.battle=battle;this.battleId=battle.view(members.getFirst()).id();this.members=members;this.send=send;this.sendTargets=sendTargets;}
    private boolean availableToken(UUID actor,long id){
        var view=battle.view(actor);
        return SlotTokens.project(view,actor,view.cards()).stream().anyMatch(t -> t.id()==id && t.available());
    }
    private Battle.Zone movable(UUID actor,long id){
        if(!members.contains(actor) || !battle.tableMovementAllowed())return null;
        if(SlotTokens.isToken(id))return availableToken(actor,id)?Battle.Zone.PLAY_AREA:null;
        return battle.movableCard(actor,id);
    }
    private Update update(long object,Flight f,long tick,Status status){
        return new Update(battleId,object,f.gesture,f.owner,f.generation,f.sequence,tick,status,
                status==Status.ENDED?f.request:null,f.state,f.bounds,f.docked,f.order);
    }
    private void broadcast(long id,Flight f,long tick,Status status){
        for(UUID member:members){
            boolean visible=SlotTokens.isToken(id)?availableToken(member,id):(f.zone==Battle.Zone.PLAY_AREA||f.zone==Battle.Zone.HAND);
            if(visible || (status==Status.REVOKED || status==Status.ENDED) && f.viewers.contains(member)){
                f.viewers.add(member);send.accept(member,update(id,f,tick,status));
            }
        }
    }
    /** Returns true only for accepted input, excluding synchronization and automatic settling. */
    boolean receive(UUID actor,Command command,long tick){
        if(!members.contains(actor))return false;
        refresh(tick);
        var rate=rates.computeIfAbsent(actor,ignored -> new Rate());
        if(tick-rate.window>=20 || tick<rate.window){rate.window=tick;rate.packets=rate.claims=0;}
        if(++rate.packets>48 || command.operation()==Operation.CLAIM && ++rate.claims>8)return false;
        if(command.operation()==Operation.SYNC){synchronize(actor,tick);return false;}
        long id=command.object();var zone=movable(actor,id);var current=flights.get(id);
        if(command.operation()==Operation.CLAIM){
            if(zone==null || current!=null && !current.released){
                send.accept(actor,new Update(command.battle(),id,command.gesture(),actor,0,0,tick,Status.DENIED,null,command.state(),command.bounds(),false,0));return false;
            }
            if(current!=null)broadcast(id,current,tick,Status.REVOKED);
            var f=new Flight();f.owner=actor;f.gesture=command.gesture();f.generation=++generation;f.tick=tick;f.zone=zone;
            f.order=id>0?battle.raiseTableCard(id):0;
            f.bounds=SlotTokens.isToken(id)?command.bounds():SceneMotion.BOARD_BOUNDS;
            f.state=SceneMotion.State.still(zone==Battle.Zone.PLAY_AREA?SceneMotion.bound(command.state().pose(),SceneMotion.shape(id),f.bounds):command.state().pose());
            flights.put(id,f);broadcast(id,f,tick,Status.GRANTED);return true;
        }
        if(current==null || !current.owner.equals(actor) || !current.gesture.equals(command.gesture()))return false;
        if(command.operation()==Operation.CANCEL && command.generation()==0){revoke(id,tick);return true;}
        if(current.generation!=command.generation() || command.sequence()<=current.sequence)return false;
        if(command.operation()==Operation.CANCEL || zone==null || zone!=current.zone){revoke(id,tick);return command.operation()==Operation.CANCEL;}
        if(command.operation()==Operation.SETTLE){
            if(!SlotTokens.isToken(id) || !current.released)return false;
            current.docked=command.docked();
            current.sequence=command.sequence();current.state=SceneMotion.State.still(SceneMotion.bound(command.state().pose(),SceneMotion.Shape.TOKEN,current.bounds));
            restedTokens.put(id,current);flights.remove(id);broadcast(id,current,tick,Status.SETTLED);return false;
        }
        if(current.released)return false;
        boolean activity=command.operation()==Operation.RELEASE || !current.state.pose().equals(command.state().pose());
        current.sequence=command.sequence();current.tick=tick;var value=command.state();
        current.state=zone==Battle.Zone.PLAY_AREA?new SceneMotion.State(SceneMotion.bound(value.pose(),SceneMotion.shape(id),current.bounds),
                value.vx(),value.vy(),value.spin(),value.rotationPhase()):value;
        current.released=command.operation()==Operation.RELEASE;
        broadcast(id,current,tick,current.released?Status.RELEASED:Status.SAMPLE);
        return activity;
    }
    private void synchronize(UUID actor,long tick){
        for(var entry:restedTokens.entrySet())if(!flights.containsKey(entry.getKey()))send.accept(actor,update(entry.getKey(),entry.getValue(),tick,Status.RESTORED));
        for(var entry:flights.entrySet()){
            var flight=entry.getValue();flight.viewers.add(actor);
            send.accept(actor,update(entry.getKey(),flight,tick,flight.released?Status.RELEASED:Status.GRANTED));
        }
    }
    com.ktkps.tobattle.network.SceneProtocol.Lease lease(UUID actor,long object,UUID gesture){
        var flight=flights.get(object);
        return flight!=null&&flight.owner.equals(actor)&&flight.gesture.equals(gesture)?new com.ktkps.tobattle.network.SceneProtocol.Lease(gesture,flight.generation):null;
    }
    boolean permits(UUID actor,BattleProtocol.Request request){
        var f=flights.get(request.card());var ref=request.lease();
        return ref==null?f==null:f!=null && f.released && f.owner.equals(actor) && f.gesture.equals(ref.gesture()) && f.generation==ref.generation();
    }
    void complete(BattleProtocol.Request request,long tick,boolean applied){
        if(request.lease()==null)return;
        var f=flights.remove(request.card());
        if(f!=null){f.request=request.request();if(applied && request.pose()!=null)f.state=SceneMotion.State.still(request.pose());
            broadcast(request.card(),f,tick,applied?Status.ENDED:Status.REVOKED);}
    }
    void refresh(long tick){
        for(var entry:List.copyOf(flights.entrySet())){
            var f=entry.getValue();var zone=movable(f.owner,entry.getKey());
            if(zone==null || zone!=f.zone || tick-f.tick>100)revoke(entry.getKey(),tick);
        }
        restedTokens.keySet().removeIf(id -> !availableToken(members.getFirst(),id));
    }
    /** Revoke gestures whose zone or permission changed after the committed action. */
    void committed(List<Battle.Event> events,long tick){refresh(tick);}
    void tick(long tick){
        refresh(tick);
        if(!battle.tableMovementAllowed()){
            if(tick%2==0)for(var member:members)sendTargets.accept(member,new Targets(battleId,++targetSequence,Map.of()));
            return;
        }
        var objects=battle.tableCards();var poses=new LinkedHashMap<Long,com.ktkps.tobattle.core.BoardGeometry.Pose>();
        objects.forEach(c->poses.put(c.id(),c.pose()));
        flights.forEach((id,f)->{if(f.zone==Battle.Zone.PLAY_AREA)poses.put(id,f.state.pose());});
        var committed=new LinkedHashMap<Long,com.ktkps.tobattle.core.BoardGeometry.Pose>();
        for(var entry:List.copyOf(flights.entrySet())){
            long id=entry.getKey();var f=entry.getValue();if(!f.released)continue;
            f.state=SceneMotion.advance(f.state,.05,f.zone==Battle.Zone.PLAY_AREA,SceneMotion.shape(id),f.bounds);
            if(f.zone==Battle.Zone.PLAY_AREA&&id>0){
                if(f.state.resting())f.state=SceneMotion.State.still(f.state.pose());
                poses.put(id,f.state.pose());committed.put(id,f.state.pose());
                if(tick%2==0){f.sequence++;broadcast(id,f,tick,f.state.resting()?Status.RESTING:Status.RELEASED);f.tick=tick;}
            }
        }
        battle.arrange(committed);
        if(tick%2==0){
            for(var member:members){
                var preview=battle.attackPreview(member,poses);
                sendTargets.accept(member,new Targets(battleId,++targetSequence,preview.attacks(),preview.skipped(),preview.damage()));
            }
        }
    }
    Map<Long,com.ktkps.tobattle.core.BoardGeometry.Pose> freeze(long tick,UUID request){
        var positions=new LinkedHashMap<Long,com.ktkps.tobattle.core.BoardGeometry.Pose>();
        for(var entry:List.copyOf(flights.entrySet())){
            long id=entry.getKey();var f=entry.getValue();
            if(id>0&&f.zone==Battle.Zone.PLAY_AREA&&f.released){
                positions.put(id,f.state.pose());f.request=request==null?UUID.randomUUID():request;
                broadcast(id,f,tick,Status.ENDED);flights.remove(id);
            }else revoke(id,tick);
        }
        return Map.copyOf(positions);
    }
    void cancel(UUID actor,long tick){for(var entry:List.copyOf(flights.entrySet()))if(entry.getValue().owner.equals(actor))revoke(entry.getKey(),tick);}
    private void revoke(long id,long tick){var f=flights.remove(id);if(f!=null)broadcast(id,f,tick,Status.REVOKED);}
}
