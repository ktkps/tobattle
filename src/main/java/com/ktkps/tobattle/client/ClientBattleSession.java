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
    private final BattlePresentation presentation;
    private final BattleInteraction interaction;
    private BattleLayout layout = new BattleLayout(640, 360);
    public ClientBattleSession(ClientBattleConnection connection, UUID battle, UUID viewer) {
        this.connection = connection; this.battle = battle;
        presentation = new BattlePresentation(connection.state(), viewer);
        interaction = new BattleInteraction(connection, presentation);
    }
    public UUID battle() { return battle; }
    public ClientBattleConnection connection() { return connection; }
    public BattlePresentation presentation() { return presentation; }
    public BattleInteraction interaction() { return interaction; }
    public void resize(BattleLayout layout) { this.layout = layout; }
    public void accept(BattleProtocol.Message message) {
        if (message.baseline() || message.kind() == BattleProtocol.Kind.CLOSED
                || message.snapshot() != null && (message.snapshot().stage() == com.ktkps.tobattle.core.Battle.Stage.FINISHED
                    || message.snapshot().stage() == com.ktkps.tobattle.core.Battle.Stage.FAULTED)) interaction.cancelGesture();
        try { presentation.accept(message); }
        catch (RuntimeException failure) { recover(failure); }
    }
    private void recover(RuntimeException failure) {
        LogUtils.getLogger().error("Cannot present battle {}; restoring accepted baseline", battle, failure);
        interaction.cancelGesture(); presentation.recover();
    }
    public void input(float x, float y) { interaction.update(); interaction.move(x, y); }
    public void advance(int hover) {
        try { presentation.update(layout, hover, interaction.held()); presentation.collect(interaction.held()); }
        catch (RuntimeException failure) { recover(failure); }
    }
    public void tickWithoutScreen() { interaction.update(); advance(-1); }
    public void close() { interaction.cancelGesture(); presentation.clear(); }
}
