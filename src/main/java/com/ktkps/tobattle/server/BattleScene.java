package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.SceneProtocol.*;
import com.ktkps.tobattle.scene.SceneMotion;
import java.util.*;
import java.util.function.BiConsumer;

/** Session-owned ephemeral leases. Only BattleSessions commits a gameplay result. */
final class BattleScene {
    private static final class Flight {
        UUID owner, gesture, request;
        long generation, sequence, tick;
        boolean released;
        Battle.Zone zone;
        SceneMotion.State state;
        final Set<UUID> viewers = new HashSet<>();
    }
    private static final class Rate { long window; int packets, claims; }
    private final Battle battle;
    private final List<UUID> members;
    private final BiConsumer<UUID, Update> send;
    private final Map<Long, Flight> flights = new HashMap<>();
    private final Map<UUID, Rate> rates = new HashMap<>();
    private long generation;
    BattleScene(Battle battle, List<UUID> members, BiConsumer<UUID, Update> send) {
        this.battle=battle; this.members=members; this.send=send;
    }
    private Battle.CardView movable(UUID actor, long id) {
        if (!members.contains(actor) || !battle.tableMovementAllowed()) return null;
        var view=battle.view(actor);
        return view.cards().stream().filter(c -> c.id()==id && (c.zone()==Battle.Zone.PLAY_AREA
                || c.zone()==Battle.Zone.HAND && c.controller().equals(actor) && view.activePlayer().equals(actor)
                    && view.stage()==Battle.Stage.ACTIVE && view.choice()==null)).findFirst().orElse(null);
    }
    private Update update(long card, Flight f, long tick, Status status) {
        return new Update(battle.view(f.owner).id(),card,f.gesture,f.owner,f.generation,f.sequence,tick,status,status==Status.ENDED?f.request:null,f.state);
    }
    private void broadcast(long id, Flight f, long tick, Status status) {
        for (UUID member:members) {
            boolean visible=battle.view(member).cards().stream().anyMatch(c -> c.id()==id);
            boolean terminal=status==Status.REVOKED || status==Status.ENDED;
            if(visible || terminal && f.viewers.contains(member)) {
                f.viewers.add(member);send.accept(member,update(id,f,tick,status));
            }
        }
    }
    void receive(UUID actor, Command command, long tick) {
        refresh(tick);
        Rate rate=rates.computeIfAbsent(actor, ignored -> new Rate());
        if (tick-rate.window>=20 || tick<rate.window) {rate.window=tick;rate.packets=rate.claims=0;}
        if (++rate.packets>48 || command.operation()==Operation.CLAIM && ++rate.claims>8) return;
        var card=movable(actor,command.card());
        Flight current=flights.get(command.card());
        if (command.operation()==Operation.CLAIM) {
            if (card==null || current!=null && !current.released) {
                send.accept(actor,new Update(command.battle(),command.card(),command.gesture(),actor,0,0,tick,Status.DENIED,null,command.state())); return;
            }
            if (current!=null) broadcast(command.card(),current,tick,Status.REVOKED);
            var f=new Flight(); f.owner=actor; f.gesture=command.gesture();f.generation=++generation;
            f.tick=tick;f.zone=card.zone();f.state=SceneMotion.State.still(card.zone()==Battle.Zone.PLAY_AREA
                    ? SceneMotion.bound(command.state().pose()) : command.state().pose());
            flights.put(command.card(),f);broadcast(command.card(),f,tick,Status.GRANTED);return;
        }
        if (current==null || !current.owner.equals(actor) || !current.gesture.equals(command.gesture())) return;
        // A click can end before its grant arrives. Ordered CLAIM/CANCEL still releases that exact gesture.
        if (command.operation()==Operation.CANCEL && command.generation()==0) { revoke(command.card(),tick); return; }
        if (current.generation!=command.generation() || command.sequence()<=current.sequence) return;
        if (command.operation()==Operation.CANCEL || card==null || card.zone()!=current.zone) {
            revoke(command.card(),tick);return;
        }
        // Released flights cannot be dragged again without a fresh generation.
        if (current.released) return;
        current.sequence=command.sequence();current.tick=tick;
        var value=command.state();
        current.state=card.zone()==Battle.Zone.PLAY_AREA
                ? new SceneMotion.State(SceneMotion.bound(value.pose()),value.vx(),value.vy(),value.spin()) : value;
        current.released=command.operation()==Operation.RELEASE;
        broadcast(command.card(),current,tick,current.released?Status.RELEASED:Status.SAMPLE);
    }
    boolean permits(UUID actor, BattleProtocol.Request request) {
        var f=flights.get(request.card()); var ref=request.lease();
        if (ref==null) return f==null;
        return f!=null && f.released && f.owner.equals(actor) && f.gesture.equals(ref.gesture()) && f.generation==ref.generation();
    }
    void complete(BattleProtocol.Request request, long tick, boolean applied) {
        if (request.lease()==null) return;
        Flight f=flights.remove(request.card());
        if (f!=null) {
            f.request=request.request();
            if(applied && request.pose()!=null)f.state=SceneMotion.State.still(request.pose());
            broadcast(request.card(),f,tick,applied?Status.ENDED:Status.REVOKED);
        }
    }
    void refresh(long tick) {
        for (var entry:List.copyOf(flights.entrySet())) {
            var f=entry.getValue(); var card=movable(f.owner,entry.getKey());
            if (card==null || card.zone()!=f.zone || tick-f.tick>100) revoke(entry.getKey(),tick);
        }
    }
    void tick(long tick) {
        refresh(tick);
        for (var entry:flights.entrySet()) {
            var f=entry.getValue();
            if (f.released) f.state=SceneMotion.advance(f.state,.05,f.zone==Battle.Zone.PLAY_AREA);
        }
    }
    void cancel(UUID actor,long tick) {
        for (var entry:List.copyOf(flights.entrySet())) if (entry.getValue().owner.equals(actor)) revoke(entry.getKey(),tick);
    }
    private void revoke(long id,long tick) {
        Flight f=flights.remove(id);if(f!=null)broadcast(id,f,tick,Status.REVOKED);
    }
}
