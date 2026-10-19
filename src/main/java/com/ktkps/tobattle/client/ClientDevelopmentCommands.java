package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol.Action;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Temporary client input adapter. No game mutations or optimistic resource changes happen here. */
public final class ClientDevelopmentCommands {
    private ClientDevelopmentCommands() {}
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle_client")
                .then(Commands.literal("open").executes(context -> { ToBattleClient.openTable(); return 1; }))
                .then(Commands.literal("state").executes(context -> state(context.getSource())))
                .then(Commands.literal("sync").executes(context -> run(context.getSource(), () -> connection().synchronize())))
                .then(Commands.literal("retry").executes(context -> run(context.getSource(), () -> connection().retry())))
                .then(Commands.literal("play").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.PLAY, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("sacrifice").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.SACRIFICE, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("end").executes(context -> run(context.getSource(), () -> connection().send(Action.END_TURN, 0, null))))
                .then(Commands.literal("grab").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.GRAB, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("release").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.RELEASE, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("move").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .then(Commands.argument("x", DoubleArgumentType.doubleArg(-512, 512))
                                .then(Commands.argument("y", DoubleArgumentType.doubleArg(-512, 512))
                                        .then(Commands.argument("angle", DoubleArgumentType.doubleArg(-360, 360))
                                                .executes(context -> run(context.getSource(), () -> connection().send(Action.MOVE,
                                                        LongArgumentType.getLong(context, "card"), new BoardGeometry.Pose(DoubleArgumentType.getDouble(context, "x"),
                                                                DoubleArgumentType.getDouble(context, "y"), DoubleArgumentType.getDouble(context, "angle")))))))))));
    }
    private static ClientBattleConnection connection() { return ToBattleClient.CONNECTION; }
    private static int run(CommandSourceStack source, Runnable action) {
        try {
            action.run(); source.sendSuccess(() -> Component.literal("Запрос отправлен. /tobattle_client state — подтверждённое состояние."), false); return 1;
        } catch (RuntimeException failure) { source.sendFailure(Component.literal(failure.getMessage())); return 0; }
    }
    private static int state(CommandSourceStack source) {
        ClientBattleState model = connection().state(); Battle.View view = model.view();
        source.sendSuccess(() -> Component.literal("ToBattle client: available=" + model.available() + " ack=" + model.lastAck()), false);
        if (view == null) return 0;
        source.sendSuccess(() -> Component.literal("battle=" + view.id() + " revision=" + view.revision() + " turn=" + view.turn()
                + " stage=" + view.stage() + " active=" + view.activePlayer() + " " + view.resources()), false);
        for (ClientBattleState.CardObject object : model.cards().values()) {
            Battle.CardView card = object.confirmed();
            if (card == null) continue;
            if (card.visibleDefinition() != null) source.sendSuccess(() -> Component.literal("Карта " + card.id() + " " + card.zone()
                    + " " + card.visibleDefinition() + " " + card.visibleStats() + " " + card.pose() + " holder=" + card.holder()), false);
        }
        return 1;
    }
}
