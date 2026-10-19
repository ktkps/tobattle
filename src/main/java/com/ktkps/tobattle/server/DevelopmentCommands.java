package com.ktkps.tobattle.server;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.ktkps.tobattle.content.MinecraftBattleContent;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleContent;
import com.ktkps.tobattle.core.BoardGeometry;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Temporary operator interface. It sends the same core commands a future network adapter will send. */
public final class DevelopmentCommands {
    private static final Map<MinecraftServer, Map<UUID, Battle>> SERVERS = new WeakHashMap<>();
    private DevelopmentCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("tobattle").requires(source -> source.hasPermission(2))
                .then(Commands.literal("dev")
                        .then(Commands.literal("start").then(Commands.argument("opponent", EntityArgument.player()).executes(DevelopmentCommands::start)))
                        .then(Commands.literal("state").executes(DevelopmentCommands::state))
                        .then(Commands.literal("sacrifice").then(Commands.argument("card", LongArgumentType.longArg(1)).executes(DevelopmentCommands::sacrifice)))
                        .then(Commands.literal("play").then(Commands.argument("card", LongArgumentType.longArg(1)).executes(DevelopmentCommands::play)))
                        .then(Commands.literal("end").executes(DevelopmentCommands::end))
                        .then(Commands.literal("move").then(Commands.argument("card", LongArgumentType.longArg(1))
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg(-512, 512))
                                        .then(Commands.argument("y", DoubleArgumentType.doubleArg(-512, 512))
                                                .then(Commands.argument("angle", DoubleArgumentType.doubleArg(-360, 360)).executes(DevelopmentCommands::move))))))
                        .then(Commands.literal("reset").executes(DevelopmentCommands::reset))));
    }

    public static void stopped(ServerStoppedEvent event) { SERVERS.remove(event.getServer()); }

    private static Map<UUID, Battle> battles(CommandSourceStack source) {
        return SERVERS.computeIfAbsent(source.getServer(), server -> new HashMap<>());
    }

    private static int start(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer first = source.getPlayerOrException();
        ServerPlayer second = EntityArgument.getPlayer(context, "opponent");
        Map<UUID, Battle> sessions = battles(source);
        if (sessions.containsKey(first.getUUID()) || sessions.containsKey(second.getUUID())) return fail(source, "Участник уже находится в dev-партии.");
        try {
            BattleContent content = MinecraftBattleContent.load(source.getServer().getResourceManager());
            LuaEffectRuntime runtime = new LuaEffectRuntime();
            content.programs().values().forEach(runtime::validate);
            List<String> deck = List.of("tobattle:basic_energy", "tobattle:angry_pig", "tobattle:basic_energy",
                    "tobattle:angry_pig", "tobattle:basic_energy", "tobattle:angry_pig",
                    "tobattle:basic_energy", "tobattle:angry_pig", "tobattle:basic_energy", "tobattle:angry_pig");
            Battle battle = new Battle(content, runtime,
                    new Battle.Participant(first.getUUID(), "tobattle:standard_hero", deck),
                    new Battle.Participant(second.getUUID(), "tobattle:standard_hero", deck));
            sessions.put(first.getUUID(), battle); sessions.put(second.getUUID(), battle);
            source.sendSuccess(() -> Component.literal("ToBattle: dev-партия создана. /tobattle dev state — рука и ресурсы."), false);
            return 1;
        } catch (IOException | RuntimeException failure) {
            return fail(source, "Не удалось создать партию: " + failure.getMessage());
        }
    }

    private static int state(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        UUID actor = source.getPlayerOrException().getUUID();
        Battle battle = battles(source).get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        Battle.View view = battle.view(actor);
        source.sendSuccess(() -> Component.literal("ToBattle " + view.id() + " revision=" + view.revision()
                + " turn=" + view.turn() + " stage=" + view.stage() + " active=" + view.activePlayer()
                + " winner=" + view.winner() + " draw=" + view.draw() + " " + view.resources()), false);
        for (Battle.CardView card : view.cards()) {
            if (card.controller().equals(actor) && card.zone() == Battle.Zone.HAND) {
                source.sendSuccess(() -> Component.literal("Карта " + card.id() + ": " + card.visibleDefinition()), false);
            } else if (card.zone() == Battle.Zone.PLAY_AREA) {
                source.sendSuccess(() -> Component.literal("Стол " + card.id() + ": " + card.visibleDefinition()
                        + " owner=" + card.controller() + " " + card.visibleStats() + " " + card.pose()), false);
            }
        }
        return 1;
    }

    private static int sacrifice(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        UUID actor = source.getPlayerOrException().getUUID();
        Battle battle = battles(source).get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        Battle.Transition result = battle.sacrifice(actor, LongArgumentType.getLong(context, "card"), battle.view(actor).revision());
        return report(source, result);
    }

    private static int play(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource(); UUID actor = source.getPlayerOrException().getUUID();
        Battle battle = battles(source).get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        return report(source, battle.play(actor, LongArgumentType.getLong(context, "card"), battle.view(actor).revision()));
    }

    private static int end(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource(); UUID actor = source.getPlayerOrException().getUUID();
        Battle battle = battles(source).get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        return report(source, battle.endTurn(actor, battle.view(actor).revision()));
    }

    private static int move(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource(); UUID actor = source.getPlayerOrException().getUUID();
        Battle battle = battles(source).get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        BoardGeometry.Pose pose = new BoardGeometry.Pose(DoubleArgumentType.getDouble(context, "x"),
                DoubleArgumentType.getDouble(context, "y"), DoubleArgumentType.getDouble(context, "angle"));
        return report(source, battle.move(actor, LongArgumentType.getLong(context, "card"), pose, battle.view(actor).revision()));
    }

    private static int report(CommandSourceStack source, Battle.Transition result) {
        if (result.status() != Battle.Status.APPLIED) return fail(source, result.status() + ": " + result.reason() + " revision=" + result.revision());
        source.sendSuccess(() -> Component.literal("Выполнено, revision=" + result.revision()
                + ", событий=" + result.events().size() + ". /tobattle dev state — состояние."), false);
        // Detailed events are server-internal and may contain information unsuitable for participants.
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        UUID actor = source.getPlayerOrException().getUUID();
        Map<UUID, Battle> sessions = battles(source);
        Battle battle = sessions.get(actor);
        if (battle == null) return fail(source, "Dev-партия не создана.");
        sessions.values().removeIf(candidate -> candidate == battle);
        source.sendSuccess(() -> Component.literal("Dev-партия удалена. Это команда разработки, не сдача в игровом бою."), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }
}
