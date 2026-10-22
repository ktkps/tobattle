package com.ktkps.tobattle.client;

import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.client.animation.CardArrangement;
import com.ktkps.tobattle.client.table.BattleInteraction;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.ktkps.tobattle.client.table.BattlePresentation;
import com.ktkps.tobattle.network.BattleProtocol;
import com.mojang.logging.LogUtils;
import java.util.UUID;

/** Owns battle presentation lifetime. The read-only widget adapter is removed in rebuild stage 4. */
public final class ClientBattleSession {
    private final UUID battle;
    private final ClientBattleConnection connection;
    private final com.ktkps.tobattle.client.table.TableMovement movement;
    private final BattleAnimator animator;
    private final BattlePresentation presentation;
    private final BattleInteraction interaction;
    private BattleLayout layout = new BattleLayout(640, 360);
    public ClientBattleSession(ClientBattleConnection connection, UUID battle, UUID viewer) {
        this.connection = connection; this.battle = battle;
        movement=new com.ktkps.tobattle.client.table.TableMovement(battle,viewer,connection.state(),connection::motion);
        animator = new BattleAnimator(connection.state(),viewer,movement,new CardArrangement(connection.state(),viewer));
        presentation = new BattlePresentation(animator);
        interaction = new BattleInteraction(connection, animator);
    }
    public UUID battle() { return battle; }
    public ClientBattleConnection connection() { return connection; }
    public BattlePresentation presentation() { return presentation; }
    public BattleInteraction interaction() { return interaction; }
    public void resize(BattleLayout layout) { this.layout = layout;interaction.resize(layout);movement.project(layout,connection.state().view()!=null && connection.state().view().reversed()); }
    public void motion(com.ktkps.tobattle.network.SceneProtocol.Update update){movement.receive(update);}
    public void accept(BattleProtocol.Message message) {
        if (message.baseline()) interaction.cancelGesture();
        boolean interrupt = message.facts().stream().anyMatch(change -> change.outcome()!=null
                && java.util.Set.of("SURRENDER","DISCONNECT").contains(change.outcome().reason()));
        if (message.kind() == BattleProtocol.Kind.CLOSED || interrupt || message.snapshot()!=null
                && message.snapshot().stage()==com.ktkps.tobattle.core.Battle.Stage.FAULTED) {
            interaction.cancelGesture();movement.reset();
        }
        movement.publication(message);
        try { animator.accept(message); interaction.displayed(); }
        catch (RuntimeException failure) { recover(failure); }
    }
    private void recover(RuntimeException failure) {
        LogUtils.getLogger().error("Cannot present battle {}; restoring accepted baseline", battle, failure);
        interaction.cancelGesture();movement.reset(); animator.recover(); interaction.displayed();
    }
    public void input(float x, float y) { interaction.update(); interaction.move(x, y); }
    public void advance(int hover) {
        try { animator.frame(layout, hover); interaction.displayed(); animator.collect(interaction.held()); }
        catch (RuntimeException failure) { recover(failure); }
    }
    public void tickWithoutScreen() { interaction.update(); advance(-1); }
    public void close() { interaction.cancelGesture();animator.clear();movement.clear(); }
}
