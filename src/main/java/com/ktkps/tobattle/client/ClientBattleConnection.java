package com.ktkps.tobattle.client;

import net.minecraft.client.resources.language.I18n;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattlePayloads;
import com.ktkps.tobattle.network.BattleProtocol;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

/** Client transport lifecycle: one pending action, exact retries and atomic snapshot assembly. */
public final class ClientBattleConnection {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final ClientBattleState state = new ClientBattleState();
    private Request pending, sync;
    private long sentAt, syncAt, assemblyAt;
    private boolean retried, needsSync;
    private UUID transfer;
    private int nextPart, partCount;
    private ByteArrayOutputStream assembly;
    private final LinkedHashMap<UUID, Ack> receipts = new LinkedHashMap<>();
    private java.util.function.Consumer<Message> publicationListener = ignored -> {};
    /** Receives every accepted publication on the client thread, after transport bookkeeping. */
    public void onPublication(java.util.function.Consumer<Message> listener) { publicationListener = java.util.Objects.requireNonNull(listener); }
    public ClientBattleState state() { return state; }
    public boolean ready() { return state.available() && state.view() != null && pending == null && sync == null && assembly == null; }
    /** Motion leases are independent of the one-at-a-time gameplay command channel. */
    public boolean movementReady() { return state.available() && state.view()!=null && sync==null; }
    public Ack takeReceipt(UUID request) { return receipts.remove(request); }

    public Request send(Action action, long card, BoardGeometry.Pose pose) {
        return send(action, card, pose, null, java.util.List.of(), false);
    }
    public Request send(Action action, long card, BoardGeometry.Pose pose, UUID choice, java.util.List<Integer> selected, boolean cancel) {
        return send(action,card,pose,choice,selected,cancel,null);
    }
    public Request send(Action action,long card,BoardGeometry.Pose pose,UUID choice,java.util.List<Integer> selected,boolean cancel,com.ktkps.tobattle.network.SceneProtocol.Lease lease) {
        if (action == Action.SYNC) { synchronize(); return sync; }
        if (!state.available() || state.view() == null) throw new IllegalStateException(I18n.get("battle.tobattle.connection.no_snapshot"));
        if (pending != null || sync != null || assembly != null) throw new IllegalStateException(I18n.get("battle.tobattle.connection.pending"));
        Battle.View view = state.view();
        pending = new Request(view.id(), UUID.randomUUID(), view.revision(), action, card, pose, choice, selected, cancel, lease);
        sentAt = System.nanoTime(); retried = false; transmit(pending);
        return pending;
    }
    public void motion(com.ktkps.tobattle.network.SceneProtocol.Command command) {
        if (Minecraft.getInstance().getConnection()==null) return;
        try { PacketDistributor.sendToServer(new BattlePayloads.MotionCommand(command)); }
        catch (RuntimeException failure) { LOGGER.error("Cannot transmit battle motion", failure); needsSync = true; }
    }
    public void retry() {
        if (pending == null) throw new IllegalStateException(I18n.get("battle.tobattle.connection.no_pending"));
        transmit(pending); retried = true; sentAt = System.nanoTime();
    }
    public void synchronize() {
        if (sync == null) {
            Battle.View view = state.view();
            sync = new Request(view == null ? BattleProtocol.NO_BATTLE : view.id(), UUID.randomUUID(),
                    view == null ? 0 : view.revision(), Action.SYNC, 0, null);
        }
        syncAt = System.nanoTime(); transmit(sync);
    }
    private static void transmit(Request request) {
        if (Minecraft.getInstance().getConnection() == null) throw new IllegalStateException(I18n.get("battle.tobattle.connection.disconnected"));
        PacketDistributor.sendToServer(new BattlePayloads.Command(request));
    }
    public void receive(BattlePayloads.Part part) {
        Message accepted = null;
        try {
            if (part.index() == 0) {
                if (assembly != null) throw new IllegalArgumentException("Interrupted snapshot transfer");
                transfer = part.transfer(); partCount = part.count(); nextPart = 0;
                assembly = new ByteArrayOutputStream(); assemblyAt = System.nanoTime();
            }
            if (assembly == null || !part.transfer().equals(transfer) || part.count() != partCount || part.index() != nextPart) {
                throw new IllegalArgumentException("Snapshot part order mismatch");
            }
            byte[] bytes = part.bytes();
            if (assembly.size() + bytes.length > BattlePayloads.MAX_BYTES) throw new IllegalArgumentException("Snapshot transfer too large");
            assembly.writeBytes(bytes); nextPart++;
            if (nextPart != partCount) return;
            Message message = BattlePayloads.decode(assembly.toByteArray());
            clearAssembly();
            var player = Minecraft.getInstance().player;
            if (player == null || !message.viewer().equals(player.getUUID())) throw new IllegalArgumentException("Wrong snapshot recipient");
            if (!state.apply(message)) return;
            if (message.ack() != null) {
                receipts.put(message.ack().request(), message.ack());
                if (receipts.size() > 128) receipts.remove(receipts.keySet().iterator().next());
                if (pending != null && message.ack().request().equals(pending.request())) pending = null;
                if (sync != null && message.ack().request().equals(sync.request())) {
                    sync = null;
                    if (message.kind() == Kind.STATE || message.kind() == Kind.CLOSED) pending = null;
                }
            }
            if (message.kind() == Kind.CLOSED) { pending = null; sync = null; needsSync = false; }
            else if (message.kind() == Kind.STATE) needsSync = false;
            else if (message.kind() == Kind.UNAVAILABLE || message.ack() != null
                    && (message.ack().reason().equals("rate_limited") || state.view() == null || message.ack().revision() > state.view().revision())) {
                state.unavailable(); needsSync = true;
            }
            accepted = message;
        } catch (RuntimeException failure) {
            LOGGER.error("Cannot apply ToBattle publication", failure);
            clearAssembly(); state.unavailable(); needsSync = true;
        }
        // Presentation failures must never invalidate a correctly assembled server snapshot.
        if (accepted != null) {
            try { publicationListener.accept(accepted); }
            catch (RuntimeException failure) { LOGGER.error("Cannot present accepted ToBattle publication", failure); }
        }
    }
    public void tick() {
        if (Minecraft.getInstance().getConnection() == null) return;
        long now = System.nanoTime();
        if (assembly != null && now - assemblyAt > TimeUnit.SECONDS.toNanos(10)) {
            clearAssembly(); state.unavailable(); needsSync = true;
        }
        if (sync != null && now - syncAt > TimeUnit.SECONDS.toNanos(10)) { sync = null; needsSync = true; }
        if (pending != null && now - sentAt > TimeUnit.SECONDS.toNanos(5)) {
            if (!retried) retry();
            else needsSync = true;
        }
        if (needsSync && sync == null && now - syncAt > TimeUnit.SECONDS.toNanos(5)) synchronize();
    }
    public void clear() { state.clear(); clearAssembly(); receipts.clear(); pending = null; sync = null; needsSync = false; syncAt = 0; }
    private void clearAssembly() { assembly = null; transfer = null; nextPart = 0; partCount = 0; }
}
