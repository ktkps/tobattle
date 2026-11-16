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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
                player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            var collection=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER);equal(5,collection.piles().stream().mapToInt(p->p.cards().size()).sum());
            equal(opened,com.ktkps.tobattle.server.BoosterOpenings.open(player,start.token()));equal(collection,player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
            var saved=player.saveWithoutId(new net.minecraft.nbt.CompoundTag());var restored=player(helper,"BoosterRestore");restored.load(saved);
            equal(opened,com.ktkps.tobattle.server.BoosterOpenings.open(restored,start.token()));equal(collection,restored.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER));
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
            var piles=player.getData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER).piles();equal(1,piles.size());equal(deck.cards().size(),piles.getFirst().cards().size());check(!piles.getFirst().name().isBlank(),"Deck name lost");
        }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}
        finally{player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,old);player.setData(com.ktkps.tobattle.server.BoosterOpenings.RECEIPTS.get(),oldLedger);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,oldItem);}
        helper.succeed();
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
        check(root.getChild("collection").canUse(source), "Collection requires operator permission");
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
        var stack = com.ktkps.tobattle.collection.CollectionItems.stack(pile);
        var ops = first.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var tag = net.minecraft.world.item.ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
        var restoredStack = net.minecraft.world.item.ItemStack.CODEC.parse(ops, tag).getOrThrow();
        equal(pile, restoredStack.get(com.ktkps.tobattle.collection.CollectionItems.CONTENTS.get()));
        equal(1, restoredStack.getMaxStackSize()); helper.succeed();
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
            var issued=player.getInventory().getItem(0).get(com.ktkps.tobattle.collection.CollectionItems.CONTENTS.get());equal(List.of(copy),issued.cards());
            equal(definition.cards().size()-1,data.workspace(entity).table().piles().getFirst().cards().size());
            player.getInventory().setItem(1,net.minecraft.world.item.ItemStack.EMPTY);
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.EXPORT,deck.id(),null,"");
            check(data.workspace(entity).table().piles().isEmpty(),"Whole deck export did not remove source");
            var exported=player.getInventory().getItem(1).get(com.ktkps.tobattle.collection.CollectionItems.CONTENTS.get());equal(deck.id(),exported.id());
            collectionCommand(player,session,data.workspace(entity).table(),com.ktkps.tobattle.network.CollectionProtocol.Action.SELECT_MOB,null,null,"");
            check(editors.get(player.getUUID()).entity().isEmpty(),"Return to grid did not clear selection");equal(null,editors.owner(entity));
        } finally {editors.release(player.getUUID());data.commit(entity,previous);}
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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            player.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            first.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));second.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
            victim.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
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
        first.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));second.setData(com.ktkps.tobattle.server.CollectionPersistence.PLAYER,worldDeck(helper));
        second.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD,2));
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
            equal(Result.APPLIED,BattleSessions.submit(second,request(battle,second,Action.SURRENDER,0)).result());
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
}
