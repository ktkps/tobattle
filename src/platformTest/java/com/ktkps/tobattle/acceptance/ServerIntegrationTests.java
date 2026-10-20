package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.server.BattleSessions;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Real NeoForge server, installed ZIP and BattleSessions; FakePlayers supply connection identities, not rules. */
@GameTestHolder("tobattle_acceptance")
@PrefixGameTestTemplate(false)
public final class ServerIntegrationTests {
    private static BattleContent content(GameTestHelper helper) {
        try { var content=MinecraftBattleContent.load(helper.getLevel().getServer().getResourceManager());new LuaEffectRuntime().validate(content);return content; }
        catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    private static ServerPlayer player(GameTestHelper helper,String name) {
        return FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name));
    }
    private static Battle battle(BattleContent content,ServerPlayer first,ServerPlayer second,String card) {
        var deck=List.of(card,"tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy");
        return new Battle(content,new LuaEffectRuntime(),new Battle.Participant(first.getUUID(),"tobattle_lab:hero",deck),new Battle.Participant(second.getUUID(),"tobattle_lab:hero",deck),12345);
    }
    private static Request request(Battle battle,ServerPlayer player,Action action,long card) {
        return new Request(battle.view(player.getUUID()).id(),UUID.randomUUID(),battle.revision(),action,card,null);
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void installed_resources(GameTestHelper helper) throws Exception {
        var content=content(helper);var decks=MinecraftBattleDecks.loadAll(helper.getLevel().getServer().getResourceManager(),content);
        check(decks.containsKey(net.minecraft.resources.ResourceLocation.parse("tobattle_lab:composition")),"Installed external datapack missing");
        for(var deck:decks.values()) {
            var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(new UUID(1,1),deck.hero(),deck.cards()),new Battle.Participant(new UUID(1,2),deck.hero(),deck.cards()),12345);
            equal(Battle.Stage.ACTIVE,battle.view(new UUID(1,1)).stage());battle.close();
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void sessions_replay_and_ack(GameTestHelper helper) {
        var first=player(helper,"ReplayA");var second=player(helper,"ReplayB");var content=content(helper);var battle=battle(content,first,second,"tobattle:angry_pig");
        BattleSessions.start(battle,first,second);
        try {
            long card=battle.view(first.getUUID()).cards().stream().filter(c->"tobattle:angry_pig".equals(c.visibleDefinition())&&c.zone()==Battle.Zone.HAND).findFirst().orElseThrow().id();
            var play=request(battle,first,Action.PLAY,card);var ack=BattleSessions.submit(first,play);equal(Result.APPLIED,ack.result());equal(1L,battle.revision());
            equal(ack,BattleSessions.submit(first,play));equal(1L,battle.revision());
            var reused=new Request(play.battle(),play.request(),0,Action.END_TURN,0,null);
            equal("request_id_reused",BattleSessions.submit(first,reused).reason());equal(1L,battle.revision());
            equal("stale_command",BattleSessions.submit(first,new Request(play.battle(),UUID.randomUUID(),0,Action.END_TURN,0,null)).reason());
            equal(Result.APPLIED,BattleSessions.submit(second,request(battle,second,Action.SURRENDER,0)).result());
            equal(Result.APPLIED,BattleSessions.submit(first,request(battle,first,Action.ACKNOWLEDGE_RESULT,0)).result());
            equal(false,BattleSessions.contains(first));equal(true,BattleSessions.contains(second));
            equal(Result.APPLIED,BattleSessions.submit(second,request(battle,second,Action.ACKNOWLEDGE_RESULT,0)).result());equal(false,BattleSessions.contains(second));
            var next=battle(content,first,second,"tobattle:angry_pig");BattleSessions.start(next,first,second);
            equal("wrong_battle",BattleSessions.submit(first,play).reason());equal(0L,next.revision());
        } finally {if(BattleSessions.contains(first))BattleSessions.reset(first);else if(BattleSessions.contains(second))BattleSessions.reset(second);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void sessions_disconnect(GameTestHelper helper) {
        var first=player(helper,"LogoutA");var second=player(helper,"LogoutB");var battle=battle(content(helper),first,second,"tobattle:angry_pig");BattleSessions.start(battle,first,second);
        try {
            BattleSessions.loggedOut(new PlayerEvent.PlayerLoggedOutEvent(first));
            equal(false,BattleSessions.contains(first));equal(first.getUUID().equals(battle.view(second.getUUID()).winner()),false);equal(second.getUUID(),battle.view(second.getUUID()).winner());
            equal(Result.APPLIED,BattleSessions.submit(second,request(battle,second,Action.ACKNOWLEDGE_RESULT,0)).result());equal(false,BattleSessions.contains(second));
        } finally {if(BattleSessions.contains(second))BattleSessions.reset(second);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void sessions_choice_timer(GameTestHelper helper) {
        var first=player(helper,"TimerA");var second=player(helper,"TimerB");
        var content=BattleFixture.withScript(content(helper),"test:server_wait","return function(c) return api.perform('choose',{options={c.hero},timeout_ticks=2},function(r) assert(r.status=='expired'); return api.finish() end) end");
        var battle=battle(content,first,second,"test:server_wait");BattleSessions.start(battle,first,second);
        long card=battle.view(first.getUUID()).cards().stream().filter(c->"test:server_wait".equals(c.visibleDefinition())&&c.zone()==Battle.Zone.HAND).findFirst().orElseThrow().id();
        equal(Result.APPLIED,BattleSessions.submit(first,request(battle,first,Action.PLAY,card)).result());equal(Battle.Stage.WAITING,battle.view(first.getUUID()).stage());
        var token=battle.pending().token();
        helper.runAfterDelay(6,()-> {
            try {equal(Battle.Stage.ACTIVE,battle.view(first.getUUID()).stage());equal(null,battle.pending());
                equal(Result.REFUSED,BattleSessions.submit(first,new Request(battle.view(first.getUUID()).id(),UUID.randomUUID(),battle.revision(),Action.CHOOSE,0,null,token,List.of(0),false)).result());
            } finally {BattleSessions.reset(first);}
            helper.succeed();
        });
    }
}
