package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.client.render.CardFoilRenderer;
import com.ktkps.tobattle.client.render.LiveCardArtRenderer;
import com.ktkps.tobattle.network.BattleProtocol.Action;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Temporary client input adapter. No game mutations or optimistic resource changes happen here. */
public final class ClientDevelopmentCommands {
    private ClientDevelopmentCommands() {}
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle_client")
                .then(Commands.literal("state").executes(context -> state(context.getSource())))
                .then(Commands.literal("sync").executes(context -> run(context.getSource(), () -> connection().synchronize())))
                .then(Commands.literal("retry").executes(context -> run(context.getSource(), () -> connection().retry())))
                .then(Commands.literal("prismatic")
                        .executes(context -> prismatic(context.getSource(),!CardFoilRenderer.prismaticPreview()))
                        .then(Commands.argument("enabled",BoolArgumentType.bool())
                                .executes(context -> prismatic(context.getSource(),BoolArgumentType.getBool(context,"enabled")))))
                .then(Commands.literal("living_art")
                        .executes(context -> livingArt(context.getSource(),!LiveCardArtRenderer.enabled()))
                        .then(Commands.argument("enabled",BoolArgumentType.bool())
                                .executes(context -> livingArt(context.getSource(),BoolArgumentType.getBool(context,"enabled")))))
                .then(Commands.literal("play").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.PLAY, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("sacrifice").then(Commands.argument("card", LongArgumentType.longArg(1))
                        .executes(context -> run(context.getSource(), () -> connection().send(Action.SACRIFICE, LongArgumentType.getLong(context, "card"), null)))))
                .then(Commands.literal("end").executes(context -> run(context.getSource(), () -> connection().send(Action.END_TURN, 0, null)))));
    }
    private static ClientBattleConnection connection() { return ToBattleClient.CONNECTION; }
    private static int prismatic(CommandSourceStack source,boolean enabled){
        CardFoilRenderer.setPrismaticPreview(enabled);
        source.sendSuccess(() -> Component.literal(enabled
                ?"Призматический предпросмотр включён. /tobattle_client prismatic false — оформление экземпляров."
                :"Призматический предпросмотр выключен. Восстановлено оформление экземпляров."),false);
        return 1;
    }
    private static int livingArt(CommandSourceStack source,boolean enabled){
        try{
            LiveCardArtRenderer.setEnabled(enabled);
            source.sendSuccess(()->Component.literal(enabled
                    ?"Живой арт включён: фон течёт, портреты анимированы. /tobattle_client living_art false — оформление экземпляров."
                    :"Живой арт выключен. Активно выбранное оформление карт."),false);
            return 1;
        }catch(IllegalStateException failure){source.sendFailure(Component.literal(failure.getMessage()));return 0;}
    }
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
                    + " " + card.visibleDefinition() + " " + card.visibleStats() + " " + card.pose()), false);
        }
        return 1;
    }
}
