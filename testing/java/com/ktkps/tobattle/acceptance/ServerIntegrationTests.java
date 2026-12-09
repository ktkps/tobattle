package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.content.*;
import com.ktkps.tobattle.booster.BoosterCarriers;
import com.ktkps.tobattle.booster.BoosterItems;
import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.network.BattleProtocol.*;
import com.ktkps.tobattle.server.BattleSessions;
import com.ktkps.tobattle.server.CollectionPersistence;
import com.ktkps.tobattle.server.WorldBattleResults;
import com.ktkps.tobattle.server.WorldBoosterRewards;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Real NeoForge server, installed ZIP and BattleSessions; FakePlayers supply connection identities, not rules. */
@GameTestHolder("tobattle_acceptance")
@PrefixGameTestTemplate(false)
public final class ServerIntegrationTests {
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void surrender_peaceful_hit_and_pvp_have_no_booster_reward(GameTestHelper helper) throws Exception {
        var level=helper.getLevel();var server=level.getServer();var victim=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"PeacefulLoser"),net.minecraft.server.level.ClientInformation.createDefault());victim.connection=testConnection(server,victim);equipPlayerDeck(helper,victim);
        var spawnProtection=ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");spawnProtection.setAccessible(true);spawnProtection.setInt(victim,0);victim.setHealth(20);
        var cow=net.minecraft.world.entity.EntityType.COW.create(level);cow.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);level.addFreshEntity(cow);var previous=equipWorldMob(helper,cow);
        try{
            check(com.ktkps.tobattle.server.WorldBattles.intercept(victim,cow),"Peaceful battle did not start");BattleSessions.perform(victim,Action.SURRENDER,0,null);BattleSessions.perform(victim,Action.ACKNOWLEDGE_RESULT,0,null);equal(19f,victim.getHealth());check(!BattleSessions.contains(victim),"Peaceful strike started another match");
        }finally{if(BattleSessions.contains(victim))BattleSessions.reset(victim);cow.discard();com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(server).commit("minecraft:cow",previous);}
        var winner=new ServerPlayer(server,level,new GameProfile(UUID.randomUUID(),"StrikePvpWinner"),net.minecraft.server.level.ClientInformation.createDefault());winner.connection=testConnection(server,winner);equipPlayerDeck(helper,winner);winner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));victim.setHealth(20);boolean pvp=server.isPvpAllowed();server.setPvpAllowed(true);
        try{
            check(com.ktkps.tobattle.server.WorldBattles.intercept(victim,winner),"PvP did not start");BattleSessions.perform(victim,Action.SURRENDER,0,null);var results=com.ktkps.tobattle.server.WorldBattleResults.get(server);equal("",results.get(victim.getUUID()).booster());equal("",results.get(winner.getUUID()).booster());
            BattleSessions.perform(victim,Action.ACKNOWLEDGE_RESULT,0,null);check(victim.getHealth()<20,"PvP surrender dealt no damage");float after=victim.getHealth();com.ktkps.tobattle.server.WorldBattles.advance(server,System.currentTimeMillis()+61000);equal(after,victim.getHealth());check(!BattleSessions.contains(victim)&&!BattleSessions.contains(winner),"PvP strike reopened the match");
        }finally{if(BattleSessions.contains(victim))BattleSessions.reset(victim);server.setPvpAllowed(pvp);winner.discard();victim.discard();}helper.succeed();
    }

    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_territory_clock_is_lazy_and_nonaccumulating(GameTestHelper helper){
        long seed=com.ktkps.tobattle.booster.BoosterTerritories.seed(123,"minecraft:overworld",17);long previous=-1;
        for(int i=0;i<1000;i++){long due=com.ktkps.tobattle.booster.BoosterTerritories.deadline(seed,i);if(previous>=0)check(due-previous>=24000&&due-previous<=72000,"Deadline outside 20–60 minute range");equal((long)i-1,com.ktkps.tobattle.booster.BoosterTerritories.availableSlot(seed,due-1));equal((long)i,com.ktkps.tobattle.booster.BoosterTerritories.availableSlot(seed,due));previous=due;}
        var phases=new HashSet<Long>();for(int i=0;i<1000;i++)phases.add(com.ktkps.tobattle.booster.BoosterTerritories.deadline(com.ktkps.tobattle.booster.BoosterTerritories.seed(123,"minecraft:overworld",i),0));check(phases.size()>950,"Territories synchronize their deadlines");
        var data=new com.ktkps.tobattle.server.WorldBoosterRewards.Data();long now=com.ktkps.tobattle.booster.BoosterTerritories.deadline(seed,1000000);check(data.claim(17,seed,now),"No right after a long unloaded interval");for(int i=0;i<100000;i++)check(!data.claim(17,seed,now),"Spawn volume manufactured more rights");
        var restored=com.ktkps.tobattle.server.WorldBoosterRewards.Data.load(data.save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess()),helper.getLevel().registryAccess());check(!restored.claim(17,seed,now),"Reload refunded a consumed right");check(restored.claim(17,seed,com.ktkps.tobattle.booster.BoosterTerritories.deadline(seed,1000001)),"Local right did not recover without travel");helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_carriers_obey_origin_and_keep_despawn_behavior(GameTestHelper helper){
        var level=helper.getLevel();long now=100_000_000;
        for(var origin:List.of(net.minecraft.world.entity.MobSpawnType.SPAWNER,net.minecraft.world.entity.MobSpawnType.TRIAL_SPAWNER,net.minecraft.world.entity.MobSpawnType.BREEDING,net.minecraft.world.entity.MobSpawnType.SPAWN_EGG,net.minecraft.world.entity.MobSpawnType.COMMAND,net.minecraft.world.entity.MobSpawnType.CONVERSION)){
            check(!com.ktkps.tobattle.server.WorldBoosterRewards.eligible(origin,false)&&!com.ktkps.tobattle.server.WorldBoosterRewards.eligible(origin,true),"Excluded origin allowed rewards: "+origin);
            var excluded=net.minecraft.world.entity.EntityType.COW.create(level);com.ktkps.tobattle.server.WorldBoosterRewards.assign(excluded,level,origin,now);check(!excluded.hasData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER),"Excluded mob received booster");
        }
        var cow=net.minecraft.world.entity.EntityType.COW.create(level);cow.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);boolean persistent=cow.isPersistenceRequired();com.ktkps.tobattle.server.WorldBoosterRewards.assign(cow,level,net.minecraft.world.entity.MobSpawnType.NATURAL,now);
        equal("tobattle:standard",cow.getData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER));equal(persistent,cow.isPersistenceRequired());check(!cow.isNoAi(),"Carrier changes vanilla AI");
        var saved=cow.saveWithoutId(new net.minecraft.nbt.CompoundTag());var loaded=net.minecraft.world.entity.EntityType.COW.create(level);loaded.load(saved);equal("tobattle:standard",loaded.getData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER));com.ktkps.tobattle.server.WorldBoosterRewards.joined(new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(loaded,level,true));
        var next=net.minecraft.world.entity.EntityType.COW.create(level);next.moveTo(cow.position());com.ktkps.tobattle.server.WorldBoosterRewards.assign(next,level,net.minecraft.world.entity.MobSpawnType.NATURAL,now);check(!next.hasData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER),"Another spawn reused consumed right");
        cow.discard();var third=net.minecraft.world.entity.EntityType.COW.create(level);third.moveTo(next.position());com.ktkps.tobattle.server.WorldBoosterRewards.assign(third,level,net.minecraft.world.entity.MobSpawnType.NATURAL,now);check(!third.hasData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER),"Despawn refunded right");
        var spawnerBoss=net.minecraft.world.entity.EntityType.WITHER.create(level);com.ktkps.tobattle.server.WorldBoosterRewards.position(new net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck(spawnerBoss,level,net.minecraft.world.entity.MobSpawnType.SPAWNER,null));com.ktkps.tobattle.server.WorldBoosterRewards.joined(new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(spawnerBoss,level,false));check(!spawnerBoss.hasData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER),"Spawner boss bypassed provenance without finalizeSpawn");
        var boss=net.minecraft.world.entity.EntityType.WITHER.create(level);com.ktkps.tobattle.server.WorldBoosterRewards.assign(boss,level,null,now);equal("tobattle:boss",boss.getData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER));helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void marked_mob_victory_drops_once_and_ordinary_victory_does_not(GameTestHelper helper){
        var player=player(helper,"CarrierWinner");equipPlayerDeck(helper,player);var level=helper.getLevel();
        for(boolean marked:List.of(true,false)){
            var cow=net.minecraft.world.entity.EntityType.COW.create(level);cow.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);level.addFreshEntity(cow);var previous=equipWorldMob(helper,cow);
            if(marked)cow.setData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER,"tobattle:standard");
            try{
                check(com.ktkps.tobattle.server.WorldBattles.intercept(cow,player),"No card battle");BattleSessions.disconnected(cow);
                var results=com.ktkps.tobattle.server.WorldBattleResults.get(level.getServer());var pending=results.get(cow.getUUID());equal(marked?"tobattle:standard":"",pending.booster());
                var loaded=com.ktkps.tobattle.server.WorldBattleResults.load(results.save(new net.minecraft.nbt.CompoundTag(),level.registryAccess()),level.registryAccess());equal(pending,loaded.get(cow.getUUID()));
                equal(Result.APPLIED,BattleSessions.perform(player,Action.ACKNOWLEDGE_RESULT,0,null).result());
                var drops=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,cow.getBoundingBox().inflate(3)).stream().filter(e->e.getItem().is(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get())).toList();equal(marked?1:0,drops.size());
                com.ktkps.tobattle.server.WorldBattles.advance(level.getServer(),pending.due()+1);equal((long)drops.size(),level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,cow.getBoundingBox().inflate(3)).stream().filter(e->e.getItem().is(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get())).count());drops.forEach(net.minecraft.world.entity.Entity::discard);
            }finally{if(BattleSessions.contains(player))BattleSessions.reset(player);cow.discard();com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(level.getServer()).commit("minecraft:cow",previous);}
        }helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void dragon_card_battle_drops_boss_booster_where_it_dies(GameTestHelper helper){
        var level=helper.getLevel();
        var player=player(helper,"DragonWinner");
        equipPlayerDeck(helper,player);
        var dragon=EntityType.ENDER_DRAGON.create(level);
        dragon.moveTo(helper.absolutePos(new BlockPos(1,2,1)),0,0);
        var previous=equipWorldMob(helper,dragon);
        try {
            WorldBoosterRewards.joined(new EntityJoinLevelEvent(dragon,level,true));
            equal("tobattle:boss",dragon.getData(BoosterCarriers.BOOSTER));
            check(level.addFreshEntity(dragon),"Dragon did not spawn");
            dragon.getPhaseManager().setPhase(EnderDragonPhase.HOLDING_PATTERN);
            var attack=new AttackEntityEvent(player,dragon.head);
            NeoForge.EVENT_BUS.post(attack);
            check(attack.isCanceled()&&BattleSessions.contains(dragon),"Dragon head did not start a card battle");

            var arrow=EntityType.ARROW.create(level);
            arrow.setOwner(player);
            var impact=new ProjectileImpactEvent(arrow,new EntityHitResult(dragon.head));
            NeoForge.EVENT_BUS.post(impact);
            check(impact.isCanceled(),"Projectile reached the dragon during the card battle");

            BattleSessions.disconnected(dragon);
            var results=WorldBattleResults.get(level.getServer());
            var queued=results.get(dragon.getUUID());
            equal("tobattle:boss",queued.booster());
            // Simulate a lethal card result while preserving the reward chosen by the battle.
            results.put(dragon.getUUID(),new WorldBattleResults.Pending(queued.battle(),0,queued.opponent(),
                    queued.surrender(),queued.due(),queued.opponentPlayer(),queued.opponentName(),
                    queued.opponentType(),queued.opponentDisplayName(),queued.booster(),queued.strikeDamage()));
            equal(Result.APPLIED,BattleSessions.perform(player,Action.ACKNOWLEDGE_RESULT,0,null).result());
            equal(EnderDragonPhase.DYING,dragon.getPhaseManager().getCurrentPhase().getPhase());
            check(level.getEntitiesOfClass(ItemEntity.class,dragon.getBoundingBox().inflate(2),
                    item->item.getItem().is(BoosterItems.BOOSTER.get())).isEmpty(),"Booster dropped before dragon finished dying");

            // Advance vanilla to the end of the death animation at a different location.
            dragon.moveTo(helper.absolutePos(new BlockPos(1,8,1)),0,0);
            dragon.setHealth(0);
            dragon.dragonDeathTime=199;
            dragon.tick();
            check(dragon.isRemoved(),"Dragon did not complete vanilla death");
            var drops=level.getEntitiesOfClass(ItemEntity.class,dragon.getBoundingBox().inflate(2),
                    item->item.getItem().is(BoosterItems.BOOSTER.get()));
            equal(1,drops.size());
            check(drops.getFirst().position().distanceToSqr(dragon.position())<1,"Booster spawned away from the dragon's death position");
            equal("tobattle:boss",drops.getFirst().getItem().get(BoosterItems.DEFINITION));
            drops.forEach(ItemEntity::discard);
        } finally {
            if(BattleSessions.contains(player))BattleSessions.reset(player);
            dragon.discard();
            CollectionPersistence.MobCollectionsData.get(level.getServer()).commit("minecraft:ender_dragon",previous);
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void surrender_strike_reaches_from_distance_without_reopening_battle(GameTestHelper helper) throws Exception {
        var level=helper.getLevel();var player=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"StrikeVictim"),net.minecraft.server.level.ClientInformation.createDefault());player.connection=testConnection(level.getServer(),player);var spawnProtection=ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");spawnProtection.setAccessible(true);spawnProtection.setInt(player,0);equipPlayerDeck(helper,player);player.setHealth(20);
        var skeleton=net.minecraft.world.entity.EntityType.SKELETON.create(level);skeleton.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);level.addFreshEntity(skeleton);var previous=equipWorldMob(helper,skeleton);
        try{
            check(com.ktkps.tobattle.server.WorldBattles.intercept(player,skeleton),"No ranged battle");equal(Result.APPLIED,BattleSessions.perform(player,Action.SURRENDER,0,null).result());var pending=com.ktkps.tobattle.server.WorldBattleResults.get(level.getServer()).get(player.getUUID());skeleton.setPos(player.position().add(80,0,0));
            equal(Result.APPLIED,BattleSessions.perform(player,Action.ACKNOWLEDGE_RESULT,0,null).result());check(player.getHealth()<20,"Ranged strike missed at distance");float health=player.getHealth();check(!BattleSessions.contains(player),"Strike opened a new battle");com.ktkps.tobattle.server.WorldBattles.advance(level.getServer(),pending.due()+1);equal(health,player.getHealth());
            check(level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,skeleton.getBoundingBox().inflate(3)).isEmpty(),"A real damaging projectile was spawned");
        }finally{if(BattleSessions.contains(player))BattleSessions.reset(player);skeleton.discard();com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(level.getServer()).commit("minecraft:skeleton",previous);player.discard();}helper.succeed();
    }

    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=100)
    public static void statistics_observes_commits_and_finishes_once(GameTestHelper helper){
        var server=helper.getLevel().getServer();var content=com.ktkps.tobattle.server.ServerContent.current(server).collection();var deck=content.decks().values().iterator().next();
        var first=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());var second=net.minecraft.world.entity.EntityType.SKELETON.create(helper.getLevel());
        String simple=content.battle().cards().values().stream().filter(d->d.type()==CardDefinition.Type.CREATURE&&d.cost()==0&&d.programs().isEmpty()&&d.listeners().isEmpty()).map(CardDefinition::id).findFirst().orElseThrow();
        var simpleDeck=Collections.nCopies(19,simple);
        var battle=new Battle(content.battle(),new LuaEffectRuntime(),new Battle.Participant(first.getUUID(),deck.hero(),simpleDeck),new Battle.Participant(second.getUUID(),deck.hero(),deck.drawCards()),11);
        com.ktkps.tobattle.server.BattleAnalytics.start(server,battle,first,second);
        var opening=battle.expireOpening();com.ktkps.tobattle.server.BattleAnalytics.committed(server,battle,opening.events());
        long playable=battle.availableActions(first.getUUID()).plays().getFirst();var play=battle.play(first.getUUID(),playable,battle.view(first.getUUID()).revision(),new BoardGeometry.Pose(0,0,0));equal(Battle.Status.APPLIED,play.status());
        com.ktkps.tobattle.server.BattleAnalytics.committed(server,battle,play.events());
        var transition=battle.surrender(first.getUUID(),battle.view(first.getUUID()).revision());equal(Battle.Status.APPLIED,transition.status());
        com.ktkps.tobattle.server.BattleAnalytics.committed(server,battle,transition.events());com.ktkps.tobattle.server.BattleAnalytics.committed(server,battle,transition.events());
        var records=com.ktkps.tobattle.server.BattleAnalytics.Data.get(server).records().stream().filter(r->r.id().equals(battle.audit().id())).toList();equal(1,records.size());var record=records.getFirst();equal("COMPLETE",record.status());equal(second.getUUID(),record.winner());check(record.sides().stream().allMatch(side->!side.opening().isEmpty()),"Kept opening hand was not observed");
        check(record.sides().stream().filter(side->side.actor().equals(first.getUUID())).findFirst().orElseThrow().played().contains(simple),"Accepted play was not captured");
        com.ktkps.tobattle.server.BattleAnalytics.abort(server,battle);equal(record,com.ktkps.tobattle.server.BattleAnalytics.Data.get(server).records().stream().filter(r->r.id().equals(record.id())).findFirst().orElseThrow());
        var saved=com.ktkps.tobattle.server.BattleAnalytics.Data.get(server).save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess());
        var restored=com.ktkps.tobattle.server.BattleAnalytics.Data.load(saved,helper.getLevel().registryAccess());equal(record,restored.records().stream().filter(r->r.id().equals(record.id())).findFirst().orElseThrow());
        battle.close();helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=100)
    public static void mob_session_bookkeeping_released_on_close(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();
        var content=com.ktkps.tobattle.server.ServerContent.current(server).collection();
        var deck=content.decks().values().iterator().next();
        var first=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        var second=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        var battle=new Battle(content.battle(),new LuaEffectRuntime(),
                new Battle.Participant(first.getUUID(),deck.hero(),deck.drawCards()),
                new Battle.Participant(second.getUUID(),deck.hero(),deck.drawCards()),1);
        var lookup=BattleSessions.class.getDeclaredMethod("store",net.minecraft.server.MinecraftServer.class);
        lookup.setAccessible(true);var store=lookup.invoke(null,server);
        try {
            BattleSessions.start(battle,first,second,null);
            var view=battle.view(first.getUUID());
            BattleSessions.submit(first,new Request(view.id(),UUID.randomUUID(),view.revision(),Action.END_TURN,0,null));
            var rateField=store.getClass().getDeclaredField("rates");rateField.setAccessible(true);
            check(((Map<?,?>)rateField.get(store)).containsKey(first.getUUID()),"No rate entry created");
        } finally { BattleSessions.closeWorld(server,first.getUUID()); }
        for(var name:List.of("members","rates","sequences")) {
            var field=store.getClass().getDeclaredField(name);field.setAccessible(true);
            var entries=(Map<?,?>)field.get(store);
            check(!entries.containsKey(first.getUUID())&&!entries.containsKey(second.getUUID()),"Mob bookkeeping retained: "+name);
        }
        helper.succeed();
    }    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=100)
    public static void participant_attribute_snapshot_uses_registry_and_effective_values(GameTestHelper helper) {
        var entity=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        check(entity!=null,"Zombie creation failed");
        var speed=entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        speed.setBaseValue(0.375);
        speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                net.minecraft.resources.ResourceLocation.parse("test:snapshot_bonus"),0.125,
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        var snapshot=com.ktkps.tobattle.server.WorldBattles.snapshotAttributes(entity);
        equal(0.5,snapshot.get("minecraft:generic.movement_speed"));
        net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.holders().forEach(attribute -> {
            var id=attribute.key().location().toString();
            equal(entity.getAttributes().hasAttribute(attribute),snapshot.containsKey(id));
            if(snapshot.containsKey(id))equal(entity.getAttributeValue(attribute),snapshot.get(id));
        });
        speed.setBaseValue(0.75);
        equal(0.5,snapshot.get("minecraft:generic.movement_speed"));
        equal(0.875,com.ktkps.tobattle.server.WorldBattles.snapshotAttributes(entity).get("minecraft:generic.movement_speed"));
        try {snapshot.put("test:injected",1.0);throw new AssertionError("Mutable attribute snapshot");}
        catch(UnsupportedOperationException expected){}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",batch="content_start",timeoutTicks=100)
    public static void prepared_content_survives_new_world_resource_manager(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();
        var expected=com.ktkps.tobattle.server.ServerContent.current(server);
        var original=server.getServerResources();
        // Mirrors WorldOpenFlows.createLevelFromExistingSettings: new pack manager,
        // same already-loaded ReloadableServerResources, without another reload.
        try(var reopened=new net.minecraft.server.packs.resources.MultiPackResourceManager(net.minecraft.server.packs.PackType.SERVER_DATA,List.of())){
            var holder=net.minecraft.server.MinecraftServer.class.getDeclaredField("resources");holder.setAccessible(true);
            try{
                holder.set(server,new net.minecraft.server.MinecraftServer.ReloadableResources(reopened,original.managers()));
                helper.assertTrue(server.getResourceManager()!=original.resourceManager(),"Resource manager was not recreated");
                for(int attempt=0;attempt<2;attempt++){
                    com.ktkps.tobattle.server.ServerContent.starting(new net.neoforged.neoforge.event.server.ServerAboutToStartEvent(server));
                    helper.assertTrue(expected==com.ktkps.tobattle.server.ServerContent.current(server),"Prepared generation was lost or reread from the empty manager");
                }
            }finally{holder.set(server,original);}
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void protected_targets_are_cleared_before_ai_without_world_scan(GameTestHelper helper){
        var player=player(helper,"TargetCleanup");var previousPlayer=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        var cow=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());helper.getLevel().addFreshEntity(cow);
        var previousMob=equipWorldMob(helper,cow);
        var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());zombie.setTarget(player);
        var piglin=net.minecraft.world.entity.EntityType.PIGLIN.create(helper.getLevel());
        var memory=net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET;
        piglin.getBrain().setMemory(memory,player);
        check(piglin.getBrain().hasMemoryValue(memory),"Fixture brain has no attack memory");
        try{
            equipPlayerDeck(helper,player);
            check(com.ktkps.tobattle.server.WorldBattles.intercept(cow,player),"Battle did not start");
            equal(player,zombie.getTarget()); // No eager global scan: stale targets are removed before this mob's AI.
            com.ktkps.tobattle.server.WorldBattles.beforeTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Pre(zombie));
            com.ktkps.tobattle.server.WorldBattles.beforeTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Pre(piglin));
            equal(null,zombie.getTarget());check(!piglin.getBrain().hasMemoryValue(memory),"Brain retained protected target");
            zombie.setTarget(player);equal(null,zombie.getTarget());
            zombie.setTarget(cow);equal(null,zombie.getTarget());
            check(!player.hurt(player.damageSources().mobAttack(zombie),1),"Damage bypassed battle protection before mob tick");
            BattleSessions.reset(player);
            piglin.getBrain().setMemory(memory,player);
            com.ktkps.tobattle.server.WorldBattles.beforeTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Pre(piglin));
            check(!piglin.getBrain().hasMemoryValue(memory),"Brain retained player during grace period");
            long expires=helper.getLevel().getServer().getTickCount()+100L;
            check(!com.ktkps.tobattle.server.WorldBattles.hiddenFromMobs(player,expires),"Grace failed to expire");
        }finally{
            if(BattleSessions.contains(player))BattleSessions.reset(player);
            cow.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,previousPlayer);
            com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer()).commit("minecraft:cow",previousMob);
        }
        helper.succeed();
    }

    @GameTest(template="empty",templateNamespace="tobattle_acceptance",batch="performance",timeoutTicks=200)
    public static void battle_start_performance(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();var content=com.ktkps.tobattle.server.ServerContent.current(server).collection().battle();
        var definitions=new LinkedHashMap<>(content.cards());var template=content.card("tobattle:angry_pig");
        while(definitions.size()<2000){String id="benchmark:card_"+definitions.size();definitions.put(id,new CardDefinition(id,template.type(),template.cost(),template.attack(),template.maxHealth(),template.durability(),template.departure(),template.tags(),template.name(),template.description(),template.programs(),template.listeners(),template.data(),template.properties(),template.concealed(),template.cleanup(),template.continuousAccess(),template.collectible()));}
        long preparation=System.nanoTime();var large=new BattleContent(definitions,content.programs());new LuaEffectRuntime().validate(large);preparation=System.nanoTime()-preparation;
        var report=new LinkedHashMap<String,Object>();report.put("catalog_cards",content.cards().size());report.put("expanded_catalog_cards",large.cards().size());report.put("expanded_preparation_ms",preparation/1_000_000.0);
        report.put("kernel_start_baseline",measureKernelStarts(content));report.put("kernel_start_2000_cards",measureKernelStarts(large));
        var player=player(helper,"StartBenchmark");var old=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        var opponent=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());opponent.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);helper.getLevel().addFreshEntity(opponent);var previousMob=equipWorldMob(helper,opponent);
        var bystanders=new ArrayList<net.minecraft.world.entity.Mob>();
        try{
            equipPlayerDeck(helper,player);
            report.put("loaded_mobs_baseline",loadedMobs(server));report.put("world_start_baseline",measureWorldStarts(player,opponent));
            for(int i=0;i<1500;i++){var mob=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());mob.setNoAi(true);mob.setNoGravity(true);mob.setPos(opponent.position());check(helper.getLevel().addFreshEntity(mob),"Cannot load benchmark mob");bystanders.add(mob);}
            report.put("loaded_mobs_crowded",loadedMobs(server));
            check(((Long)report.get("loaded_mobs_crowded"))>=((Long)report.get("loaded_mobs_baseline"))+1500,"Benchmark mobs were not loaded");
            report.put("world_start_1500_extra_mobs",measureWorldStarts(player,opponent));
        }finally{
            if(BattleSessions.contains(player))BattleSessions.reset(player);
            bystanders.forEach(net.minecraft.world.entity.Entity::discard);opponent.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);
            com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(server).commit("minecraft:cow",previousMob);
        }
        var path=java.nio.file.Path.of(System.getProperty("tobattle.acceptance.report")).getParent().resolve("battle-start-performance.json");
        java.nio.file.Files.createDirectories(path.getParent());java.nio.file.Files.writeString(path,new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report));
        helper.succeed();
    }
    private static long loadedMobs(net.minecraft.server.MinecraftServer server){long count=0;for(var level:server.getAllLevels())for(var entity:level.getAllEntities())if(entity instanceof net.minecraft.world.entity.Mob)count++;return count;}
    private static Map<String,Object> measureKernelStarts(BattleContent content){
        var deck=Collections.nCopies(20,"tobattle:basic_energy");
        var first=new Battle.Participant(new UUID(0,71),content.startingHeroes().getFirst(),deck);var second=new Battle.Participant(new UUID(0,72),content.startingHeroes().getFirst(),deck);
        var samples=new ArrayList<Long>();long initial=0;
        for(int i=0;i<19;i++){long begin=System.nanoTime();var battle=new Battle(content,new LuaEffectRuntime(),first,second,12345);long elapsed=System.nanoTime()-begin;battle.close();if(i==0)initial=elapsed;if(i>=4)samples.add(elapsed);}
        return timing(initial,samples);
    }
    private static Map<String,Object> measureWorldStarts(ServerPlayer player,net.minecraft.world.entity.Mob opponent){
        var samples=new ArrayList<Long>();long initial=0;
        for(int i=0;i<19;i++){
            long begin=System.nanoTime();boolean started=com.ktkps.tobattle.server.WorldBattles.intercept(opponent,player);long elapsed=System.nanoTime()-begin;
            check(started,"Measured battle did not start");BattleSessions.reset(player);if(i==0)initial=elapsed;if(i>=4)samples.add(elapsed);
        }
        return timing(initial,samples);
    }
    private static Map<String,Object> timing(long initial,List<Long> samples){
        samples.sort(Long::compare);return Map.of("first_sample_ms",initial/1_000_000.0,"samples",samples.size(),"median_ms",samples.get(samples.size()/2)/1_000_000.0,"p95_ms",samples.get((int)Math.ceil(samples.size()*.95)-1)/1_000_000.0);
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",batch="reload",timeoutTicks=12000)
    public static void reload_publishes_new_snapshot_and_pins_existing_battle(GameTestHelper helper) {
        var server=helper.getLevel().getServer();
        var before=com.ktkps.tobattle.server.ServerContent.current(server);
        var deck=before.collection().decks().values().iterator().next();
        var pinned=new Battle(before.collection().battle(),new LuaEffectRuntime(),new Battle.Participant(new UUID(0,101),deck.hero(),deck.drawCards()),new Battle.Participant(new UUID(0,102),deck.hero(),deck.drawCards()),1);
        long revision=pinned.revision();
        var boosterPlayer=player(helper,"ReloadBooster");
        boosterPlayer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get()));
        var opening=com.ktkps.tobattle.server.BoosterOpenings.prepare(boosterPlayer,net.minecraft.world.InteractionHand.MAIN_HAND);
        check(opening!=null,"No booster before reload");
        var reloaded=server.reloadResources(server.getPackRepository().getSelectedIds());
        var accepted=new java.util.concurrent.atomic.AtomicReference<com.ktkps.tobattle.content.ContentCatalog>();
        var rejected=new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<Void>>();
        helper.succeedWhen(()->{
            helper.assertTrue(reloaded.isDone(),"Reload still running");
            helper.assertTrue(!reloaded.isCompletedExceptionally(),"Reload failed");
            helper.assertTrue(before!=com.ktkps.tobattle.server.ServerContent.current(server),"No new content generation published");
            helper.assertTrue(pinned.revision()==revision,"Reload mutated an existing battle");
            if(rejected.get()==null){
                var stale=com.ktkps.tobattle.server.BoosterOpenings.open(boosterPlayer,opening.token());
                equal("content",stale.error());equal(null,stale.receipt());
                equal(1,boosterPlayer.getMainHandItem().getCount());
                var fresh=com.ktkps.tobattle.server.BoosterOpenings.prepare(boosterPlayer,net.minecraft.world.InteractionHand.MAIN_HAND);
                check(fresh!=null&&!fresh.token().equals(opening.token()),"Reload did not renew booster session");
                check(com.ktkps.tobattle.server.BoosterOpenings.open(boosterPlayer,fresh.token()).receipt()!=null,"Fresh booster refused");
                verifyWorldStartAfterReload(helper,"AfterGoodReload");
                accepted.set(com.ktkps.tobattle.server.ServerContent.current(server));
                ServerAcceptanceMod.FAIL_NEXT_RELOAD.set(true);
                rejected.set(server.reloadResources(server.getPackRepository().getSelectedIds()));
            }
            helper.assertTrue(rejected.get().isDone(),"Waiting for failed reload");
            helper.assertTrue(rejected.get().isCompletedExceptionally(),"Invalid reload unexpectedly succeeded");
            helper.assertTrue(accepted.get()==com.ktkps.tobattle.server.ServerContent.current(server),"Failed reload replaced active content");
            verifyWorldStartAfterReload(helper,"AfterBadReload");
            pinned.close();
        });
    }
    private static void verifyWorldStartAfterReload(GameTestHelper helper,String name){
        var player=player(helper,name);var old=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        var mob=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());helper.getLevel().addFreshEntity(mob);var previous=equipWorldMob(helper,mob);
        try{
            equipPlayerDeck(helper,player);
            check(com.ktkps.tobattle.server.WorldBattles.intercept(mob,player),"Cannot start battle "+name);
        }finally{
            if(BattleSessions.contains(player))BattleSessions.reset(player);mob.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);
            com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer()).commit("minecraft:cow",previous);
        }
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=12000)
    public static void verification_chat_commands(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();
        var source=server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        var dispatcher=server.getCommands().getDispatcher();
        equal(1,dispatcher.execute("tobattle test server",source));
        boolean refused=false;
        try{dispatcher.execute("tobattle test bots 1",source.withPermission(0));}
        catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){refused=true;}
        check(refused,"Non-admin could start verification");
        var directory=server.getServerDirectory().resolve("logs/tobattle-tests");
        var previous=new java.util.HashSet<java.nio.file.Path>();
        if(java.nio.file.Files.isDirectory(directory))try(var files=java.nio.file.Files.list(directory)){files.forEach(previous::add);}
        equal(1,dispatcher.execute("tobattle test bots 1 42",source));
        equal(0,dispatcher.execute("tobattle test bots 1 42",source));
        helper.succeedWhen(()->{
            helper.assertTrue(java.nio.file.Files.isDirectory(directory),"Report directory not created");
            try(var files=java.nio.file.Files.list(directory)){
                var found=files.filter(f->!previous.contains(f)&&f.toString().endsWith(".txt")).findFirst();
                helper.assertTrue(found.isPresent(),"Report not opened yet");
                var report=found.orElseThrow();
                String text=java.nio.file.Files.readString(report);
                helper.assertTrue(!text.contains("FAILED"),text);
                helper.assertTrue(text.contains("Result[seed=42"),"Background game still running");
                helper.assertTrue(java.nio.file.Files.isRegularFile(report.resolveSibling(report.getFileName()+".content.json")),"No archived content");
            }catch(java.io.IOException e){throw new IllegalStateException(e);}
        });
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_exit_hides_player_for_five_seconds(GameTestHelper helper){
        var server=helper.getLevel().getServer();
        for(String exit:List.of("confirm","timeout","abort")){
            var player=player(helper,"Grace"+exit);var old=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
            var mob=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());mob.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);helper.getLevel().addFreshEntity(mob);
            var previous=equipWorldMob(helper,mob);
            try{
                equipPlayerDeck(helper,player);
                check(com.ktkps.tobattle.server.WorldBattles.intercept(mob,player),"Battle did not start");
                if(exit.equals("abort"))BattleSessions.reset(player);
                else{
                    BattleSessions.perform(player,Action.SURRENDER,0,null);
                    check(com.ktkps.tobattle.server.WorldBattles.isolated(player),"Player released before result screen");
                    if(exit.equals("confirm"))equal(Result.APPLIED,BattleSessions.perform(player,Action.ACKNOWLEDGE_RESULT,0,null).result());
                    else com.ktkps.tobattle.server.WorldBattles.advance(server,com.ktkps.tobattle.server.WorldBattleResults.get(server).get(player.getUUID()).due()+1);
                }
                check(!com.ktkps.tobattle.server.WorldBattles.isolated(player),"Grace retained battle isolation");
                long tick=server.getTickCount();
                check(com.ktkps.tobattle.server.WorldBattles.hiddenFromMobs(player,tick),"No mob grace on "+exit);
                check(com.ktkps.tobattle.server.WorldBattles.hiddenFromMobs(player,tick+99),"Grace ended early on "+exit);
                check(!com.ktkps.tobattle.server.WorldBattles.hiddenFromMobs(player,tick+100),"Grace did not expire on "+exit);
                var hostile=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());hostile.setTarget(player);equal(null,hostile.getTarget());
                var perception=new net.neoforged.neoforge.event.entity.living.LivingEvent.LivingVisibilityEvent(player,hostile,1);
                com.ktkps.tobattle.server.WorldBattles.visibility(perception);equal(0.0,perception.getVisibilityModifier());
                var heal=new net.neoforged.neoforge.event.entity.living.LivingHealEvent(player,1);com.ktkps.tobattle.server.WorldBattles.heal(heal);check(!heal.isCanceled(),"Grace blocked healing");
            }finally{
                if(BattleSessions.contains(player))BattleSessions.reset(player);mob.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);
                com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(server).commit("minecraft:cow",previous);
            }
        }
        helper.succeed();
    }
    /** Real player lifecycle with no client transport: custom-payload checks require a negotiated channel. */
    private static net.minecraft.server.network.ServerGamePacketListenerImpl testConnection(net.minecraft.server.MinecraftServer server,ServerPlayer player){
        return new net.minecraft.server.network.ServerGamePacketListenerImpl(server,new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),player,net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(),false)){
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener listener){}
        };
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_large_receipt_nbt_roundtrip(GameTestHelper helper){
        try{
            var definition=content(helper).cards().values().stream().findFirst().orElseThrow();
            var cards=new ArrayList<com.ktkps.tobattle.booster.BoosterOpening.Card>();
            var face=new Battle.Face("Persistence","я😀".repeat(700),0);
            for(int i=0;i<50;i++)cards.add(new com.ktkps.tobattle.booster.BoosterOpening.Card(new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),definition.id()),face,Battle.Stats.printed(definition)));
            var pile=new com.ktkps.tobattle.collection.CardCollection.Pile(UUID.randomUUID(),cards.stream().map(com.ktkps.tobattle.booster.BoosterOpening.Card::copy).toList(),"Saved",new BoardGeometry.Pose(0,0,0));
            var receipt=new com.ktkps.tobattle.booster.BoosterOpening.Receipt(UUID.randomUUID(),"test:large",false,Map.of("en_us","Saved"),cards,List.of(pile));
            var ledger=com.ktkps.tobattle.booster.BoosterOpening.Ledger.EMPTY.add(receipt);
            var encoded=(net.minecraft.nbt.CompoundTag)com.ktkps.tobattle.server.BoosterOpenings.LEDGER_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,ledger).getOrThrow();
            check(encoded.getList("parts",net.minecraft.nbt.Tag.TAG_STRING).size()>1,"Long receipt was not fragmented");
            var bytes=new java.io.ByteArrayOutputStream();net.minecraft.nbt.NbtIo.writeCompressed(encoded,bytes);
            var decoded=net.minecraft.nbt.NbtIo.readCompressed(new java.io.ByteArrayInputStream(bytes.toByteArray()),net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            equal(ledger,com.ktkps.tobattle.server.BoosterOpenings.LEDGER_CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,decoded).getOrThrow());
            helper.succeed();
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_opening_transaction_and_retry(GameTestHelper helper){
        var player=player(helper,"BoosterTransaction");
        var old=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);var oldLedger=player.getData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get());var oldItem=player.getMainHandItem();
        try{
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,new com.ktkps.tobattle.collection.CardCollection.Snapshot(0,List.of(),null));
            player.setData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get(),com.ktkps.tobattle.booster.BoosterOpening.Ledger.EMPTY);
            var item=new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get());player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item);
            var start=com.ktkps.tobattle.server.BoosterOpenings.prepare(player,net.minecraft.world.InteractionHand.MAIN_HAND);check(start!=null,"No opening session");
            equal(1,item.getCount());equal(0,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles().size());
            var rejected=com.ktkps.tobattle.server.BoosterOpenings.open(player,UUID.randomUUID());equal(null,rejected.receipt());equal(1,item.getCount());
            var opened=com.ktkps.tobattle.server.BoosterOpenings.open(player,start.token());check(opened.receipt()!=null,"Opening refused: "+opened.error());equal(5,opened.receipt().cards().size());check(player.getMainHandItem().isEmpty(),"Booster not consumed");
            var collection=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);equal(0,collection.piles().size());
            equal(List.of(start.token()),player.getData(com.ktkps.tobattle.server.BoosterOpenings.PENDING.get()));
            equal(opened,com.ktkps.tobattle.server.BoosterOpenings.open(player,start.token()));equal(collection,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
            var saved=player.saveWithoutId(new net.minecraft.nbt.CompoundTag());var restored=player(helper,"BoosterRestore");restored.load(saved);
            equal(opened,com.ktkps.tobattle.server.BoosterOpenings.open(restored,start.token()));equal(collection,restored.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
            com.ktkps.tobattle.server.BoosterOpenings.finish(restored,start.token());
            equal(List.of(),restored.getData(com.ktkps.tobattle.server.BoosterOpenings.PENDING.get()));
            equal(quantities(opened.receipt().cards().stream().map(c->c.copy()).toList()),inventoryQuantities(restored.getInventory().items));
            var inventory=new net.minecraft.nbt.ListTag();restored.getInventory().save(inventory);
            com.ktkps.tobattle.server.BoosterOpenings.finish(restored,start.token());var retried=new net.minecraft.nbt.ListTag();restored.getInventory().save(retried);equal(inventory,retried);
        }finally{player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);player.setData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get(),oldLedger);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,oldItem);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_opening_requires_original_item_and_delivers_deck(GameTestHelper helper){
        var player=player(helper,"BoosterDeck");var old=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);var oldLedger=player.getData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get());var oldItem=player.getMainHandItem();
        try{
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,new com.ktkps.tobattle.collection.CardCollection.Snapshot(0,List.of(),null));
            var original=new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get());original.set(com.ktkps.tobattle.booster.BoosterItems.DEFINITION.get(),"tobattle:starter_deck");player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,original);
            var session=com.ktkps.tobattle.server.BoosterOpenings.prepare(player,net.minecraft.world.InteractionHand.MAIN_HAND);
            var replacement=new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get());player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,replacement);
            equal("item",com.ktkps.tobattle.server.BoosterOpenings.open(player,session.token()).error());equal(1,replacement.getCount());
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,original);
            var opened=com.ktkps.tobattle.server.BoosterOpenings.open(player,session.token());check(opened.receipt()!=null,"Deck opening refused");check(opened.receipt().deck(),"Deck treated as random cards");
            var catalog=com.ktkps.tobattle.content.MinecraftBoosters.load(helper.getLevel().getServer().getResourceManager());
            var deck=catalog.decks().get(catalog.definitions().get("tobattle:starter_deck").deck());
            equal(deck.cards(),opened.receipt().cards().stream().map(c->c.copy().definition()).toList());
            equal(0,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles().size());
            com.ktkps.tobattle.server.BoosterOpenings.finish(player,session.token());
            var physical=player.getInventory().items.stream().filter(CardItems::deck).map(CardItems::pile).filter(java.util.Objects::nonNull).toList();
            equal(1,physical.size());equal(deck.cards().size(),physical.getFirst().cards().size());check(!physical.getFirst().name().isBlank(),"Deck name lost");
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        finally{player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);player.setData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get(),oldLedger);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,oldItem);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_full_inventory_drops_once(GameTestHelper helper){
        var player=player(helper,"BoosterOverflow");
        var item=new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get());player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item);
        var start=com.ktkps.tobattle.server.BoosterOpenings.prepare(player,net.minecraft.world.InteractionHand.MAIN_HAND);check(start!=null,"Cannot prepare overflow pack");
        var result=com.ktkps.tobattle.server.BoosterOpenings.open(player,start.token());check(result.receipt()!=null,"Cannot open overflow pack");
        for(int i=0;i<player.getInventory().items.size();i++)player.getInventory().items.set(i,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE,64));
        var existing=helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,player.getBoundingBox().inflate(5)).stream().map(net.minecraft.world.entity.Entity::getUUID).collect(java.util.stream.Collectors.toSet());
        var expected=quantities(result.receipt().cards().stream().map(c->c.copy()).toList());
        com.ktkps.tobattle.server.BoosterOpenings.finish(player,start.token());com.ktkps.tobattle.server.BoosterOpenings.finish(player,start.token());
        var drops=helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,player.getBoundingBox().inflate(5));
        var cards=drops.stream().filter(e->!existing.contains(e.getUUID())).filter(e->CardItems.card(e.getItem())||CardItems.deck(e.getItem())).toList();
        equal(expected,inventoryQuantities(cards.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem).toList()));
        cards.forEach(net.minecraft.world.entity.Entity::discard);equal(List.of(),player.getData(com.ktkps.tobattle.server.BoosterOpenings.PENDING.get()));
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void held_card_use_does_not_deposit_or_consume(GameTestHelper helper){
        var player=player(helper,"HeldCardInspector");
        var copy=new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig");
        var pile=new com.ktkps.tobattle.collection.CardCollection.Pile(UUID.randomUUID(),List.of(copy),"",new BoardGeometry.Pose(0,0,0));
        var stack=com.ktkps.tobattle.collection.CollectionItems.stack(pile,com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
        var before=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        stack.getItem().use(player.level(),player,net.minecraft.world.InteractionHand.MAIN_HAND);
        equal(before,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
        equal(copy.definition(),CardItems.face(player.getMainHandItem()).definition());
        equal(1,player.getMainHandItem().getCount());helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void booster_definitions_and_item_components(GameTestHelper helper){
        try{
            var catalog=com.ktkps.tobattle.content.MinecraftBoosters.load(helper.getLevel().getServer().getResourceManager());
            check(catalog.definitions().containsKey("tobattle:standard"),"Standard booster missing");
            check(catalog.definitions().get("tobattle:starter_deck").deck()!=null,"Deck booster missing");
            var stack=new net.minecraft.world.item.ItemStack(com.ktkps.tobattle.booster.BoosterItems.BOOSTER.get());
            equal(1,stack.getMaxStackSize());equal("tobattle:standard",com.ktkps.tobattle.booster.BoosterItems.definition(stack));
            stack.set(com.ktkps.tobattle.booster.BoosterItems.DEFINITION.get(),"tobattle:starter_deck");
            var ops=helper.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            var encoded=net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops,stack).getOrThrow();
            var restored=net.minecraft.world.item.ItemStack.CODEC.parse(ops,encoded).getOrThrow();
            equal("tobattle:starter_deck",com.ktkps.tobattle.booster.BoosterItems.definition(restored));
            helper.succeed();
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void collection_command_permissions(GameTestHelper helper) {
        var source = player(helper, "CollectionPermissions").createCommandSourceStack().withPermission(0);
        var root = helper.getLevel().getServer().getCommands().getDispatcher().getRoot().getChild("tobattle");
        check(root.canUse(source), "Normal players cannot reach collection command");
        equal(null,root.getChild("collection"));
        check(!root.getChild("dev").canUse(source), "Developer commands became public");
        check(!root.getChild("admincollection").canUse(source),"Administrative collection became public");
        check(!root.getChild("grantcard").canUse(source), "Card issuance became public"); helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void collection_registered_components_and_attachment(GameTestHelper helper) {
        var first = player(helper, "CollectionSave"); var copy = new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(), "tobattle:angry_pig");
        var pile = new com.ktkps.tobattle.collection.CardCollection.Pile(UUID.randomUUID(), List.of(copy), "Карта", new BoardGeometry.Pose(12, -8, 30));
        var snapshot = new com.ktkps.tobattle.collection.CardCollection.Snapshot(7, List.of(pile), null);
        first.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER, snapshot);
        var playerTag = first.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var restored = player(helper, "CollectionLoad"); restored.load(playerTag);
        equal(snapshot, restored.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
        var stack = com.ktkps.tobattle.collection.CollectionItems.stack(pile,com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules());
        var ops = first.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var tag = net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
        var restoredStack = net.minecraft.world.item.ItemStack.CODEC.parse(ops, tag).getOrThrow();
        equal(stack.get(CollectionItems.CONTENTS.get()), restoredStack.get(CollectionItems.CONTENTS.get()));
        equal(4, restoredStack.getMaxStackSize()); helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void collection_species_workspaces_savedata(GameTestHelper helper) {
        var rules = com.ktkps.tobattle.content.CollectionContent.of(content(helper)).rules();
        var cards = List.of("tobattle:angry_pig", "tobattle:archer", "tobattle:basic_energy", "tobattle:double_blade", "tobattle:force_attack")
                .stream().flatMap(id -> java.util.stream.IntStream.range(0,4).mapToObj(i -> new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(), id))).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        cards.add(new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),"tobattle:standard_hero"));
        UUID id = UUID.randomUUID(); var pile = new com.ktkps.tobattle.collection.CardCollection.Pile(id, cards, "Общая", new BoardGeometry.Pose(0,0,0));
        var table = new com.ktkps.tobattle.collection.CardCollection(rules); table.insert(pile);
        table.activate(id);
        var workspace=new com.ktkps.tobattle.collection.MobCollection(table.snapshot());
        var data=new com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData();data.commit("minecraft:zombie",workspace);
        var stored=data.save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess());
        var restored=com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.load(stored,helper.getLevel().registryAccess());
        equal(workspace,restored.workspace("minecraft:zombie"));equal(com.ktkps.tobattle.collection.MobCollection.EMPTY,restored.workspace("minecraft:skeleton"));
        restored.commit("minecraft:skeleton",com.ktkps.tobattle.collection.MobCollection.EMPTY);
        equal(workspace,restored.workspace("minecraft:zombie"));
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void collection_admin_authoring_and_export(GameTestHelper helper) throws Exception {
        var player=new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(),new GameProfile(UUID.randomUUID(),"CollectionAuthor")) {
            @Override public boolean hasPermissions(int level){return true;}
        };
        var field=com.ktkps.tobattle.server.CollectionService.class.getDeclaredField("EDITORS");field.setAccessible(true);
        var editors=(com.ktkps.tobattle.server.CollectionEditors)field.get(null);
        var data=com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer());
        String entity="minecraft:zombie";var previous=data.workspace(entity);
        data.commit(entity,com.ktkps.tobattle.collection.MobCollection.EMPTY);
        try {
            com.ktkps.tobattle.server.CollectionService.openAdmin(player,net.minecraft.world.entity.EntityType.ZOMBIE);
            var session=editors.get(player.getUUID());check(session!=null,"Admin editor did not open");
            String deckId=session.content().decks().keySet().stream().sorted().filter(id->session.content().rules().validate(session.content().decks().get(id).cards()).valid()).findFirst().orElseThrow();
            var definition=session.content().decks().get(deckId);
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.CREATE_DECK,null,null,deckId);
            var workspace=data.workspace(entity);equal(1,workspace.table().piles().size());var deck=workspace.table().piles().getFirst();
            equal(definition.cards(),deck.cards().stream().map(com.ktkps.tobattle.collection.CardCollection.Copy::definition).toList());equal(definition.hero(),session.content().rules().startingHero(deck.cards().stream().map(com.ktkps.tobattle.collection.CardCollection.Copy::definition).toList()));
            var copy=deck.cards().getFirst();
            collectionCommand(player,session,workspace.table(),com.ktkps.tobattle.network.CollectionProtocol.Action.SET_FINISH,deck.id(),copy.id(),"");
            var holo=data.workspace(entity).table().piles().getFirst().cards().getFirst();equal(copy.id(),holo.id());
            check(com.ktkps.tobattle.core.CardFinish.fromId(holo.finish()).holographic(),"Admin did not assign holographic finish");
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.SET_FINISH,deck.id(),copy.id(),"");
            equal(copy,data.workspace(entity).table().piles().getFirst().cards().getFirst());
            for(int slot=0;slot<player.getInventory().items.size();slot++)player.getInventory().setItem(slot,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT,64));
            var full=data.workspace(entity);
            collectionCommand(player,session,full.table(),com.ktkps.tobattle.network.CollectionProtocol.Action.EXPORT,deck.id(),copy.id(),"");equal(full,data.workspace(entity));
            player.getInventory().setItem(0,net.minecraft.world.item.ItemStack.EMPTY);
            collectionCommand(player,session,full.table(),com.ktkps.tobattle.network.CollectionProtocol.Action.EXPORT,deck.id(),copy.id(),"");
            var issued=player.getInventory().getItem(0).get(com.ktkps.tobattle.collection.CollectionItems.CONTENTS.get());equal(copy.definition(),issued.cards().getFirst().definition());equal(copy.finish(),issued.cards().getFirst().finish());
            equal(definition.cards().size()-1,data.workspace(entity).table().piles().getFirst().cards().size());
            player.getInventory().setItem(1,net.minecraft.world.item.ItemStack.EMPTY);
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.EXPORT,deck.id(),null,"");
            check(data.workspace(entity).table().piles().isEmpty(),"Whole deck export did not remove source");
            var exported=CardItems.pile(player.getInventory().getItem(1));equal(deck.cards().size()-1,exported.cards().size());
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.CREATE_DECK,null,null,deckId);
            var destination=data.workspace(entity).table().piles().getFirst();var beforeMerge=data.workspace(entity).table();
            com.ktkps.tobattle.server.CollectionService.submit(player,new com.ktkps.tobattle.network.CollectionProtocol.Command(session.id(),UUID.randomUUID(),beforeMerge.revision(),com.ktkps.tobattle.network.CollectionProtocol.Action.CREATE_DECK,null,destination.id(),null,new BoardGeometry.Pose(0,0,0),deckId,0));
            var merged=data.workspace(entity).table();equal(1,merged.piles().size());equal(destination.id(),merged.piles().getFirst().id());equal(definition.cards().size()*2,merged.piles().getFirst().cards().size());equal(destination.cards(),merged.piles().getFirst().cards().subList(definition.cards().size(),definition.cards().size()*2));
            com.ktkps.tobattle.server.CollectionService.submit(player,new com.ktkps.tobattle.network.CollectionProtocol.Command(session.id(),UUID.randomUUID(),merged.revision(),com.ktkps.tobattle.network.CollectionProtocol.Action.CREATE,null,destination.id(),null,new BoardGeometry.Pose(0,0,0),copy.definition(),3));
            var withCard=data.workspace(entity).table();equal(1,withCard.piles().size());equal(definition.cards().size()*2+1,withCard.piles().getFirst().cards().size());
            var reordered=new ArrayList<>(withCard.piles().getFirst().cards());var inserted=reordered.remove(3);equal(copy.definition(),inserted.definition());equal(merged.piles().getFirst().cards(),reordered);
            com.ktkps.tobattle.server.CollectionService.submit(player,new com.ktkps.tobattle.network.CollectionProtocol.Command(session.id(),UUID.randomUUID(),withCard.revision(),com.ktkps.tobattle.network.CollectionProtocol.Action.CREATE_DECK,null,UUID.randomUUID(),null,new BoardGeometry.Pose(0,0,0),deckId,0));equal(withCard,data.workspace(entity).table());
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.SELECT_MOB,null,null,"");
            check(editors.get(player.getUUID()).entity().isEmpty(),"Return to grid did not clear selection");equal(null,editors.owner(entity));
        } finally {editors.release(player.getUUID());data.commit(entity,previous);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void admin_mob_catalog_and_remembered_selection(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();
        for(var type:List.of(net.minecraft.world.entity.EntityType.ZOMBIE,net.minecraft.world.entity.EntityType.VILLAGER,net.minecraft.world.entity.EntityType.COW))check(com.ktkps.tobattle.server.MobTypeCatalog.contains(server,type),"Mob excluded: "+type);
        for(var type:List.of(net.minecraft.world.entity.EntityType.TNT,net.minecraft.world.entity.EntityType.EGG,net.minecraft.world.entity.EntityType.ARMOR_STAND,net.minecraft.world.entity.EntityType.ITEM,net.minecraft.world.entity.EntityType.PLAYER))check(!com.ktkps.tobattle.server.MobTypeCatalog.contains(server,type),"Non-mob included: "+type);
        var player=new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(),new GameProfile(UUID.randomUUID(),"RememberedMob")){
            @Override public boolean hasPermissions(int level){return true;}
        };
        var field=com.ktkps.tobattle.server.CollectionService.class.getDeclaredField("EDITORS");field.setAccessible(true);
        var editors=(com.ktkps.tobattle.server.CollectionEditors)field.get(null);
        try{
            com.ktkps.tobattle.server.CollectionService.openAdmin(player,net.minecraft.world.entity.EntityType.VILLAGER);
            equal("minecraft:villager",editors.get(player.getUUID()).entity());
            equal("minecraft:villager",player.getData(com.ktkps.tobattle.server.CollectionPersistence.ADMIN_MOB));
            var saved=player.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.ADMIN_MOB,"");player.load(saved);
            equal("minecraft:villager",player.getData(com.ktkps.tobattle.server.CollectionPersistence.ADMIN_MOB));
            editors.release(player.getUUID());com.ktkps.tobattle.server.CollectionService.openRememberedAdmin(player);
            equal("minecraft:villager",editors.get(player.getUUID()).entity());
            var session=editors.get(player.getUUID());com.ktkps.tobattle.server.CollectionService.openAdmin(player,net.minecraft.world.entity.EntityType.TNT);
            equal(session,editors.get(player.getUUID()));equal("minecraft:villager",player.getData(com.ktkps.tobattle.server.CollectionPersistence.ADMIN_MOB));
            editors.release(player.getUUID());player.setData(com.ktkps.tobattle.server.CollectionPersistence.ADMIN_MOB,"minecraft:tnt");
            com.ktkps.tobattle.server.CollectionService.openRememberedAdmin(player);equal("",editors.get(player.getUUID()).entity());
        }finally{editors.release(player.getUUID());}
        helper.succeed();
    }
    private static void collectionCommand(ServerPlayer player,com.ktkps.tobattle.server.CollectionEditors.Session session,
            com.ktkps.tobattle.collection.CardCollection.Snapshot table,com.ktkps.tobattle.network.CollectionProtocol.Action action,UUID source,UUID copy,String text){
        com.ktkps.tobattle.server.CollectionService.submit(player,new com.ktkps.tobattle.network.CollectionProtocol.Command(session.id(),UUID.randomUUID(),table.revision(),action,source,null,copy,new BoardGeometry.Pose(0,0,0),text,0));
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void mob_decks_initialization_persistence_and_manual_disable(GameTestHelper helper) throws Exception {
        var server=helper.getLevel().getServer();var base=com.ktkps.tobattle.content.CollectionContent.load(server.getResourceManager());
        var starter=base.decks().get("tobattle_catalog:starter");
        var eligible=new MinecraftBattleDecks.Deck(starter.hero(),starter.cards(),30);
        var invalid=new MinecraftBattleDecks.Deck(starter.hero(),starter.cards().subList(0,6),50);
        var manual=new MinecraftBattleDecks.Deck(starter.hero(),starter.cards());
        var content=new com.ktkps.tobattle.content.CollectionContent(base.battle(),base.rules(),Map.of("test:eligible",eligible,"test:invalid",invalid,"test:manual",manual));
        var data=new com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData();
        check(com.ktkps.tobattle.server.MobDeckInitialization.initialize(server,content,data)>0,"No species initialized");
        var zombie=data.workspace("minecraft:zombie");var cow=data.workspace("minecraft:cow");
        check(zombie.table().active()!=null&&cow.table().active()!=null,"Passive or hostile species left inactive");
        equal("test:eligible",zombie.table().piles().getFirst().name());
        equal(starter.hero(),base.rules().startingHero(zombie.table().piles().stream().filter(p->p.id().equals(zombie.table().active())).findFirst().orElseThrow().cards().stream().map(com.ktkps.tobattle.collection.CardCollection.Copy::definition).toList()));
        check(base.rules().validate(zombie.table().piles().getFirst().cards().stream().map(com.ktkps.tobattle.collection.CardCollection.Copy::definition).toList()).valid(),"Invalid assigned deck");
        check(!zombie.table().active().equals(cow.table().active()),"Species share pile identity");
        var copies=new HashSet<UUID>();zombie.table().piles().getFirst().cards().forEach(c->copies.add(c.id()));
        check(cow.table().piles().getFirst().cards().stream().noneMatch(c->copies.contains(c.id())),"Species share card copies");
        var zombieMob=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        var cowMob=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());
        check(com.ktkps.tobattle.server.MobDeckInitialization.strength(zombieMob)>com.ktkps.tobattle.server.MobDeckInitialization.strength(cowMob),"Zombie strength does not exceed cow strength");
        zombieMob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(net.minecraft.resources.ResourceLocation.parse("test:buff"),100,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        equal(com.ktkps.tobattle.server.MobDeckInitialization.strength(net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel())),com.ktkps.tobattle.server.MobDeckInitialization.strength(zombieMob));
        data.commit("minecraft:cow",com.ktkps.tobattle.collection.MobCollection.EMPTY);
        var saved=data.save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess());
        var restored=com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.load(saved,helper.getLevel().registryAccess());
        var before=restored.workspaces();equal(0,com.ktkps.tobattle.server.MobDeckInitialization.initialize(server,content,restored));equal(before,restored.workspaces());
        check(restored.initialized("minecraft:cow"),"Manual disablement lost its initialization marker");equal(null,restored.workspace("minecraft:cow").table().active());
        check(!restored.initialize("minecraft:cow",zombie),"Initialization overwrote manual disablement");
        var empty=new com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData();
        var noEligible=new com.ktkps.tobattle.content.CollectionContent(base.battle(),base.rules(),Map.of("test:manual",manual,"test:invalid",invalid));
        equal(0,com.ktkps.tobattle.server.MobDeckInitialization.initialize(server,noEligible,empty));check(empty.workspaces().isEmpty(),"Empty candidate pool consumed first initialization");
        empty.commit("minecraft:zombie",zombie);
        check(com.ktkps.tobattle.server.MobDeckInitialization.initialize(server,content,empty)>0,"Previously unknown types were not initialized");equal(zombie,empty.workspace("minecraft:zombie"));
        helper.succeed();
    }
    private static com.ktkps.tobattle.collection.CardCollection.Snapshot worldDeck(GameTestHelper helper){
        var content=com.ktkps.tobattle.content.CollectionContent.of(content(helper));
        var cards=java.util.stream.Stream.of("tobattle:basic_energy","tobattle:angry_pig","tobattle:archer","tobattle:arcane_bolt","tobattle:draw_two")
                .flatMap(id->java.util.stream.IntStream.range(0,4).mapToObj(i->new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),id))).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        cards.add(new com.ktkps.tobattle.collection.CardCollection.Copy(UUID.randomUUID(),"tobattle:standard_hero"));
        var collection=new com.ktkps.tobattle.collection.CardCollection(content.rules());UUID id=UUID.randomUUID();
        collection.insert(new com.ktkps.tobattle.collection.CardCollection.Pile(id,cards,"World deck",new BoardGeometry.Pose(0,0,0)));check(collection.activate(id),"Fixture deck invalid");return collection.snapshot();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void mob_ai_opening_and_server_commands(GameTestHelper helper){
        var player=player(helper,"AiOpening");var oldPlayer=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        var mob=net.minecraft.world.entity.EntityType.SHEEP.create(helper.getLevel());helper.getLevel().addFreshEntity(mob);
        var previous=equipWorldMob(helper,mob);
        try{
            equipPlayerDeck(helper,player);
            for(var action:List.of(Action.MULLIGAN_KEEP,Action.MULLIGAN_REPLACE)){
                check(com.ktkps.tobattle.server.WorldBattles.intercept(mob,player),"Battle did not start");
                check(BattleSessions.view(mob).opening().ready(),"Mob waits for opening timer");
                equal(Result.APPLIED,BattleSessions.perform(player,action,0,null).result());
                equal(Battle.Stage.ACTIVE,BattleSessions.view(player).stage());
                equal(Result.APPLIED,BattleSessions.perform(player,Action.END_TURN,0,null).result());
                long revision=BattleSessions.view(player).revision();
                // The mob observes the new turn first, then waits its normal 40..64 tick decision delay.
                for(int elapsed=1;elapsed<=100&&BattleSessions.view(player).revision()==revision;elapsed++)
                    com.ktkps.tobattle.server.ai.MobBattleAgents.advance(helper.getLevel().getServer(),helper.getLevel().getServer().getTickCount()+elapsed);
                check(BattleSessions.view(player).revision()>revision,"Mob command did not pass server boundary");
                BattleSessions.reset(player);
            }
        }finally{
            if(BattleSessions.contains(player))BattleSessions.reset(player);mob.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,oldPlayer);
            com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer()).commit("minecraft:sheep",previous);
        }
        helper.succeed();
    }
    private static com.ktkps.tobattle.collection.MobCollection equipWorldMob(GameTestHelper helper,net.minecraft.world.entity.Mob mob){
        var data=com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer());
        String id=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();var previous=data.workspace(id);var deck=worldDeck(helper);
        data.commit(id,new com.ktkps.tobattle.collection.MobCollection(deck));return previous;
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_damage_isolation_and_confirmation(GameTestHelper helper){
        var player=player(helper,"WorldBridge");player.setHealth(9.25f);
        var cow=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());cow.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);helper.getLevel().addFreshEntity(cow);
        cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(37);cow.setHealth(12.5f);
        var previous=equipWorldMob(helper,cow);var oldPlayer=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        var penalties=new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.Consumer<com.ktkps.tobattle.server.WorldBattleSurrenderEvent> listener=event->{if(event.loser.equals(player.getUUID()))penalties.incrementAndGet();};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
        try {
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,new com.ktkps.tobattle.collection.CardCollection.Snapshot(0,List.of(),null));
            check(!com.ktkps.tobattle.server.WorldBattles.intercept(cow,player),"Battle started without both decks");
            equipPlayerDeck(helper,player);
            check(!cow.hurt(player.damageSources().playerAttack(player),4),"Opening hit was not canceled");
            check(BattleSessions.contains(player)&&BattleSessions.contains(cow),"World battle membership missing");equal(12.5f,cow.getHealth());check(cow.isNoAi(),"Mob AI remains enabled");
            var view=BattleSessions.view(player);var hero=view.cards().stream().filter(c->c.id()==view.hero()).findFirst().orElseThrow();equal(10,hero.visibleStats().health());equal(20,hero.visibleStats().maximumHealth());
            var opposing=view.cards().stream().filter(c->c.controller().equals(cow.getUUID())&&c.visibleStats()!=null&&c.visibleStats().type()==CardDefinition.Type.HERO).findFirst().orElseThrow();equal(13,opposing.visibleStats().health());equal(37,opposing.visibleStats().maximumHealth());
            check(!cow.hurt(cow.damageSources().generic(),5),"Environmental damage bypassed isolation");
            cow.knockback(2,1,0);equal(net.minecraft.world.phys.Vec3.ZERO,cow.getDeltaMovement());
            var origin=cow.position();cow.setPos(origin.add(5,0,0));
            com.ktkps.tobattle.server.WorldBattles.beforeTick(new net.neoforged.neoforge.event.tick.EntityTickEvent.Pre(cow));equal(origin,cow.position());
            var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());zombie.setTarget(player);equal(null,zombie.getTarget());
            var visibility=new net.neoforged.neoforge.event.entity.living.LivingEvent.LivingVisibilityEvent(player,zombie,1);com.ktkps.tobattle.server.WorldBattles.visibility(visibility);equal(0.0,visibility.getVisibilityModifier());
            equal(Result.APPLIED,BattleSessions.perform(player,Action.SURRENDER,0,null).result());check(com.ktkps.tobattle.server.WorldBattles.isolated(cow),"Premature release at terminal state");
            cow.setHealth(1);equal(Result.APPLIED,BattleSessions.perform(player,Action.ACKNOWLEDGE_RESULT,0,null).result());
            equal(12.5f,cow.getHealth());equal(9.25f,player.getHealth());check(!cow.isNoAi(),"Previous AI flag not restored");check(!BattleSessions.contains(cow)&&!BattleSessions.contains(player),"One participant remained attached");
            check(!com.ktkps.tobattle.server.WorldBattles.isolated(cow),"Isolation remained after confirmation");equal(1,penalties.get());
            com.ktkps.tobattle.server.WorldBattles.advance(helper.getLevel().getServer(),System.currentTimeMillis()+61000);equal(1,penalties.get());
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
            if(BattleSessions.contains(player))BattleSessions.reset(player);cow.discard();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,oldPlayer);
            com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer()).commit("minecraft:cow",previous);
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_timer_loot_and_boss_exclusion(GameTestHelper helper){
        var player=player(helper,"WorldLoot");var original=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        int oldRolls=com.ktkps.tobattle.server.WorldBattleConfig.MOB_LOOT_ROLLS.get();com.ktkps.tobattle.server.WorldBattleConfig.MOB_LOOT_ROLLS.set(4);
        try {
            equipPlayerDeck(helper,player);
            for(int rolls:List.of(4,2,7)){
                boolean boss=rolls==7;com.ktkps.tobattle.server.WorldBattleConfig.MOB_LOOT_ROLLS.set(rolls);
                net.minecraft.world.entity.Mob mob=boss?net.minecraft.world.entity.EntityType.PIG.create(helper.getLevel()):net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());
                var previous=equipWorldMob(helper,mob);String type=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
                mob.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(boss?3:1,2,1)),0,0);
                var tag=mob.saveWithoutId(new net.minecraft.nbt.CompoundTag());tag.putString("DeathLootTable","tobattle_acceptance:world_battle");mob.load(tag);
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));mob.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND,2);
                helper.getLevel().addFreshEntity(mob);
                try {
                    check(com.ktkps.tobattle.server.WorldBattles.intercept(mob,player),"Battle did not start");
                    BattleSessions.perform(player,Action.SURRENDER,0,null);
                    var results=com.ktkps.tobattle.server.WorldBattleResults.get(helper.getLevel().getServer());var result=results.get(mob.getUUID());
                    results.put(mob.getUUID(),new com.ktkps.tobattle.server.WorldBattleResults.Pending(result.battle(),0,player.getUUID(),false,result.due()));
                    check(mob.isAlive(),"Result applied before timeout");
                    com.ktkps.tobattle.server.WorldBattles.advance(helper.getLevel().getServer(),result.due()+1);
                    check(!mob.isAlive(),"Lethal result did not kill mob");equal(player,mob.getLastHurtByMob());
                    var drops=helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,mob.getBoundingBox().inflate(4));
                    int diamonds=drops.stream().filter(d->d.getItem().is(net.minecraft.world.item.Items.DIAMOND)).mapToInt(d->d.getItem().getCount()).sum();
                    equal(boss?1:rolls,diamonds);equal(1,drops.stream().filter(d->d.getItem().is(net.minecraft.world.item.Items.IRON_SWORD)).mapToInt(d->d.getItem().getCount()).sum());
                    com.ktkps.tobattle.server.WorldBattles.advance(helper.getLevel().getServer(),result.due()+2);
                    equal(diamonds,drops.stream().filter(d->d.getItem().is(net.minecraft.world.item.Items.DIAMOND)).mapToInt(d->d.getItem().getCount()).sum());
                    drops.forEach(net.minecraft.world.entity.Entity::discard);
                } finally {if(BattleSessions.contains(player))BattleSessions.reset(player);mob.discard();com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(helper.getLevel().getServer()).commit(type,previous);}
            }
        } finally {player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,original);com.ktkps.tobattle.server.WorldBattleConfig.MOB_LOOT_ROLLS.set(oldRolls);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_projectile_pvp_and_result_storage(GameTestHelper helper){
        var first=player(helper,"WorldPvPA");var second=player(helper,"WorldPvPB");var oldFirst=first.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);var oldSecond=second.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        try {
            equipPlayerDeck(helper,first);equipPlayerDeck(helper,second);
            var arrow=net.minecraft.world.entity.EntityType.ARROW.create(helper.getLevel());arrow.setOwner(first);
            var impact=new net.neoforged.neoforge.event.entity.ProjectileImpactEvent(arrow,new net.minecraft.world.phys.EntityHitResult(second));com.ktkps.tobattle.server.WorldBattles.projectile(impact);
            check(impact.isCanceled()&&BattleSessions.contains(first)&&BattleSessions.contains(second),"Projectile owner did not start PvP");
            BattleSessions.perform(first,Action.SURRENDER,0,null);equal(Result.APPLIED,BattleSessions.perform(second,Action.ACKNOWLEDGE_RESULT,0,null).result());
            check(!BattleSessions.contains(first)&&!BattleSessions.contains(second),"Opponent confirmation failed to release both players");
            var data=new com.ktkps.tobattle.server.WorldBattleResults();UUID battle=UUID.randomUUID(),offline=UUID.randomUUID();
            data.put(offline,new com.ktkps.tobattle.server.WorldBattleResults.Pending(battle,3.5f,first.getUUID(),true,123456));
            var restored=com.ktkps.tobattle.server.WorldBattleResults.load(data.save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess()),helper.getLevel().registryAccess());equal(data.all(),restored.all());
            restored.confirm(battle);equal(0L,restored.get(offline).due());restored.remove(offline);equal(null,restored.get(offline));
        } finally {if(BattleSessions.contains(first))BattleSessions.reset(first);first.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,oldFirst);second.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,oldSecond);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_mob_kill_credit_and_message(GameTestHelper helper){
        var server=helper.getLevel().getServer();
        for(var type:List.of(net.minecraft.world.entity.EntityType.SLIME,net.minecraft.world.entity.EntityType.ZOMBIE,net.minecraft.world.entity.EntityType.COW)){
            var opponent=(net.minecraft.world.entity.Mob)type.create(helper.getLevel());
            opponent.setCustomName(net.minecraft.network.chat.Component.literal("Named opponent"));
            opponent.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);helper.getLevel().addFreshEntity(opponent);
            var victim=new ServerPlayer(server,helper.getLevel(),new GameProfile(UUID.randomUUID(),"WorldMobLoser"),net.minecraft.server.level.ClientInformation.createDefault());
            victim.connection=testConnection(server,victim);
            equipPlayerDeck(helper,victim);
            var stale=player(helper,"WorldOldAttacker");victim.setLastHurtByPlayer(stale);
            int oldKills=stale.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAYER_KILLS));
            int before=victim.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED_BY.get(type));
            var previous=equipWorldMob(helper,opponent);
            var observed=new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.damagesource.DamageSource>();
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> listener=e->{if(e.getEntity()==victim)observed.set(e.getSource());};
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
            try{
                check(com.ktkps.tobattle.server.WorldBattles.intercept(victim,opponent),"Mob battle did not start");
                BattleSessions.perform(victim,Action.SURRENDER,0,null);
                var results=com.ktkps.tobattle.server.WorldBattleResults.get(server);var r=results.get(victim.getUUID());
                results.put(victim.getUUID(),new com.ktkps.tobattle.server.WorldBattleResults.Pending(r.battle(),0,r.opponent(),r.surrender(),r.due(),r.opponentPlayer(),r.opponentName(),r.opponentType(),r.opponentDisplayName()));
                if(type==net.minecraft.world.entity.EntityType.ZOMBIE)com.ktkps.tobattle.server.WorldBattles.advance(server,r.due()+1);
                else equal(Result.APPLIED,BattleSessions.perform(victim,Action.ACKNOWLEDGE_RESULT,0,null).result());
                check(!victim.isAlive(),"Player survived terminal result");equal(opponent,victim.getKillCredit());
                equal(before+1,victim.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED_BY.get(type)));
                equal(oldKills,stale.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAYER_KILLS)));
                check(observed.get()!=null,"Vanilla death event missing");equal(opponent,observed.get().getEntity());equal(opponent,observed.get().getDirectEntity());
                equal(victim.damageSources().mobAttack(opponent).getLocalizedDeathMessage(victim),observed.get().getLocalizedDeathMessage(victim));
                int deaths=victim.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DEATHS));
                com.ktkps.tobattle.server.WorldBattles.advance(server,r.due()+2);equal(deaths,victim.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.DEATHS)));
            }finally{
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
                if(BattleSessions.contains(victim))BattleSessions.reset(victim);opponent.discard();
                com.ktkps.tobattle.server.CollectionPersistence.MobCollectionsData.get(server).commit(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(),previous);
            }
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_delayed_missing_mob_identity(GameTestHelper helper){
        var server=helper.getLevel().getServer();var results=com.ktkps.tobattle.server.WorldBattleResults.get(server);
        var victim=new ServerPlayer(server,helper.getLevel(),new GameProfile(UUID.randomUUID(),"WorldDelayedMob"),net.minecraft.server.level.ClientInformation.createDefault());
        victim.connection=testConnection(server,victim);
        victim.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(2,2,1)),0,0);helper.getLevel().addNewPlayer(victim);
        UUID opponent=UUID.randomUUID();var name=net.minecraft.network.chat.Component.literal("Absent opponent");
        var stored=new com.ktkps.tobattle.server.WorldBattleResults();UUID battle=UUID.randomUUID();
        stored.put(victim.getUUID(),new com.ktkps.tobattle.server.WorldBattleResults.Pending(battle,0,opponent,false,123456,false,"","minecraft:zombie",net.minecraft.network.chat.Component.Serializer.toJson(name,server.registryAccess())));
        var loaded=com.ktkps.tobattle.server.WorldBattleResults.load(stored.save(new net.minecraft.nbt.CompoundTag(),server.registryAccess()),server.registryAccess());loaded.confirm(battle);equal("minecraft:zombie",loaded.get(victim.getUUID()).opponentType());
        results.put(victim.getUUID(),loaded.get(victim.getUUID()));
        var observed=new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.damagesource.DamageSource>();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> listener=e->{if(e.getEntity()==victim)observed.set(e.getSource());};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
        try{
            com.ktkps.tobattle.server.WorldBattles.advance(server,System.currentTimeMillis());check(!victim.isAlive(),"Delayed result lost its absent mob credit");
            equal(opponent,observed.get().getEntity().getUUID());equal(name.getString(),observed.get().getEntity().getDisplayName().getString());
            equal(1,victim.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED_BY.get(net.minecraft.world.entity.EntityType.ZOMBIE)));
            equal(null,helper.getLevel().getEntity(opponent));equal(null,results.get(victim.getUUID()));
        }finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);victim.discard();results.remove(victim.getUUID());}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_player_death_uses_vanilla_credit_and_inventory(GameTestHelper helper){
        var server=helper.getLevel().getServer();
        var first=new ServerPlayer(server,helper.getLevel(),new GameProfile(UUID.randomUUID(),"WorldRealWinner"),net.minecraft.server.level.ClientInformation.createDefault());
        var second=new ServerPlayer(server,helper.getLevel(),new GameProfile(UUID.randomUUID(),"WorldRealLoser"),net.minecraft.server.level.ClientInformation.createDefault());
        first.connection=testConnection(server,first);
        second.connection=testConnection(server,second);
        first.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);second.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(3,2,1)),0,0);
        equipPlayerDeck(helper,first);equipPlayerDeck(helper,second);
        second.getInventory().setItem(12,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD,2));
        int kills=first.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAYER_KILLS));
        boolean pvp=server.isPvpAllowed();server.setPvpAllowed(true);
        var observed=new java.util.concurrent.atomic.AtomicReference<net.minecraft.world.damagesource.DamageSource>();
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> listener=e->{if(e.getEntity()==second)observed.set(e.getSource());};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
        var weapon=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);weapon.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("Named weapon"));first.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,weapon);
        try {
            check(com.ktkps.tobattle.server.WorldBattles.intercept(second,first),"Real player battle did not start");BattleSessions.perform(second,Action.SURRENDER,0,null);
            var results=com.ktkps.tobattle.server.WorldBattleResults.get(server);var result=results.get(second.getUUID());
            results.put(second.getUUID(),new com.ktkps.tobattle.server.WorldBattleResults.Pending(result.battle(),0,first.getUUID(),false,result.due()));
            equal(Result.APPLIED,BattleSessions.perform(first,Action.ACKNOWLEDGE_RESULT,0,null).result());
            check(!second.isAlive(),"Player survived lethal result");equal(kills+1,first.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAYER_KILLS)));
            equal(first,observed.get().getEntity());equal(first,second.getKillCredit());
            equal(second.damageSources().playerAttack(first).getLocalizedDeathMessage(second),observed.get().getLocalizedDeathMessage(second));
            var drops=helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,second.getBoundingBox().inflate(4));
            equal(2,drops.stream().filter(item->item.getItem().is(net.minecraft.world.item.Items.EMERALD)).mapToInt(item->item.getItem().getCount()).sum());drops.forEach(net.minecraft.world.entity.Entity::discard);
        } finally {net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);if(BattleSessions.contains(first))BattleSessions.reset(first);server.setPvpAllowed(pvp);}
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void world_battle_deferred_result_and_offline_kill_credit(GameTestHelper helper){
        var server=helper.getLevel().getServer();var profile=new GameProfile(UUID.randomUUID(),"WorldOffline");
        var winner=new ServerPlayer(server,helper.getLevel(),profile,net.minecraft.server.level.ClientInformation.createDefault());
        int before=winner.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.MOB_KILLS));
        var cow=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());cow.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(1,2,1)),0,0);helper.getLevel().addFreshEntity(cow);
        var results=com.ktkps.tobattle.server.WorldBattleResults.get(server);UUID battle=UUID.randomUUID();
        try {
            results.put(cow.getUUID(),new com.ktkps.tobattle.server.WorldBattleResults.Pending(battle,0,profile.getId(),false,0,true,profile.getName()));
            com.ktkps.tobattle.server.WorldBattles.advance(server,System.currentTimeMillis());check(!cow.isAlive(),"Deferred lethal result did not apply");
            equal(before+1,winner.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.MOB_KILLS)));
            var returning=net.minecraft.world.entity.EntityType.COW.create(helper.getLevel());UUID id=returning.getUUID();
            results.put(id,new com.ktkps.tobattle.server.WorldBattleResults.Pending(battle,3.5f,profile.getId(),false,0,true,profile.getName()));
            com.ktkps.tobattle.server.WorldBattles.advance(server,System.currentTimeMillis());check(results.get(id)!=null,"Unloaded entity outcome was discarded");
            var stored=results.save(new net.minecraft.nbt.CompoundTag(),helper.getLevel().registryAccess());
            var loaded=com.ktkps.tobattle.server.WorldBattleResults.load(stored,helper.getLevel().registryAccess());equal(results.get(id),loaded.get(id));
            returning.moveTo(helper.absolutePos(new net.minecraft.core.BlockPos(2,2,1)),0,0);helper.getLevel().addFreshEntity(returning);
            equal(3.5f,returning.getHealth());check(!returning.isNoAi(),"Recovered entity retained NoAI");equal(null,results.get(id));returning.discard();
        } finally {cow.discard();results.remove(cow.getUUID());helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,cow.getBoundingBox().inflate(4)).forEach(net.minecraft.world.entity.Entity::discard);}
        helper.succeed();
    }
    private static BattleContent content(GameTestHelper helper) {
        try { var content=MinecraftBattleContent.load(helper.getLevel().getServer().getResourceManager());new LuaEffectRuntime().validate(content);return content; }
        catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    private static ServerPlayer player(GameTestHelper helper,String name) {
        return FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name));
    }
    private static Battle battle(BattleContent content,ServerPlayer first,ServerPlayer second,String card) {
        var deck=List.of(card,"tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy","tobattle:basic_energy");
        var battle = new Battle(content,new LuaEffectRuntime(),new Battle.Participant(first.getUUID(),"tobattle_lab:hero",deck),new Battle.Participant(second.getUUID(),"tobattle_lab:hero",deck),12345);
        equal(Battle.Status.APPLIED, battle.mulligan(first.getUUID(), false, battle.revision()).status());
        equal(Battle.Status.APPLIED, battle.mulligan(second.getUUID(), false, battle.revision()).status());
        return battle;
    }
    private static Request request(Battle battle,ServerPlayer player,Action action,long card) {
        return new Request(battle.view(player.getUUID()).id(),UUID.randomUUID(),battle.revision(),action,card,null);
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void installed_resources(GameTestHelper helper) throws Exception {
        var content=content(helper);var decks=MinecraftBattleDecks.loadAll(helper.getLevel().getServer().getResourceManager(),content);
        check(decks.containsKey(net.minecraft.resources.ResourceLocation.parse("tobattle_lab:composition")),"Installed external datapack missing");
        for(var deck:decks.values()) {
            var battle=new Battle(content,new LuaEffectRuntime(),new Battle.Participant(new UUID(1,1),deck.hero(),deck.drawCards()),new Battle.Participant(new UUID(1,2),deck.hero(),deck.drawCards()),12345);
            equal(Battle.Stage.MULLIGAN,battle.view(new UUID(1,1)).stage());
            equal(Battle.Status.APPLIED,battle.mulligan(new UUID(1,1),false,battle.revision()).status());
            equal(Battle.Status.APPLIED,battle.mulligan(new UUID(1,2),false,battle.revision()).status());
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
            long playedRevision = battle.revision() + 1;
            var play=request(battle,first,Action.PLAY,card);var ack=BattleSessions.submit(first,play);equal(Result.APPLIED,ack.result());equal(playedRevision,battle.revision());
            equal(ack,BattleSessions.submit(first,play));equal(playedRevision,battle.revision());
            var reused=new Request(play.battle(),play.request(),0,Action.END_TURN,0,null);
            equal("request_id_reused",BattleSessions.submit(first,reused).reason());equal(playedRevision,battle.revision());
            equal("stale_command",BattleSessions.submit(first,new Request(play.battle(),UUID.randomUUID(),0,Action.END_TURN,0,null)).reason());
            var surrender=new Request(battle.view(second.getUUID()).id(),UUID.randomUUID(),0,Action.SURRENDER,0,null);
            var surrendered=BattleSessions.submit(second,surrender);equal(Result.APPLIED,surrendered.result());long stopped=battle.revision();
            equal(surrendered,BattleSessions.submit(second,surrender));equal(stopped,battle.revision());
            equal("battle_stopped",BattleSessions.submit(first,request(battle,first,Action.SURRENDER,0)).reason());equal(stopped,battle.revision());
            equal(Result.APPLIED,BattleSessions.submit(first,request(battle,first,Action.ACKNOWLEDGE_RESULT,0)).result());
            equal(false,BattleSessions.contains(first));equal(true,BattleSessions.contains(second));
            equal(Result.APPLIED,BattleSessions.submit(second,request(battle,second,Action.ACKNOWLEDGE_RESULT,0)).result());equal(false,BattleSessions.contains(second));
            var next=battle(content,first,second,"tobattle:angry_pig");BattleSessions.start(next,first,second); long nextRevision = next.revision();
            equal("wrong_battle",BattleSessions.submit(first,play).reason());equal(nextRevision,next.revision());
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
        var base = content(helper); var cards = new HashMap<>(base.cards()); var programs = new HashMap<>(base.programs());
        String wait = "test:server_wait";
        programs.put(wait, new BattleContent.Program(wait, "return function(c) return api.perform('choose',{options={c.hero},timeout_ticks=2},function(r) assert(r.status=='expired'); return api.finish() end) end"));
        cards.put(wait, new CardDefinition(wait,CardDefinition.Type.SPELL,0,0,0,0,CardDefinition.Departure.DEFAULT,Set.of(),wait,"",Map.of(CardDefinition.Hook.PLAY, wait),Map.of(),Map.of(),new ProgramData.Schema(Map.of()),false,true,EffectRuntime.Access.OWN,true));
        var content = new BattleContent(cards, programs);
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
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void physical_card_stacks_deck_slots_and_hotbar(GameTestHelper helper){
        var player=player(helper,"PhysicalCardInventory");var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        player.getInventory().clearContent();var menu=player.inventoryMenu;player.containerMenu=menu;
        var normal=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),rules);
        var same=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),rules);
        var foil=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig",CardFinish.HOLO.id()),rules);
        equal(4,normal.getMaxStackSize());check(net.minecraft.world.item.ItemStack.isSameItemSameComponents(normal,same),"Per-copy IDs prevent vanilla stacking");
        check(!net.minecraft.world.item.ItemStack.isSameItemSameComponents(normal,foil),"Foil merges with ordinary printing");
        var legendRules=new DeckRules(Map.of("tobattle:angry_pig",new DeckRules.Card(true)));
        equal(1,CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),legendRules).getMaxStackSize());
        player.getInventory().setItem(0,normal.copyWithCount(3));menu.setCarried(same.copyWithCount(1));menu.clicked(36,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        equal(4,player.getInventory().getItem(0).getCount());equal(0,menu.getCarried().getCount());
        player.getInventory().setItem(1,normal.copyWithCount(4));menu.setCarried(same.copy());menu.clicked(37,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        check(CardItems.deck(player.getInventory().getItem(1)),"Fifth matching copy did not form a deck");equal(5,CardItems.count(CardItems.slots(player.getInventory().getItem(1))));
        player.getInventory().setItem(1,net.minecraft.world.item.ItemStack.EMPTY);
        player.getInventory().setItem(2,normal.copy());menu.setCarried(foil.copy());menu.clicked(38,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        check(CardItems.deck(player.getInventory().getItem(2)),"Non-stackable finishes did not form a deck");equal(2,CardItems.slots(player.getInventory().getItem(2)).size());player.getInventory().setItem(2,net.minecraft.world.item.ItemStack.EMPTY);
        menu.setCarried(CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:archer"),rules));
        menu.clicked(36,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        var deck=player.getInventory().getItem(0);check(CardItems.deck(deck),"Dropping a different card did not form a deck");equal(5,CardItems.count(CardItems.slots(deck)));check(menu.getCarried().isEmpty(),"Deck creation retained cursor cards");
        menu.setCarried(foil.copy());menu.clicked(36,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        equal(3,CardItems.slots(deck).size());equal(6,CardItems.count(CardItems.slots(deck)));
        var nativeMenu=new DeckTransferMenu(4,player.getInventory(),0,CardItems.MAX_SLOTS,deck);
        player.containerMenu=nativeMenu;
        nativeMenu.clicked(0,1,net.minecraft.world.inventory.ClickType.PICKUP,player);equal(2,nativeMenu.getCarried().getCount());equal(4,CardItems.count(CardItems.slots(deck)));
        nativeMenu.clicked(0,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        player.containerMenu=menu;
        check(nativeMenu.getCarried().isEmpty(),"Nested return did not consume cursor");equal(6,CardItems.count(CardItems.slots(deck)));
        nestedClick(player,menu,36,2,0);
        equal(3,CardItems.slots(deck).size());check(CardItems.slots(deck).get(2).isEmpty(),"Trailing hole vanished during the open session");
        nestedClick(player,menu,36,2,0);
        check(menu.getCarried().isEmpty(),"Cannot return to the trailing slot");equal(6,CardItems.count(CardItems.slots(deck)));
        nestedClick(player,menu,36,1,0);
        check(CardItems.slots(deck).get(1).isEmpty(),"Middle hole vanished during the open session");
        nestedClick(player,menu,36,3,0);
        equal(4,CardItems.slots(deck).size());check(menu.getCarried().isEmpty(),"Cannot place into the final empty slot");
        var occupied=CardItems.slots(deck).stream().filter(s->!s.isEmpty()).map(s->s.copy()).toList();
        var reopened=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(
                UUID.randomUUID(),menu.containerId,36,0,0,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY));
        check(reopened.accepted(),"Deck could not reopen");
        var compacted=CardItems.slots(reopened.deck());
        equal(3,compacted.size());equal(6,CardItems.count(compacted));
        for(int i=0;i<occupied.size();i++)check(net.minecraft.world.item.ItemStack.matches(occupied.get(i),compacted.get(i)),
                "Reopening retained holes or changed stack order");
        var ops=player.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var restored=net.minecraft.world.item.ItemStack.CODEC.parse(ops,net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops,deck).getOrThrow()).getOrThrow();
        equal(inventoryQuantities(List.of(deck)),inventoryQuantities(List.of(restored)));
        player.getInventory().setItem(2,CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules));player.getInventory().setItem(5,player.getInventory().getItem(2).copy());
        com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);check(com.ktkps.tobattle.server.InventoryDecks.eligibleSlots(player.getInventory(),rules).equals(List.of(2,5)),"Eligible hotbar set is incomplete");
        var seen=new java.util.HashSet<Integer>();var random=net.minecraft.util.RandomSource.create(77);for(int i=0;i<100;i++)seen.add(com.ktkps.tobattle.server.InventoryDecks.chooseSlot(player.getInventory(),rules,random));equal(java.util.Set.of(2,5),seen);
        check(player.getInventory().getItem(2).getOrDefault(CollectionItems.ACTIVE.get(),false),"Active icon flag missing");check(player.getInventory().getItem(5).getOrDefault(CollectionItems.ACTIVE.get(),false),"Other eligible deck is not marked");
        player.getInventory().setItem(2,net.minecraft.world.item.ItemStack.EMPTY);com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(5,com.ktkps.tobattle.server.InventoryDecks.chooseSlot(player.getInventory(),rules,net.minecraft.util.RandomSource.create(0)));
        player.getInventory().setItem(12,player.getInventory().getItem(5));player.getInventory().setItem(5,net.minecraft.world.item.ItemStack.EMPTY);com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(-1,com.ktkps.tobattle.server.InventoryDecks.chooseSlot(player.getInventory(),rules,net.minecraft.util.RandomSource.create(0)));
        var legacy=worldDeck(helper);player.getInventory().clearContent();player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,legacy);
        com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(0,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles().size());
        equal(legacy.piles().getFirst().cards().size(),CardItems.pile(player.getInventory().getItem(0)).cards().size());
        com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(1,(int)player.getInventory().items.stream().filter(CardItems::deck).count());
        // A partially accepted migration stack consumes only the delivered units.
        player.getInventory().clearContent();
        for(int slot=0;slot<36;slot++)player.getInventory().setItem(slot,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE,64));
        player.getInventory().setItem(0,normal.copyWithCount(3));
        var legacyStack=new CardCollection.Pile(UUID.randomUUID(),List.of(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig")),"",new BoardGeometry.Pose(0,0,0));
        player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,new CardCollection.Snapshot(0,List.of(legacyStack),null));
        com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(4,player.getInventory().getItem(0).getCount());equal(1,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles().getFirst().cards().size());
        com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);equal(4,player.getInventory().getItem(0).getCount());
        player.getInventory().setItem(1,net.minecraft.world.item.ItemStack.EMPTY);com.ktkps.tobattle.server.InventoryDecks.refresh(player,rules);
        equal(1,player.getInventory().getItem(1).getCount());equal(0,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles().size());
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void deck_anvil_name_is_the_only_display_name(GameTestHelper helper){
        var player=player(helper,"DeckAnvilName");var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var deck=CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules);
        var anvil=new net.minecraft.world.inventory.AnvilMenu(1,player.getInventory());
        anvil.getSlot(0).set(deck.copy());anvil.setItemName("Моя колода");anvil.createResult();
        var renamed=anvil.getSlot(2).getItem();check(!renamed.isEmpty(),"Vanilla anvil refused deck rename");
        equal("Моя колода",renamed.getHoverName().getString());equal("Моя колода",CardItems.pile(renamed).name());
        var ops=player.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var restored=net.minecraft.world.item.ItemStack.CODEC.parse(ops,net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops,renamed).getOrThrow()).getOrThrow();
        equal("Моя колода",CardItems.pile(restored).name());equal(CardItems.count(CardItems.slots(deck)),CardItems.count(CardItems.slots(restored)));
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void deck_tooltip_swaps_cursor_with_a_full_deck_slot(GameTestHelper helper){
        var player=player(helper,"DeckCursorSwap");player.getInventory().clearContent();player.containerMenu=player.inventoryMenu;
        var rules=com.ktkps.tobattle.server.ServerContent.current(player.server).collection().rules();
        var ids=content(helper).cards().keySet().stream().filter(id->rules.stackLimit(id)==4).sorted().limit(2).toList();equal(2,ids.size());
        var copies=new ArrayList<CardCollection.Copy>();for(int i=0;i<DeckRules.MAX_CARDS;i++)copies.add(new CardCollection.Copy(UUID.randomUUID(),ids.getFirst()));
        var deck=CardItems.deck(new CardCollection.Pile(UUID.randomUUID(),copies,"Full deck",new BoardGeometry.Pose(0,0,0)),rules);player.getInventory().setItem(0,deck);
        var incoming=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),ids.getLast()),rules);incoming.setCount(4);var previous=CardItems.slots(deck).getFirst().copy();player.containerMenu.setCarried(incoming.copy());
        var token=UUID.randomUUID();var open=new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,player.containerMenu.containerId,36,0,0,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY);
        check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,open).accepted(),"Full deck tooltip did not open");
        for(int sequence=1;sequence<=2;sequence++){
            var swap=new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,player.containerMenu.containerId,36,sequence,1,0,0,false,net.minecraft.world.item.ItemStack.EMPTY,sequence==1?previous:incoming);
            check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,swap).accepted(),"Cursor swap rejected");
            var expectedSlot=sequence==1?incoming:previous;var expectedCursor=sequence==1?previous:incoming;
            check(net.minecraft.world.item.ItemStack.matches(expectedSlot,CardItems.slots(deck).getFirst()),"Slot did not exchange its card stack");check(net.minecraft.world.item.ItemStack.matches(expectedCursor,player.containerMenu.getCarried()),"Cursor did not receive the replaced stack");
            equal(DeckRules.MAX_CARDS,CardItems.count(CardItems.slots(deck)));check(!CardItems.deck(CardItems.slots(deck).getFirst()),"Swap created a nested deck");
        }
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void native_deck_menu_owns_slots_cursor_and_shift_transfers(GameTestHelper helper){
        var player=player(helper,"NativeDeckSlots");player.getInventory().clearContent();
        var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var deck=CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules);player.getInventory().setItem(0,deck);
        var menu=new DeckTransferMenu(12,player.getInventory(),0,CardItems.MAX_SLOTS,deck);
        check(!menu.getSlot(CardItems.MAX_SLOTS+27).mayPickup(player),"Editable source deck can be picked up");
        var before=inventoryQuantities(player.getInventory().items);
        check(!menu.quickMoveStack(player,0).isEmpty(),"Native shift extraction failed");
        equal(before,inventoryQuantities(player.getInventory().items));
        var carried=menu.getSlot(1).getItem().copy();
        menu.clicked(1,0,net.minecraft.world.inventory.ClickType.PICKUP,player);equal(carried.getCount(),menu.getCarried().getCount());
        check(CardItems.slots(deck).get(1).isEmpty(),"Native pickup did not persist its hole");
        menu.clicked(1,0,net.minecraft.world.inventory.ClickType.PICKUP,player);check(menu.getCarried().isEmpty(),"Native return failed");
        equal(before,inventoryQuantities(player.getInventory().items));
        equal(0,menu.getSlot(0).index);check(!menu.getSlot(CardItems.MAX_SLOTS-1).isActive(),"Reserved slot still captures input");
        menu.removed(player);helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void tooltip_session_preserves_parent_menu_and_rejects_replayed_transfers(GameTestHelper helper){
        var player=player(helper,"TooltipSession");player.getInventory().clearContent();player.containerMenu=player.inventoryMenu;
        var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var deck=CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules);player.getInventory().setItem(0,deck);
        var parent=player.containerMenu;var token=UUID.randomUUID();var before=inventoryQuantities(player.getInventory().items);
        var open=new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,parent.containerId,36,0,0,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY);
        check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,open).accepted(),"Tooltip open denied");
        check(player.containerMenu==parent,"Hover replaced the inventory menu");
        var pickup=new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,parent.containerId,36,1,1,0,0,false,net.minecraft.world.item.ItemStack.EMPTY,CardItems.slots(deck).getFirst().copy());
        check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,pickup).accepted(),"Tooltip pickup denied");
        check(!parent.getCarried().isEmpty(),"Pickup cursor was not synchronized with parent");check(CardItems.slots(deck).getFirst().isEmpty(),"Pickup lost its source hole");
        var put=new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,parent.containerId,36,2,1,0,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY);
        check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,put).accepted(),"Tooltip return denied");
        check(parent.getCarried().isEmpty(),"Return retained cursor items");equal(before,inventoryQuantities(player.getInventory().items));
        check(!com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,put).accepted(),"Duplicate command executed twice");equal(before,inventoryQuantities(player.getInventory().items));
        check(player.containerMenu==parent,"Tooltip close changed parent menu");
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void creative_tooltip_cursor_handoff_and_singleton_deck_identity(GameTestHelper helper){
        var player=player(helper,"CreativeTooltipCursor");player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);player.getInventory().clearContent();player.containerMenu=player.inventoryMenu;
        var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var copies=List.of(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),new CardCollection.Copy(UUID.randomUUID(),"tobattle:archer"),new CardCollection.Copy(UUID.randomUUID(),"tobattle:basic_energy"));
        var deck=CardItems.deck(new CardCollection.Pile(UUID.randomUUID(),copies,"Creative deck",new BoardGeometry.Pose(0,0,0)),rules);player.getInventory().setItem(0,deck);
        var token=UUID.randomUUID();int id=player.containerMenu.containerId;
        check(com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,id,36,0,0,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY)).accepted(),"Creative tooltip open denied");
        var first=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,id,36,1,1,0,0,false,net.minecraft.world.item.ItemStack.EMPTY,CardItems.slots(deck).getFirst().copy()));
        var buffer=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),player.registryAccess());
        try{
            com.ktkps.tobattle.network.CardInventoryNetwork.Snapshot.CODEC.encode(buffer,first);
            var decoded=com.ktkps.tobattle.network.CardInventoryNetwork.Snapshot.CODEC.decode(buffer);
            check(net.minecraft.world.item.ItemStack.matches(first.cursor(),decoded.cursor()),"Snapshot cursor did not survive network codec");
            check(net.minecraft.world.item.ItemStack.matches(first.deck(),decoded.deck()),"Snapshot deck did not survive network codec");equal(0,buffer.readableBytes());
        }finally{buffer.release();}
        check(first.accepted(),"Creative pickup denied");equal(1,first.cursor().getCount());check(player.containerMenu.getCarried().isEmpty(),"Creative cursor exists on both sides");
        check(CardItems.deck(first.deck()),"Two occupied slots should remain a deck");equal(2,CardItems.count(CardItems.slots(first.deck())));
        var put=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,id,36,2,1,0,0,false,first.cursor(),net.minecraft.world.item.ItemStack.EMPTY));
        check(put.accepted(),"Creative cursor insertion denied");check(put.cursor().isEmpty(),"Insertion retained a cursor copy");equal(3,CardItems.count(CardItems.slots(put.deck())));
        var again=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,id,36,3,1,0,0,false,net.minecraft.world.item.ItemStack.EMPTY,CardItems.slots(deck).getFirst().copy()));
        player.getInventory().setItem(1,again.cursor().copy());
        var last=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,id,36,4,1,1,0,false,net.minecraft.world.item.ItemStack.EMPTY,CardItems.slots(deck).get(1).copy()));
        check(last.accepted(),"Pickup before unwrap denied");check(CardItems.card(last.deck()),"One remaining card did not unwrap");equal(1,last.deck().getCount());
        check(player.getInventory().getItem(0).is(CollectionItems.CARD.get()),"Source slot still contains deck wrapper");
        player.getInventory().setItem(2,last.cursor().copy());equal(quantities(copies),inventoryQuantities(player.getInventory().items));check(player.containerMenu.getCarried().isEmpty(),"Creative server retained cursor after handoff");
        var single=CardItems.emptyDeck();CardItems.write(single,List.of(net.minecraft.world.item.ItemStack.EMPTY,first.cursor().copyWithCount(4),net.minecraft.world.item.ItemStack.EMPTY));
        var stack=CardItems.unwrap(single);check(CardItems.card(stack),"One occupied stack did not unwrap");equal(4,stack.getCount());
        var two=CardItems.emptyDeck();CardItems.write(two,List.of(first.cursor().copyWithCount(4),first.cursor().copy()));check(CardItems.unwrap(two)==two,"Two occupied stacks were collapsed");
        var empty=CardItems.emptyDeck();check(CardItems.unwrap(empty)==empty,"Empty deck was deleted");
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void deck_right_click_extracts_whole_stacks_and_unwraps_cursor(GameTestHelper helper){
        var player=player(helper,"DeckRightClick");player.getInventory().clearContent();player.containerMenu=player.inventoryMenu;
        var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var a=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:angry_pig"),rules).copyWithCount(4);
        var b=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:archer"),rules).copyWithCount(2);
        var c=CardItems.card(new CardCollection.Copy(UUID.randomUUID(),"tobattle:basic_energy"),rules);
        var deck=CardItems.emptyDeck();CardItems.write(deck,List.of(a,b,c));player.getInventory().setItem(0,deck);var menu=player.containerMenu;
        var before=inventoryQuantities(List.of(deck));menu.clicked(36,1,net.minecraft.world.inventory.ClickType.PICKUP,player);
        equal(1,menu.getCarried().getCount());equal("tobattle:basic_energy",CardItems.face(menu.getCarried()).definition());
        check(CardItems.deck(player.getInventory().getItem(0)),"Deck with two stacks collapsed");
        menu.clicked(37,0,net.minecraft.world.inventory.ClickType.PICKUP,player);
        menu.clicked(36,0,net.minecraft.world.inventory.ClickType.PICKUP,player);check(CardItems.deck(menu.getCarried()),"Deck did not enter cursor");
        menu.clicked(38,1,net.minecraft.world.inventory.ClickType.PICKUP,player);
        equal(2,player.getInventory().getItem(2).getCount());equal("tobattle:archer",CardItems.face(player.getInventory().getItem(2)).definition());
        check(CardItems.card(menu.getCarried()),"Cursor deck did not unwrap its final stack");equal(4,menu.getCarried().getCount());
        var after=new ArrayList<>(player.getInventory().items);after.add(menu.getCarried());equal(before,inventoryQuantities(after));
        helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void tooltip_refresh_rebases_external_edits_but_rejects_another_deck(GameTestHelper helper){
        var player=player(helper,"DeckLiveRefresh");player.getInventory().clearContent();player.containerMenu=player.inventoryMenu;
        var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var deck=CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules);player.getInventory().setItem(0,deck);
        var parent=player.containerMenu;var token=UUID.randomUUID();int menu=parent.containerId;var before=inventoryQuantities(List.of(deck));
        var open=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,menu,36,0,0,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY));
        check(open.accepted(),"Live session open failed");var identity=CardItems.identity(deck);check(!identity.isEmpty(),"Deck lacks stable identity");
        parent.clicked(36,1,net.minecraft.world.inventory.ClickType.PICKUP,player);var extracted=parent.getCarried().copy();check(!extracted.isEmpty(),"Direct right-click extracted nothing");
        int hole=CardItems.slots(deck).size()-1;
        var refreshed=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,menu,36,1,1,hole,0,false,extracted,extracted));
        check(CardItems.slots(deck).get(hole).isEmpty(),"Stale click modified the slot");
        check(refreshed.accepted(),"Direct edit invalidated existing tooltip token");equal(identity,CardItems.identity(refreshed.deck()));
        equal(CardItems.count(CardItems.slots(deck)),CardItems.count(CardItems.slots(refreshed.deck())));
        var returned=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,menu,36,2,1,hole,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY));
        check(returned.accepted(),"Rebased slots cannot accept extracted stack");check(parent.getCarried().isEmpty(),"Rebased insertion left a cursor copy");equal(before,inventoryQuantities(player.getInventory().items));
        var replacement=deck.copy();parent.getSlot(36).set(replacement);
        var copied=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,menu,36,3,3,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY));
        check(copied.accepted(),"Same identified deck was rejected after vanilla stack replacement");
        parent.getSlot(36).set(CardItems.emptyDeck());
        var rejected=com.ktkps.tobattle.server.DeckTooltipSessions.execute(player,new com.ktkps.tobattle.network.CardInventoryNetwork.Input(token,menu,36,4,3,-1,0,false,net.minecraft.world.item.ItemStack.EMPTY,net.minecraft.world.item.ItemStack.EMPTY));
        check(!rejected.accepted(),"Pinned session retargeted a different deck");helper.succeed();
    }
    @GameTest(template="empty",templateNamespace="tobattle_acceptance",timeoutTicks=200)
    public static void held_deck_use_is_read_only_and_does_not_deposit(GameTestHelper helper){
        var player=player(helper,"HeldDeckInspection");var rules=com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules();
        var deck=CollectionItems.stack(worldDeck(helper).piles().getFirst(),rules);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,deck);
        var before=deck.copy();var collection=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);
        deck.getItem().use(player.level(),player,net.minecraft.world.InteractionHand.MAIN_HAND);
        check(net.minecraft.world.item.ItemStack.matches(before,player.getMainHandItem()),"Inspection changed held deck ownership");equal(collection,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));helper.succeed();
    }
    private static void equipPlayerDeck(GameTestHelper helper,ServerPlayer player){
        player.getInventory().setItem(8,CollectionItems.stack(worldDeck(helper).piles().getFirst(),com.ktkps.tobattle.server.ServerContent.current(helper.getLevel().getServer()).collection().rules()));
    }
    private static Map<String,Integer> quantities(List<CardCollection.Copy> copies){
        var result=new TreeMap<String,Integer>();copies.forEach(c->result.merge(c.definition()+"/"+c.finish(),1,Integer::sum));return result;
    }
    private static Map<String,Integer> inventoryQuantities(List<net.minecraft.world.item.ItemStack> stacks){
        var result=new TreeMap<String,Integer>();
        for(var stack:stacks){
            if(CardItems.card(stack)){var copy=CardItems.face(stack);result.merge(copy.definition()+"/"+copy.finish(),stack.getCount(),Integer::sum);}
            else if(CardItems.deck(stack)){var pile=CardItems.pile(stack);if(pile!=null)quantities(pile.cards()).forEach((key,value)->result.merge(key,value,Integer::sum));}
        }
        return result;
    }
    private static void nestedClick(ServerPlayer player,net.minecraft.world.inventory.AbstractContainerMenu parent,int host,int inner,int button){
        var deck=parent.getSlot(host).getItem();var menu=new DeckTransferMenu(4,player.getInventory(),0,CardItems.MAX_SLOTS,deck);
        menu.setCarried(parent.getCarried());parent.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
        menu.clicked(inner,button,net.minecraft.world.inventory.ClickType.PICKUP,player);
        parent.setCarried(menu.getCarried());menu.setCarried(net.minecraft.world.item.ItemStack.EMPTY);
    }
}
