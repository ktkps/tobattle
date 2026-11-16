package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.*;
import com.ktkps.tobattle.scene.SceneMotion;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** One visual object per owned copy survives every confirmed pile change. No predicted ownership mutations. */
public final class ClientCollection {
    public static final ClientCollection INSTANCE = new ClientCollection();
    public static final class Body {
        public final UUID id;
        private SceneMotion.State motion;
        private BoardGeometry.Pose destination;
        public boolean flying;
        public boolean captured;
        private SceneMotion.Bounds bounds = com.ktkps.tobattle.collection.CardCollection.DEFAULT_TABLE_BOUNDS;
        private double vx, vy, tiltSpeed;
        Body(UUID id, BoardGeometry.Pose pose) { this.id = id; place(pose); }
        public BoardGeometry.Pose pose() { return motion.pose(); }
        public void place(BoardGeometry.Pose pose) { destination = pose; motion = SceneMotion.State.still(pose); flying = captured = false; }
        public void bounds(SceneMotion.Bounds value) { bounds = value; }
        public void grab() { flying = false; captured = true; vx = vy = tiltSpeed = 0; }
        /** Direct grip and EMA/tilt coefficients ported from legacy PhysicalCard.DRAGGING. */
        public void drag(BoardGeometry.Pose target, double seconds) {
            double dt = Math.clamp(seconds, .001, .1), blend = 1 - Math.pow(.4, dt * 60);
            vx += ((target.x() - pose().x()) / dt * .38 - vx) * blend;
            vy += ((target.y() - pose().y()) / dt * .38 - vy) * blend;
            double targetAngle = Math.clamp(vx * 3.6 / 20 * .45, -14, 14);
            double angle = Math.IEEEremainder(pose().angle(), 360);
            tiltSpeed = (tiltSpeed + (targetAngle - angle) * .30) * .60;
            motion = SceneMotion.State.still(new BoardGeometry.Pose(target.x(), target.y(), angle + tiltSpeed * dt * 20));
        }
        public BoardGeometry.Pose release() { return release(vx, vy); }
        public BoardGeometry.Pose release(double vx, double vy) {
            double scale = Math.min(1, SceneMotion.MAX_SPEED / Math.max(1, Math.hypot(vx, vy)));
            motion = new SceneMotion.State(motion.pose(), vx * scale, vy * scale, Math.clamp(tiltSpeed * 20, -1440, 1440)); flying = true; captured = false;
            destination = SceneMotion.advance(motion, 10, true, SceneMotion.Shape.CARD, bounds).pose(); return destination;
        }
        void advance(double dt) { if (flying) { motion = SceneMotion.advance(motion, dt, true, SceneMotion.Shape.CARD, bounds); if (motion.resting()) place(destination); } }
    }
    private final Map<UUID, Body> bodies = new HashMap<>();
    private CollectionProtocol.Update update;
    private UUID transfer, pending;
    private UUID closedSession;
    private int next, count;
    private StringBuilder incoming;
    private long received;
    private final java.util.function.Consumer<CollectionProtocol.Command> transport;
    public ClientCollection() { this(command -> PacketDistributor.sendToServer(new CollectionNetwork.Input(command))); }
    public ClientCollection(java.util.function.Consumer<CollectionProtocol.Command> transport) { this.transport = Objects.requireNonNull(transport); }
    public CollectionProtocol.Update update() { return update; }
    public CardCollection.Copy copy(UUID id) {
        return update==null?null:update.collection().piles().stream().flatMap(p->p.cards().stream()).filter(c->c.id().equals(id)).findFirst().orElse(null);
    }
    public Body body(CardCollection.Copy copy) { return bodies.get(copy.id()); }
    public boolean busy() { return pending != null; }
    public void tick(double dt) { bodies.values().forEach(body -> body.advance(dt)); }
    public void clear() { bodies.clear(); update = null; transfer = pending = null; incoming = null; }
    public void receive(CollectionNetwork.Part part) {
        if (part.index() == 0) { transfer = part.transfer(); next = 0; count = part.count(); incoming = new StringBuilder(); }
        if (!part.transfer().equals(transfer) || part.index() != next || count != part.count() || System.nanoTime() - received > 10_000_000_000L && next > 0) {
            incoming = null; transfer = null; return;
        }
        received = System.nanoTime(); incoming.append(part.text()); next++;
        if (next != count) return;
        var value = CollectionNetwork.JSON.fromJson(incoming.toString(), CollectionProtocol.Update.class); incoming = null; transfer = null;
        if (value.session().equals(closedSession)) return;
        var previous=update==null?null:update.session();
        if(value.closed()){
            if(previous!=null&&previous.equals(value.session())){clear();if((Minecraft.getInstance().screen instanceof TabletopScreen || Minecraft.getInstance().screen instanceof MobSelectionScreen))Minecraft.getInstance().setScreen(null);}return;
        }
        accept(value);
        var mc = Minecraft.getInstance();
        boolean choosing=value.administrator()&&value.entityType().isEmpty();
        if(!value.session().equals(previous)||choosing&&!(mc.screen instanceof MobSelectionScreen)||!choosing&&!(mc.screen instanceof TabletopScreen))
            mc.setScreen(choosing?new MobSelectionScreen(this):new TabletopScreen(this));
    }
    public void accept(CollectionProtocol.Update value) {
        boolean newSession = update == null || !value.session().equals(update.session());
        if (newSession) { bodies.clear(); pending = null; }
        if (pending != null && pending.equals(value.request())) pending = null;
        Set<UUID> living = new HashSet<>();
        for (var pile : value.collection().piles()) for (var copy : pile.cards()) {
            living.add(copy.id()); Body body = bodies.computeIfAbsent(copy.id(), id -> new Body(id, pile.pose()));
            if (!value.accepted() || !body.captured && (!body.flying || !body.destination.equals(pile.pose()))) body.place(pile.pose());
        }
        bodies.keySet().retainAll(living); update = value;
    }
    public void send(CollectionProtocol.Action action, UUID source, UUID target, UUID copy, BoardGeometry.Pose pose, String text, int slot) {
        if (update == null || busy()) return;
        pending = UUID.randomUUID();
        transport.accept(new CollectionProtocol.Command(update.session(), pending, update.collection().revision(), action, source, target, copy, pose, text, slot));
    }
    public UUID drop(List<CardCollection.Pick> picks, UUID target, int index, BoardGeometry.Pose pose, boolean inspect) {
        if (update == null || busy()) return null;
        pending = UUID.randomUUID();
        transport.accept(new CollectionProtocol.Command(update.session(), pending, update.collection().revision(), CollectionProtocol.Action.DROP,
                null, target, null, pose, "", index, picks, inspect));
        return pending;
    }
    public void close(UUID session){if(update!=null&&update.session().equals(session))close();}
    public void close() {
        if (update != null) closedSession = update.session();
        if (update != null) transport.accept(new CollectionProtocol.Command(update.session(), UUID.randomUUID(), update.collection().revision(), CollectionProtocol.Action.CLOSE, null, null, null, null, "", 0));
        clear();
    }
}
