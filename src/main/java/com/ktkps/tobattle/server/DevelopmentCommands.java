package com.ktkps.tobattle.server;

import com.ktkps.tobattle.content.MinecraftBattleContent;
import com.ktkps.tobattle.content.MinecraftBattleDecks;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.network.BattleProtocol.Action;
import com.ktkps.tobattle.network.BattleProtocol.Ack;
import com.ktkps.tobattle.network.BattleProtocol.Result;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.io.IOException;

/** Operator input adapter. Session state and command dispatch are shared with the network route. */
public final class DevelopmentCommands {
    private DevelopmentCommands() {}
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle").requires(source -> source.hasPermission(2))
                .then(Commands.literal("dev")
                        .then(Commands.literal("validate").executes(DevelopmentCommands::validate))
                        .then(Commands.literal("start").then(Commands.argument("opponent", EntityArgument.player())
                                .executes(context -> start(context, ResourceLocation.fromNamespaceAndPath("tobattle", "development")))
                                .then(Commands.argument("deck", ResourceLocationArgument.id())
                                        .executes(context -> start(context, ResourceLocationArgument.getId(context, "deck"))))))
                        .then(Commands.literal("state").executes(DevelopmentCommands::state))
                        .then(Commands.literal("sacrifice").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .executes(context -> perform(context, Action.SACRIFICE, LongArgumentType.getLong(context, "card"), null))))
                        .then(Commands.literal("play").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .executes(context -> perform(context, Action.PLAY, LongArgumentType.getLong(context, "card"), null))))
                        .then(Commands.literal("end").executes(context -> perform(context, Action.END_TURN, 0, null)))
                        .then(Commands.literal("grab").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .executes(context -> perform(context, Action.GRAB, LongArgumentType.getLong(context, "card"), null))))
                        .then(Commands.literal("release").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .executes(context -> perform(context, Action.RELEASE, LongArgumentType.getLong(context, "card"), null))))
                        .then(Commands.literal("move").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg(-512, 512))
                                        .then(Commands.argument("y", DoubleArgumentType.doubleArg(-512, 512))
                                                .then(Commands.argument("angle", DoubleArgumentType.doubleArg(-360, 360))
                                                        .executes(context -> perform(context, Action.MOVE, LongArgumentType.getLong(context, "card"),
                                                                new BoardGeometry.Pose(DoubleArgumentType.getDouble(context, "x"),
                                                                        DoubleArgumentType.getDouble(context, "y"), DoubleArgumentType.getDouble(context, "angle")))))))))
                        .then(Commands.literal("reset").executes(DevelopmentCommands::reset))));
    }
    private static int start(CommandContext<CommandSourceStack> context, ResourceLocation deckId) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer first = source.getPlayerOrException(), second = EntityArgument.getPlayer(context, "opponent");
        if (BattleSessions.contains(first) || BattleSessions.contains(second)) return fail(source, "Участник уже находится в dev-партии.");
        try {
            BattleContent content = MinecraftBattleContent.load(source.getServer().getResourceManager());
            LuaEffectRuntime runtime = new LuaEffectRuntime(); runtime.validate(content);
            var decks = MinecraftBattleDecks.loadAll(source.getServer().getResourceManager(), content);
            MinecraftBattleDecks.Deck deck = decks.get(deckId);
            if (deck == null) throw new IllegalArgumentException("Missing deck: " + deckId);
            Battle battle = new Battle(content, runtime,
                    new Battle.Participant(first.getUUID(), deck.hero(), deck.cards()),
                    new Battle.Participant(second.getUUID(), deck.hero(), deck.cards()));
            BattleSessions.start(battle, first, second);
            source.sendSuccess(() -> Component.literal("Dev-партия создана. Снимки отправлены обоим игрокам. /tobattle_client state"), false);
            return 1;
        } catch (IOException | RuntimeException failure) { return fail(source, "Не удалось создать партию: " + failure.getMessage()); }
    }
    private static int validate(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        try {
            var content = MinecraftBattleContent.load(source.getServer().getResourceManager());
            new LuaEffectRuntime().validate(content);
            var decks = MinecraftBattleDecks.loadAll(source.getServer().getResourceManager(), content);
            source.sendSuccess(() -> Component.literal("Ресурсы допустимы: cards=" + content.cards().size()
                    + ", programs=" + content.programs().size() + ", decks=" + decks.size()
                    + ". Тела эффектов не исполнялись; это не игровая приёмка."), false);
            return 1;
        } catch (IOException | RuntimeException failure) { return fail(source, "Ошибка ресурсов: " + failure.getMessage()); }
    }
    private static int state(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource(); Battle.View view = BattleSessions.view(source.getPlayerOrException());
        if (view == null) return fail(source, "Dev-партия не создана.");
        source.sendSuccess(() -> Component.literal("ToBattle " + view.id() + " revision=" + view.revision()
                + " turn=" + view.turn() + " stage=" + view.stage() + " active=" + view.activePlayer()
                + " winner=" + view.winner() + " draw=" + view.draw() + " " + view.resources()), false);
        for (Battle.CardView card : view.cards()) {
            if (card.zone() == Battle.Zone.PLAY_AREA || card.zone() == Battle.Zone.HAND && card.visibleDefinition() != null) {
                source.sendSuccess(() -> Component.literal("Карта " + card.id() + " " + card.zone() + ": " + card.visibleDefinition()
                        + " owner=" + card.controller() + " " + card.visibleStats() + " " + card.pose() + " holder=" + card.holder()), false);
            }
        }
        return 1;
    }
    private static int perform(CommandContext<CommandSourceStack> context, Action action, long card, BoardGeometry.Pose pose) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Ack ack = BattleSessions.perform(source.getPlayerOrException(), action, card, pose);
        if (ack.result() != Result.APPLIED) return fail(source, ack.result() + ": " + ack.reason() + " revision=" + ack.revision());
        source.sendSuccess(() -> Component.literal("Выполнено, revision=" + ack.revision() + ". /tobattle_client state — клиентский снимок."), false);
        return 1;
    }
    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        if (!BattleSessions.reset(source.getPlayerOrException())) return fail(source, "Dev-партия не создана.");
        source.sendSuccess(() -> Component.literal("Dev-партия удалена у обоих участников. Это не сдача в игровом бою."), false); return 1;
    }
    private static int fail(CommandSourceStack source, String message) { source.sendFailure(Component.literal(message)); return 0; }
}
