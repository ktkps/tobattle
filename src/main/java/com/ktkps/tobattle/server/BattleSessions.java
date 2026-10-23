package com.ktkps.tobattle.server;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattlePayloads;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Session membership, request deduplication and delivery. Game rules remain inside Battle. */
public final class BattleSessions {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int REPLAY_WINDOW = 128;
    private static final int OPENING_TICKS=7*20;
    private static final Map<MinecraftServer, Store> SERVERS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final class Store {
        final Map<UUID, Session> members = new HashMap<>();
        final Map<UUID, Rate> rates = new HashMap<>();
        final Map<UUID, Long> sequences = new HashMap<>();
        long sequence(UUID viewer) { return sequences.merge(viewer, 1L, Long::sum); }
    }
    private static final class Rate {
        long window = -20;
        int requests, actions, syncs;
        boolean allow(long tick, Action action) {
            if (tick < window || tick - window >= 20) { window = tick; requests = actions = syncs = 0; }
            if (requests++ >= 48) return false;
            return switch (action) {
                case SYNC -> syncs++ < 2;
                default -> actions++ < 8;
            };
        }
    }
    private record Cached(Request request, Ack ack) {}
    private static final class Session {
        final BattleScene scene;
        final BattleTurnClock clock = new BattleTurnClock();
        final long openingDeadline;
        UUID timedChoice;
        long choiceDeadline;
        final Battle battle;
        final UUID id;
        final List<UUID> members;
        final Map<UUID, LinkedHashMap<UUID, Cached>> requests = new HashMap<>();
        Session(MinecraftServer server, Battle battle, UUID first, UUID second) {
            this.battle = battle; id = battle.view(first).id(); members = List.of(first, second);
            openingDeadline=server.getTickCount()+OPENING_TICKS;
            scene = new BattleScene(battle, members, (member, update) -> {
                var player = server.getPlayerList().getPlayer(member);
                if (player != null) PacketDistributor.sendToPlayer(player, new BattlePayloads.MotionUpdate(update));
            });
            members.forEach(member -> requests.put(member, new LinkedHashMap<>()));
        }
    }
    private BattleSessions() {}
    private static Store store(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Session accessed outside server thread");
        return SERVERS.computeIfAbsent(server, ignored -> new Store());
    }
    public static boolean contains(ServerPlayer player) { return store(player.getServer()).members.containsKey(player.getUUID()); }
    public static Battle.View view(ServerPlayer player) {
        Session session = store(player.getServer()).members.get(player.getUUID());
        return session == null ? null : session.battle.view(player.getUUID());
    }
    public static void start(Battle battle, ServerPlayer first, ServerPlayer second) {
        if (first.getServer() != second.getServer() || first.getUUID().equals(second.getUUID())) throw new IllegalArgumentException("Invalid participants");
        Store store = store(first.getServer());
        if (store.members.containsKey(first.getUUID()) || store.members.containsKey(second.getUUID())) throw new IllegalStateException("Participant already in battle");
        battle.view(first.getUUID()); battle.view(second.getUUID());
        Session session = new Session(first.getServer(), battle, first.getUUID(), second.getUUID());
        session.members.forEach(member -> store.members.put(member, session));
        publish(first.getServer(), store, session, null, null, List.of());
    }
    public static void motion(ServerPlayer player, com.ktkps.tobattle.network.SceneProtocol.Command command) {
        var session=store(player.getServer()).members.get(player.getUUID());
        if (session!=null && session.id.equals(command.battle())) session.scene.receive(player.getUUID(),command,player.getServer().getTickCount());
    }
    /** Developer commands and network packets enter exactly the same request path. */
    public static Ack perform(ServerPlayer player, Action action, long card, BoardGeometry.Pose pose) {
        Battle.View view = view(player);
        return submit(player, new Request(view == null ? BattleProtocol.NO_BATTLE : view.id(), UUID.randomUUID(),
                view == null ? 0 : view.revision(), action, card, pose));
    }
    public static Ack submit(ServerPlayer player, Request request) {
        MinecraftServer server = player.getServer(); Store store = store(server);
        Session session = store.members.get(player.getUUID());
        if (!store.rates.computeIfAbsent(player.getUUID(), ignored -> new Rate()).allow(server.getTickCount(), request.action())) {
            Cached cached = session == null ? null : session.requests.get(player.getUUID()).get(request.request());
            Ack ack = cached != null && cached.request.equals(request) ? cached.ack
                    : new Ack(request.request(), request.battle(), Result.REFUSED, session == null ? 0 : session.battle.revision(), "rate_limited");
            send(player, new Message(store.sequence(player.getUUID()), player.getUUID(), session == null ? BattleProtocol.NO_BATTLE : session.id,
                    Kind.RECEIPT, ack, null, List.of()));
            return ack;
        }
        if (session == null) {
            Ack ack = new Ack(request.request(), request.battle(), Result.REFUSED, 0, "no_battle");
            send(player, new Message(store.sequence(player.getUUID()), player.getUUID(), BattleProtocol.NO_BATTLE, Kind.CLOSED, ack, null, List.of()));
            return ack;
        }
        Battle.View current = session.battle.view(player.getUUID());
        if (request.action() == Action.SYNC) {
            Ack ack = new Ack(request.request(), current.id(), Result.SYNCED, current.revision(), "");
            sendState(player, store, session, ack, List.of()); return ack;
        }
        if (!request.battle().equals(current.id())) {
            Ack ack = new Ack(request.request(), request.battle(), Result.REFUSED, current.revision(), "wrong_battle");
            sendState(player, store, session, ack, List.of()); return ack;
        }
        LinkedHashMap<UUID, Cached> requests = session.requests.get(player.getUUID());
        Cached cached = requests.get(request.request());
        if (cached != null) {
            Ack ack = cached.request.equals(request) ? cached.ack
                    : new Ack(request.request(), current.id(), Result.REFUSED, current.revision(), "request_id_reused");
            // A repeat returns its original outcome plus a fresh snapshot, never its historical facts.
            sendState(player, store, session, ack, List.of()); return ack;
        }
        if (request.action() == Action.ACKNOWLEDGE_RESULT) {
            if (request.revision() != current.revision() || current.stage() != Battle.Stage.FINISHED && current.stage() != Battle.Stage.FAULTED) {
                Ack ack = new Ack(request.request(), current.id(), Result.REFUSED, current.revision(),
                        request.revision() != current.revision() ? "stale_command" : "battle_not_finished");
                sendState(player, store, session, ack, List.of()); return ack;
            }
            Ack ack = new Ack(request.request(), current.id(), Result.APPLIED, current.revision(), "");
            detach(player, store, session, ack);
            return ack;
        }
        session.scene.refresh(server.getTickCount());
        boolean spatial = request.action()==Action.PLAY || request.action()==Action.REPOSITION || request.action()==Action.SACRIFICE;
        if (spatial && (!session.scene.permits(player.getUUID(),request)
                || request.action()!=Action.SACRIFICE && request.pose()!=null && !request.pose().equals(com.ktkps.tobattle.scene.SceneMotion.bound(request.pose())))) {
            Ack ack = new Ack(request.request(),current.id(),Result.REFUSED,current.revision(),"stale_gesture");
            send(player,new Message(store.sequence(player.getUUID()),player.getUUID(),current.id(),Kind.RECEIPT,ack,null,List.of())); return ack;
        }
        Battle.Transition transition = switch (request.action()) {
            case MULLIGAN_KEEP, MULLIGAN_REPLACE -> server.getTickCount()>=session.openingDeadline
                    ?session.battle.expireOpening():session.battle.mulligan(player.getUUID(),request.action()==Action.MULLIGAN_REPLACE,current.revision());
            case PLAY -> session.battle.play(player.getUUID(), request.card(), request.revision(), request.pose());
            // A verified lease protects this object. Unrelated objects may have advanced the revision.
            case REPOSITION -> session.battle.reposition(player.getUUID(), request.card(),
                    request.lease()==null?request.revision():current.revision(), request.pose());
            case CHOOSE -> session.battle.choose(player.getUUID(), request.choice(), request.revision(), request.selected(), request.cancel());
            case SACRIFICE -> session.battle.sacrifice(player.getUUID(), request.card(), request.revision());
            case END_TURN -> session.battle.endTurn(player.getUUID(), request.revision());
            case TOGGLE_ATTACK_SKIP -> session.battle.toggleAttackSkip(player.getUUID(), request.card(), request.revision());
            case TOGGLE_DEMOLITION -> session.battle.toggleDemolition(player.getUUID(),request.card(),request.revision());
            case SURRENDER -> session.battle.surrender(player.getUUID(), request.revision());
            case SYNC, ACKNOWLEDGE_RESULT -> throw new IllegalStateException("Session action already handled");
        };
        Result result = Result.valueOf(transition.status().name());
        String reason = transition.status() == Battle.Status.FAILED ? "execution_failed" : transition.reason();
        if (transition.status() == Battle.Status.FAILED) LOGGER.error("Battle {} request {} failed: {}", current.id(), request.request(), transition.reason());
        Ack ack = new Ack(request.request(), current.id(), result, transition.revision(), reason);
        requests.put(request.request(), new Cached(request, ack));
        if (requests.size() > REPLAY_WINDOW) requests.remove(requests.keySet().iterator().next());
        session.scene.complete(request, server.getTickCount(), result==Result.APPLIED);
        if (transition.revision() != current.revision()) publish(server, store, session, player.getUUID(), ack, transition.events());
        else send(player,new Message(store.sequence(player.getUUID()),player.getUUID(),current.id(),Kind.RECEIPT,ack,null,List.of()));
        return ack;
    }
    private static void publish(MinecraftServer server, Store store, Session session, UUID sender, Ack ack, List<Battle.Event> events) {
        session.scene.refresh(server.getTickCount());
        for (UUID member : session.members) {
            if (store.members.get(member) != session) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(member);
            if (player == null) continue;
            List<BattleChange> visible = events.stream().filter(event -> event.viewers().contains(member))
                    .map(event -> event.projections().get(member)).toList();
            sendState(player, store, session, member.equals(sender) ? ack : null, visible,
                    ack == null || sender == null ? null : new Origin(ack.request(), sender));
        }
    }
    private static void sendState(ServerPlayer player, Store store, Session session, Ack ack, List<BattleChange> facts) {
        sendState(player, store, session, ack, facts, ack == null ? null : new Origin(ack.request(), player.getUUID()));
    }
    private static void sendState(ServerPlayer player, Store store, Session session, Ack ack, List<BattleChange> facts, Origin origin) {
        if (ack != null && facts.isEmpty()) session.scene.cancel(player.getUUID(),player.getServer().getTickCount());
        Battle.View snapshot = session.battle.view(player.getUUID());
        var participants = session.members.stream().map(id -> {
            var participant = player.getServer().getPlayerList().getPlayer(id);
            return new ParticipantInfo(id, participant == null ? "Игрок" : participant.getDisplayName().getString());
        }).toList();
        var info = snapshot.stage()==Battle.Stage.MULLIGAN
                ?new SessionInfo((int)Math.clamp(session.openingDeadline-player.getServer().getTickCount(),0,OPENING_TICKS),OPENING_TICKS,false,participants)
                :session.clock.project(snapshot, player.getServer().getTickCount(), participants);
        send(player, new Message(store.sequence(player.getUUID()), player.getUUID(), snapshot.id(), Kind.STATE, ack, snapshot, facts, info, ack != null && facts.isEmpty(), origin));
    }
    private static void send(ServerPlayer player, Message message) {
        List<BattlePayloads.Part> parts;
        try { parts = BattlePayloads.encode(message); }
        catch (RuntimeException failure) {
            LOGGER.error("Cannot encode battle publication {}", message.battle(), failure);
            // Explicit loss of availability; no partial snapshot and no false confirmation of local state.
            parts = BattlePayloads.encode(new Message(message.sequence(), message.viewer(), message.battle(), Kind.UNAVAILABLE,
                    message.ack(), null, List.of()));
        }
        try { for (BattlePayloads.Part part : parts) PacketDistributor.sendToPlayer(player, part); }
        catch (RuntimeException failure) { LOGGER.error("Cannot deliver battle publication {} to {}", message.battle(), player.getUUID(), failure); }
    }
    public static boolean reset(ServerPlayer actor) {
        MinecraftServer server = actor.getServer(); Store store = store(server);
        Session session = store.members.get(actor.getUUID());
        if (session == null) return false;
        session.battle.close();
        for (UUID member : session.members) {
            if (store.members.get(member) != session) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(member);
            if (player != null) detach(player, store, session, null);
            else store.members.remove(member, session);
        }
        return true;
    }
    private static void detach(ServerPlayer player, Store store, Session session, Ack ack) {
        if (!store.members.remove(player.getUUID(), session)) return;
        session.requests.remove(player.getUUID());
        session.scene.cancel(player.getUUID(),player.getServer().getTickCount());
        send(player, new Message(store.sequence(player.getUUID()), player.getUUID(), session.id, Kind.CLOSED, ack, null, List.of()));
    }
    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) perform(player, Action.SYNC, 0, null);
    }
    public static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Store store = store(player.getServer()); store.rates.remove(player.getUUID());
            Session session = store.members.get(player.getUUID());
            if (session != null) {
                Battle.Transition transition = session.battle.disconnected(player.getUUID());
                store.members.remove(player.getUUID(), session);
                session.requests.remove(player.getUUID());
        session.scene.cancel(player.getUUID(),player.getServer().getTickCount());
                        if (transition.status() == Battle.Status.APPLIED) publish(player.getServer(), store, session, null, null, transition.events());
            }
            store.sequences.remove(player.getUUID());
        }
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server = event.getServer(); var store = store(server); long now = server.getTickCount();
        for (var session : java.util.Set.copyOf(store.members.values())) {
            session.scene.tick(now);
            var clockView = session.battle.view(session.members.getFirst());
            if(clockView.stage()==Battle.Stage.MULLIGAN){
                if(now>=session.openingDeadline){
                    var transition=session.battle.expireOpening();
                    if(transition.status()!=Battle.Status.REFUSED)publish(server,store,session,null,null,transition.events());
                }else if(now%10==0)publish(server,store,session,null,null,List.of());
                continue;
            }
            session.clock.update(clockView, now);
            if (session.clock.expired(clockView, now)) {
                var transition = session.battle.endTurn(clockView.activePlayer(), clockView.revision());
                if (transition.status() != Battle.Status.REFUSED) publish(server, store, session, null, null, transition.events());
            } else if (clockView.stage() == Battle.Stage.ACTIVE && now % 20 == 0) {
                publish(server, store, session, null, null, List.of());
            }
            var pending = session.battle.pending(); int duration = session.battle.choiceTimeoutTicks();
            UUID token = pending == null || duration == 0 ? null : pending.token();
            if (!java.util.Objects.equals(token, session.timedChoice)) {
                session.timedChoice = token; session.choiceDeadline = now + duration;
            }
            if (token != null && now >= session.choiceDeadline) {
                var transition = session.battle.expireChoice(token);
                session.timedChoice = null;
                if (transition.status() != Battle.Status.REFUSED) publish(server, store, session, null, null, transition.events());
            }
        }
    }
    public static void stopped(ServerStoppedEvent event) {
        Store store = SERVERS.remove(event.getServer());
        if (store != null) store.members.values().stream().distinct().forEach(session -> session.battle.close());
    }
}
