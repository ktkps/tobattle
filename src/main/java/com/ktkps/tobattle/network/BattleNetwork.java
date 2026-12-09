package com.ktkps.tobattle.network;

import com.ktkps.tobattle.server.BattleSessions;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

import java.util.Objects;
import java.util.function.Consumer;

/** Common registration contains no client class references; the physical client installs its receiver at construction. */
public final class BattleNetwork {
    private static Consumer<BattlePayloads.Part> clientReceiver;
    private static Consumer<SceneProtocol.Update> motionReceiver;
    private static Consumer<SceneProtocol.Targets> targetReceiver;
    public static void installTargetReceiver(Consumer<SceneProtocol.Targets> receiver){if(targetReceiver!=null)throw new IllegalStateException("Target receiver already installed");targetReceiver=Objects.requireNonNull(receiver);}
    public static void installMotionReceiver(Consumer<SceneProtocol.Update> receiver) {
        if (motionReceiver != null) throw new IllegalStateException("Motion receiver already installed");
        motionReceiver = Objects.requireNonNull(receiver);
    }
    private BattleNetwork() {}
    public static void installClientReceiver(Consumer<BattlePayloads.Part> receiver) {
        if (clientReceiver != null) throw new IllegalStateException("Client receiver already installed");
        clientReceiver = Objects.requireNonNull(receiver);
    }
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("56").executesOn(HandlerThread.MAIN);
        registrar.playToServer(BattlePayloads.Command.TYPE, BattlePayloads.Command.CODEC, (payload, context) -> {
            if (!(context.player() instanceof ServerPlayer player)) throw new IllegalStateException("Expected server player");
            BattleSessions.submit(player, payload.value());
        });
        registrar.playToServer(BattlePayloads.MotionCommand.TYPE, BattlePayloads.MotionCommand.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) BattleSessions.motion(player, payload.value());
        });
        registrar.playToClient(BattlePayloads.TargetUpdate.TYPE,BattlePayloads.TargetUpdate.CODEC,(payload,context)->{if(targetReceiver!=null)targetReceiver.accept(payload.value());});
        registrar.playToClient(BattlePayloads.MotionUpdate.TYPE, BattlePayloads.MotionUpdate.CODEC, (payload, context) -> {
            if (motionReceiver != null) motionReceiver.accept(payload.value());
        });
        registrar.playToClient(BattlePayloads.Part.TYPE, BattlePayloads.Part.CODEC, (payload, context) -> {
            if (clientReceiver == null) throw new IllegalStateException("Missing physical client receiver");
            clientReceiver.accept(payload);
        });
    }
}
