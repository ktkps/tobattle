package com.ktkps.tobattle.server.ai;

import com.ktkps.tobattle.ai.MobBattleAi;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.network.SceneProtocol;
import com.ktkps.tobattle.server.BattleSessions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import java.util.*;

/** Minecraft lifecycle adapter; collection and world battle outcomes are not AI responsibilities. */
public final class MobBattleAgents {
    private static final Map<MinecraftServer,Map<UUID,MobBattleAi>> AGENTS=new IdentityHashMap<>();
    private MobBattleAgents(){}
    public static void attach(Mob mob,UUID battle,long tick){
        var agent=new MobBattleAi(mob.getUUID(),battle,new MobBattleAi.Host(){
            public Battle.View view(){return mob.isRemoved()?null:BattleSessions.view(mob);}
            public Battle.AvailableActions availableActions(){return BattleSessions.availableActions(mob);}
            public Battle.BotAdvice botAdvice(){return BattleSessions.botAdvice(mob);}
            public com.ktkps.tobattle.core.BattleTactics.Position tacticalPosition(){return BattleSessions.tacticalPosition(mob);}
            public com.ktkps.tobattle.core.BattleTactics.Deployment tacticalDeployment(long card){return BattleSessions.tacticalDeployment(mob,card);}
            public long presentationReadyTick(){return BattleSessions.presentationReadyTick(mob);}
            public Ack submit(Request request){return BattleSessions.submit(mob,request);}
            public void motion(SceneProtocol.Command command){BattleSessions.motion(mob,command);}
            public SceneProtocol.Lease lease(long card,UUID gesture){return BattleSessions.lease(mob,card,gesture);}
        },MobBattleCharacter.style(mob));
        AGENTS.computeIfAbsent(mob.getServer(),ignored->new HashMap<>()).put(mob.getUUID(),agent);
        agent.tick(tick);
    }
    public static void tick(ServerTickEvent.Post event){advance(event.getServer(),event.getServer().getTickCount());}
    public static void advance(MinecraftServer server,long tick){var agents=AGENTS.get(server);if(agents!=null)agents.values().removeIf(agent->!agent.tick(tick));}
    public static void stopped(ServerStoppedEvent event){AGENTS.remove(event.getServer());}
}
