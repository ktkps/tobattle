package com.ktkps.tobattle.client;

import com.ktkps.tobattle.client.table.BattleInteraction;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.ktkps.tobattle.client.table.BattlePresentation;
import com.ktkps.tobattle.network.BattleProtocol;
import com.mojang.logging.LogUtils;
import java.util.UUID;

/** Battle lifetime independent of Screen. The stage-1 visual bridge is removed in rebuild stages 3/4. */
public final class ClientBattleSession {
    private final UUID battle;
    private final ClientBattleConnection connection;
    private final com.ktkps.tobattle.client.table.TableMovement movement;
    private final BattlePresentation presentation;
    private final BattleInteraction interaction;
    private BattleLayout layout = new BattleLayout(640, 360);
    public ClientBattleSession(ClientBattleConnection connection, UUID battle, UUID viewer) {
        this.connection = connection; this.battle = battle;
        movement=new com.ktkps.tobattle.client.table.TableMovement(battle,viewer,connection.state(),connection::motion);
        presentation = new BattlePresentation(connection.state(), viewer,movement);
        interaction = new BattleInteraction(connection, presentation);
    }
    public UUID battle() { return battle; }
    public ClientBattleConnection connection() { return connection; }
    public BattlePresentation presentation() { return presentation; }
    public BattleInteraction interaction() { return interaction; }
    public void resize(BattleLayout layout) { this.layout = layout;interaction.resize(layout);movement.project(layout,connection.state().view()!=null && connection.state().view().reversed()); }
    public void motion(com.ktkps.tobattle.network.SceneProtocol.Update update){movement.receive(update);}
    public void accept(BattleProtocol.Message message) {
        if (message.baseline()) interaction.cancelGesture();
        if (message.kind() == BattleProtocol.Kind.CLOSED || message.snapshot()!=null
                && (message.snapshot().stage()==com.ktkps.tobattle.core.Battle.Stage.FINISHED
                || message.snapshot().stage()==com.ktkps.tobattle.core.Battle.Stage.FAULTED)) {
            interaction.cancelGesture();movement.reset();
        }
        movement.publication(message);
        try { presentation.accept(message); }
        catch (RuntimeException failure) { recover(failure); }
    }
    private void recover(RuntimeException failure) {
        LogUtils.getLogger().error("Cannot present battle {}; restoring accepted baseline", battle, failure);
        interaction.cancelGesture();movement.reset(); presentation.recover();
    }
    public void input(float x, float y) { interaction.update(); interaction.move(x, y); }
    public void advance(int hover) {
        try { presentation.update(layout, hover, interaction.held()); presentation.collect(interaction.held()); }
        catch (RuntimeException failure) { recover(failure); }
    }
    public void tickWithoutScreen() { interaction.update(); advance(-1); }
    public void close() { interaction.cancelGesture();presentation.clear();movement.clear(); }
}
