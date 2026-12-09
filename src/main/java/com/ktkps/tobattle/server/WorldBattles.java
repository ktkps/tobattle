package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.content.CollectionContent;
import com.ktkps.tobattle.core.*;
import com.ktkps.tobattle.scripting.LuaEffectRuntime;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.*;
import java.util.*;

/** Owns the Minecraft transaction around a battle, never its card rules or an alternative command path. */
public final class WorldBattles {
    private static final String HOLD = "tobattle:world_battle_hold";
    private static final long RESULT_DELAY = 60_000;
    private static final int POST_BATTLE_HIDDEN_TICKS = 100;
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("tobattle:bosses"));
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(WorldBattles.class);
    private static final Map<MinecraftServer, Store> SERVERS = new WeakHashMap<>();
    private static final class Store {
        final Map<UUID, Match> matches = new HashMap<>();
        final Map<UUID, Frozen> frozen = new HashMap<>();
        final Map<UUID,Long> hiddenUntil = new HashMap<>();
        final Set<UUID> resolving = new HashSet<>();
        final Set<UUID> missingCredit = new HashSet<>();
        final Map<UUID, net.minecraft.resources.ResourceKey<LootTable>> loot = new HashMap<>();
    }
    private static Store store(MinecraftServer server) { return SERVERS.computeIfAbsent(server, ignored -> new Store()); }
    private WorldBattles() {}

    private static final class Frozen {
        final LivingEntity entity;
        final Vec3 position;
        final float healthDebt;
        final int fire, air;
        Frozen(LivingEntity entity) {
            this.entity = entity; position = entity.position();
            healthDebt = (float)Math.ceil(entity.getHealth()) - entity.getHealth();
            fire = entity.getRemainingFireTicks(); air = entity.getAirSupply();
            if (!entity.getPersistentData().contains(HOLD)) {
                var original = new CompoundTag(); original.putBoolean("gravity", entity.isNoGravity());
                if (entity instanceof Mob mob) original.putBoolean("no_ai", mob.isNoAi());
                entity.getPersistentData().put(HOLD, original);
            }
            entity.stopRiding(); entity.ejectPassengers(); entity.setNoGravity(true);
            if (entity instanceof Mob mob) { mob.setNoAi(true); mob.setTarget(null); mob.getNavigation().stop(); }
            maintain();
        }
        void maintain() {
            entity.setDeltaMovement(Vec3.ZERO); entity.fallDistance = 0;
            entity.setRemainingFireTicks(fire); entity.setAirSupply(air);
            if (entity.position().distanceToSqr(position) > .000001) {
                if (entity instanceof ServerPlayer player) player.connection.teleport(position.x, position.y, position.z, player.getYRot(), player.getXRot());
                else entity.teleportTo(position.x, position.y, position.z);
            }
        }
        float result(int heroHealth) { return heroHealth <= 0 ? 0 : Math.min(entity.getMaxHealth(), Math.max(.001f, heroHealth - healthDebt)); }
    }
    private static void restore(LivingEntity entity) {
        if (!entity.getPersistentData().contains(HOLD)) return;
        var original = entity.getPersistentData().getCompound(HOLD);
        entity.setNoGravity(original.getBoolean("gravity"));
        if (entity instanceof Mob mob) mob.setNoAi(original.getBoolean("no_ai"));
        entity.setDeltaMovement(Vec3.ZERO); entity.fallDistance = 0; entity.getPersistentData().remove(HOLD);
    }

    private static final class Match implements BattleSessions.WorldBinding {
        final MinecraftServer server;
        final Battle battle;
        final List<Frozen> members;
        boolean finished, closed;
        long due;
        Match(MinecraftServer server, Battle battle, LivingEntity first, LivingEntity second) {
            this.server = server; this.battle = battle; members = List.of(new Frozen(first), new Frozen(second));
            for (var member : members) { store(server).frozen.put(member.entity.getUUID(), member); store(server).matches.put(member.entity.getUUID(), this); }
        }
        public String name(UUID id) { return members.stream().filter(m -> m.entity.getUUID().equals(id)).findFirst().orElseThrow().entity.getDisplayName().getString(); }
        public void finished(Battle battle) {
            if (finished || closed) return;
            if (battle.view(members.getFirst().entity.getUUID()).stage() == Battle.Stage.FAULTED) { abort(); BattleSessions.closeWorld(server, members.getFirst().entity.getUUID()); return; }
            finished = true; due = System.currentTimeMillis() + RESULT_DELAY;
            var results = WorldBattleResults.get(server);
            for (int i = 0; i < 2; i++) {
                var member = members.get(i); var opponent = members.get(1 - i);
                boolean surrendered = battle.endingReason().equals("SURRENDER") && !member.entity.getUUID().equals(battle.view(member.entity.getUUID()).winner());
                var view = battle.view(member.entity.getUUID());
                String booster=member.entity instanceof Mob&&member.entity.hasData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER)&&opponent.entity instanceof ServerPlayer&&opponent.entity.getUUID().equals(view.winner())&&!view.draw()?member.entity.getData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER):"";
                results.put(member.entity.getUUID(), new WorldBattleResults.Pending(view.id(), member.result(battle.heroHealth(member.entity.getUUID())), opponent.entity.getUUID(), surrendered, due,opponent.entity instanceof ServerPlayer,opponent.entity instanceof ServerPlayer player?player.getGameProfile().getName():"",BuiltInRegistries.ENTITY_TYPE.getKey(opponent.entity.getType()).toString(),net.minecraft.network.chat.Component.Serializer.toJson(opponent.entity.getDisplayName(),server.registryAccess()),booster,SurrenderStrike.damage(opponent.entity)));
                if(!booster.isEmpty())member.entity.setData(com.ktkps.tobattle.booster.BoosterCarriers.BOOSTER,"");
            }
        }
        public void acknowledge() {
            if (!finished || closed) return;
            due = 0; WorldBattleResults.get(server).confirm(battle.view(members.getFirst().entity.getUUID()).id()); complete(System.currentTimeMillis());
        }
        public void tick(Battle battle) {tickAt(System.currentTimeMillis());}
        void tickAt(long now) {
            if (closed) return;
            for (var member : members) if (member.entity.isRemoved() && !(member.entity instanceof ServerPlayer)) BattleSessions.disconnected(member.entity);
            var stage = battle.view(members.getFirst().entity.getUUID()).stage();
            if (stage == Battle.Stage.FINISHED || stage == Battle.Stage.FAULTED) finished(battle);
            if (finished && now >= due) complete(now);
        }
        private void complete(long now) {
            if (closed) return;
            closed = true;
            // Capture both results before applying either death; neither callback can apply the match twice.
            for (var member : members) apply(server, member.entity.getUUID(),now);
            release(); BattleSessions.closeWorld(server, members.getFirst().entity.getUUID());
        }
        private void release() {
            for (var member : members) {
                store(server).matches.remove(member.entity.getUUID(), this);
                var frozen = store(server).frozen.remove(member.entity.getUUID());
                if (frozen != null) restore(frozen.entity);
                if(member.entity instanceof ServerPlayer player)protectAfterBattle(player);
            }
        }
        public void abort() { if (!closed) { closed = true; release(); } }
    }

    private record Deck(Battle.CardPrint hero, List<Battle.CardPrint> cards) {}
    private static Deck deck(LivingEntity entity, CollectionContent content) {
        CardCollection.Pile pile;
        if (entity instanceof ServerPlayer player) {
            pile=InventoryDecks.active(player,content.rules());
        } else if (entity instanceof Mob) {
            var workspace = CollectionPersistence.MobCollectionsData.get(entity.getServer()).workspace(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()).revalidate(content.rules(), content.battle());
            var collection=CardCollection.restore(content.rules(),workspace.table());
            var active=collection.snapshot().active();
            pile=active==null?null:collection.snapshot().piles().stream().filter(p->p.id().equals(active)).findFirst().orElse(null);
        } else return null;
        if(pile==null)return null;
        String starting=content.rules().startingHero(pile.cards().stream().map(CardCollection.Copy::definition).toList());
        return new Deck(pile.cards().stream().filter(c->c.definition().equals(starting)).findFirst().orElseThrow().print(),pile.cards().stream().filter(c->!c.definition().equals(starting)).map(CardCollection.Copy::print).toList());
    }
    private static Battle.Participant participant(LivingEntity entity, Deck deck) {
        return new Battle.Participant(entity.getUUID(), deck.hero(), deck.cards(),
                new Battle.HeroVitals((int)Math.ceil(entity.getHealth()), (int)Math.ceil(entity.getMaxHealth())), entity.getDisplayName().getString(),snapshotAttributes(entity));
    }
    /** Server-only host snapshot: registry IDs and effective values, including attributes supplied by other mods. */
    public static Map<String,Double> snapshotAttributes(LivingEntity entity) {
        var snapshot=new TreeMap<String,Double>();
        BuiltInRegistries.ATTRIBUTE.holders().forEach(attribute -> {
            if(entity.getAttributes().hasAttribute(attribute))
                snapshot.put(attribute.key().location().toString(),entity.getAttributeValue(attribute));
        });
        return Map.copyOf(snapshot);
    }
    public static boolean isolated(LivingEntity entity) {
        return entity.getServer() != null && (store(entity.getServer()).matches.containsKey(entity.getUUID()) || WorldBattleResults.get(entity.getServer()).get(entity.getUUID()) != null);
    }
    /** Mob perception only; post-battle grace never freezes the player or grants damage immunity. */
    public static boolean hiddenFromMobs(ServerPlayer player){
        return hiddenFromMobs(player,player.server.getTickCount());
    }
    public static boolean hiddenFromMobs(ServerPlayer player,long tick){
        return isolated(player)||tick<store(player.server).hiddenUntil.getOrDefault(player.getUUID(),Long.MIN_VALUE);
    }
    private static void protectAfterBattle(ServerPlayer player){
        store(player.server).hiddenUntil.put(player.getUUID(),(long)player.server.getTickCount()+POST_BATTLE_HIDDEN_TICKS);
    }
    private static boolean protectedFromMobs(LivingEntity entity){
        return entity instanceof ServerPlayer player?hiddenFromMobs(player):isolated(entity);
    }
    private static void clearProtectedTargets(Mob mob){
        if(mob.getTarget()!=null&&protectedFromMobs(mob.getTarget()))mob.setTarget(null);
        var key=net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET;
        var brain=mob.getBrain();
        if(brain.hasMemoryValue(key)&&brain.getMemory(key).orElse(null) instanceof LivingEntity target&&protectedFromMobs(target))brain.eraseMemory(key);
    }
    private static LivingEntity attacker(DamageSource source) {
        if (source.getEntity() instanceof LivingEntity living) return living;
        return source.getDirectEntity() instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity living ? living : null;
    }
    public static boolean intercept(LivingEntity target, LivingEntity actor) {
        if (target.level().isClientSide || store(target.getServer()).resolving.contains(target.getUUID())) return false;
        if (isolated(target) || actor != null && isolated(actor)) return true;
        // The grace period prevents a mob from immediately reopening a battle after the
        // result screen closes. Let its ordinary hit resolve; this is not damage immunity.
        if (actor instanceof Mob && target instanceof ServerPlayer player && hiddenFromMobs(player)) return false;
        if (actor == null || actor == target || actor.getServer() != target.getServer() || !actor.isAlive() || !target.isAlive()
                || !(actor instanceof ServerPlayer || target instanceof ServerPlayer) || BattleSessions.contains(actor) || BattleSessions.contains(target)) return false;
        try {
            var content = ServerContent.current(target.getServer()).collection();
            var first = deck(actor, content); var second = deck(target, content);
            if (first == null || second == null) return false;
            var runtime = new LuaEffectRuntime();
            var battle = new Battle(content.battle(), runtime, participant(actor, first), participant(target, second));
            var match = new Match(target.getServer(), battle, actor, target);
            try { BattleSessions.start(battle, actor, target, match); }
            catch (RuntimeException failure) { match.abort(); battle.close(); throw failure; }
            return true;
        } catch (RuntimeException failure) {
            LOGGER.error("Could not start Minecraft card battle", failure); return false;
        }
    }

    private static LivingEntity battleTarget(Entity hit) {
        Entity target = hit instanceof PartEntity<?> part ? part.getParent() : hit;
        return target instanceof LivingEntity living ? living : null;
    }

    public static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var target = battleTarget(event.getTarget());
            if (target != null && intercept(target, player)) event.setCanceled(true);
        }
    }
    public static void incoming(LivingIncomingDamageEvent event) {
        if (!event.getEntity().level().isClientSide && intercept(event.getEntity(), attacker(event.getSource()))) event.setCanceled(true);
    }
    public static void projectile(ProjectileImpactEvent event) {
        if (event.getProjectile().level().isClientSide || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        var target = battleTarget(hit.getEntity());
        if (target != null && intercept(target, event.getProjectile().getOwner() instanceof LivingEntity owner ? owner : null)) {
            event.setCanceled(true); event.getProjectile().discard();
        }
    }
    public static void visibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getLookingEntity() instanceof Mob && protectedFromMobs(event.getEntity())) event.modifyVisibility(0);
    }
    public static void target(LivingChangeTargetEvent event) {
        if (!event.getEntity().level().isClientSide && event.getNewAboutToBeSetTarget()!=null && protectedFromMobs(event.getNewAboutToBeSetTarget())) event.setNewAboutToBeSetTarget(null);
    }
    public static void heal(LivingHealEvent event) { if (isolated(event.getEntity())) event.setCanceled(true); }
    public static void knockback(LivingKnockBackEvent event) { if (isolated(event.getEntity())) event.setCanceled(true); }
    public static void teleport(EntityTeleportEvent event) { if (event.getEntity() instanceof LivingEntity living && isolated(living)) event.setCanceled(true); }
    public static void dimension(EntityTravelToDimensionEvent event) { if (event.getEntity() instanceof LivingEntity living && isolated(living)) event.setCanceled(true); }
    public static void mount(EntityMountEvent event) {
        if(event.isMounting()&&(event.getEntityMounting() instanceof LivingEntity rider&&isolated(rider)||event.getEntityBeingMounted() instanceof LivingEntity mount&&isolated(mount)))event.setCanceled(true);
    }
    public static void beforeTick(EntityTickEvent.Pre event) {
        if(event.getEntity() instanceof Mob mob&&!mob.level().isClientSide)clearProtectedTargets(mob);
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide && isolated(living)) {
            store(living.getServer()).frozen.computeIfAbsent(living.getUUID(), id -> new Frozen(living)).maintain();
            if (living instanceof Mob) event.setCanceled(true);
        }
    }
    public static void afterTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide) {
            var frozen = store(living.getServer()).frozen.get(living.getUUID()); if (frozen != null) frozen.maintain();
        }
    }
    public static void joined(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide && event.getEntity() instanceof LivingEntity living && living.getServer().overworld() != null) {
            restore(living); // A saved NoAI flag must never strand a mob after an interrupted server.
            if (isolated(living)) {
                store(living.getServer()).frozen.put(living.getUUID(), new Frozen(living)); apply(living.getServer(), living.getUUID(),System.currentTimeMillis());
            }
        }
    }
    private static LivingEntity find(MinecraftServer server, UUID id) {
        var player = server.getPlayerList().getPlayer(id); if (player != null) return player;
        for (var level : server.getAllLevels()) if (level.getEntity(id) instanceof LivingEntity living) return living;
        var frozen = store(server).frozen.get(id); if(frozen!=null&&!frozen.entity.isRemoved())return frozen.entity;
        var match=store(server).matches.get(id);
        return match==null?null:match.members.stream().map(member->member.entity).filter(entity->entity.getUUID().equals(id)&&!entity.isRemoved()).findFirst().orElse(null);
    }
    private static void apply(MinecraftServer server, UUID id,long now) {
        var results = WorldBattleResults.get(server); var result = results.get(id);
        if (result == null || now < result.due()) return;
        LivingEntity victim = find(server, id); if (victim == null) return; // Offline/unloaded participants retain their durable outcome.
        LivingEntity opponent = find(server, result.opponent());
        var sourceMatch=store(server).matches.get(result.opponent());
        if(opponent==null&&sourceMatch!=null)opponent=sourceMatch.members.stream().map(member->member.entity).filter(entity->entity.getUUID().equals(result.opponent())).findFirst().orElse(null);
        boolean offlineCredit=false;
        if((result.health()<=0||result.surrender())&&opponent==null&&result.opponentPlayer()){
            // Restore an offline player's vanilla stats/advancements and inventory for the kill context only.
            // This actor is never registered as an online player or spawned in the world.
            var profile=new com.mojang.authlib.GameProfile(result.opponent(),result.opponentName());
            var credit=new ServerPlayer(server,(ServerLevel)victim.level(),profile,net.minecraft.server.level.ClientInformation.createDefault());
            credit.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(server,new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),credit,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false));
            server.getPlayerList().load(credit);opponent=credit;offlineCredit=true;
        }
        if((result.health()<=0||result.surrender())&&opponent==null&&!result.opponentType().isEmpty()){
            var type=BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(result.opponentType())).orElse(null);
            // A detached kill-context entity is never spawned or ticked. Its identity survives
            // chunk unload, removal of the winning mob and delayed application after restart.
            var context=type==null?null:type.create(victim.level());
            if(context instanceof LivingEntity living){
                living.setUUID(result.opponent());
                if(!result.opponentDisplayName().isEmpty())living.setCustomName(net.minecraft.network.chat.Component.Serializer.fromJson(result.opponentDisplayName(),server.registryAccess()));
                opponent=living;
            }
        }
        if(result.health()<=0&&opponent==null){
            if(store(server).missingCredit.add(id))LOGGER.warn("Deferring battle death for {}: opponent {} cannot be resolved",id,result.opponent());
            return;
        }
        store(server).missingCredit.remove(id);
        results.remove(id); // Remove before callbacks to prevent duplicate application through reentrant events.
        WorldBoosterRewards.award(victim, result.booster(), result.health() <= 0);
        restore(victim); store(server).frozen.remove(id);
        if(victim instanceof ServerPlayer player&&!store(server).matches.containsKey(id))protectAfterBattle(player);
        if (result.surrender()) {
            try {NeoForge.EVENT_BUS.post(new WorldBattleSurrenderEvent(result.battle(), id, result.opponent()));}
            catch(RuntimeException failure){LOGGER.error("Surrender penalty callback failed for {}",result.battle(),failure);}
        }
        if (!victim.isAlive()) return;
        if (result.health() > 0){
            victim.setHealth(Math.min(victim.getMaxHealth(), result.health()));
            if(result.surrender()&&victim instanceof ServerPlayer player){store(server).resolving.add(id);try{SurrenderStrike.apply(player,opponent,result.strikeDamage());}finally{store(server).resolving.remove(id);}}
        }
        else {
            var source = new DamageSource(victim.damageSources().genericKill().typeHolder(), opponent){
                @Override public net.minecraft.network.chat.Component getLocalizedDeathMessage(LivingEntity deceased){
                    // Keep the terminal-result bypass flags, but let vanilla format the
                    // attacker's name and named weapon for both chat and the death screen.
                    if(getEntity() instanceof net.minecraft.world.entity.player.Player player)return deceased.damageSources().playerAttack(player).getLocalizedDeathMessage(deceased);
                    if(getEntity() instanceof LivingEntity living)return deceased.damageSources().mobAttack(living).getLocalizedDeathMessage(deceased);
                    return super.getLocalizedDeathMessage(deceased);
                }
            };
            if (opponent != null) victim.setLastHurtByMob(opponent);
            // getKillCredit prioritizes lastHurtByPlayer; a stale pre-battle player must
            // not steal a mob opponent's kill.
            victim.setLastHurtByPlayer(opponent instanceof net.minecraft.world.entity.player.Player player?player:null);
            store(server).resolving.add(id);
            if (victim instanceof Mob && !victim.getType().is(BOSSES)) store(server).loot.put(id, victim.getLootTable());
            try { victim.invulnerableTime = 0; victim.hurt(source, Float.MAX_VALUE); }
            finally { store(server).resolving.remove(id); store(server).loot.remove(id); }
            if(opponent instanceof ServerPlayer player&&(player.isRemoved()||offlineCredit)){player.getStats().save();player.getAdvancements().save();}
        }
    }
    /** Awards the regular datapack advancement when a pig kills a player during a tabletop match. */
    public static void pigDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !BattleSessions.contains(player)
                || !(event.getSource().getEntity() instanceof net.minecraft.world.entity.animal.Pig)) return;
        var advancement = player.server.getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tobattle", "nasvinjachilsya"));
        if (advancement != null) player.getAdvancements().award(advancement, "pig_death_in_battle");
    }

    public static void drops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        var key = store(level.getServer()).loot.get(mob.getUUID()); if (key == null) return;
        var source = event.getSource();
        var builder = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, mob).withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, source).withOptionalParameter(LootContextParams.ATTACKING_ENTITY, source.getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, source.getDirectEntity());
        if (source.getEntity() instanceof ServerPlayer player) builder.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player).withLuck(player.getLuck());
        var params = builder.create(LootContextParamSets.ENTITY); var table = level.getServer().reloadableRegistries().getLootTable(key);
        for (int roll = 1; roll < WorldBattleConfig.MOB_LOOT_ROLLS.get(); roll++) table.getRandomItems(params, 0,
                stack -> event.getDrops().add(new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), stack)));
    }
    public static void tick(ServerTickEvent.Post event) {
        advance(event.getServer(),System.currentTimeMillis());
    }
    /** Server clock input, also used by deterministic lifecycle tests without waiting a real minute. */
    public static void advance(MinecraftServer server,long now) {
        store(server).hiddenUntil.entrySet().removeIf(entry->entry.getValue()<=server.getTickCount());
        for (var match : Set.copyOf(store(server).matches.values())) match.tickAt(now);
        for (UUID id : WorldBattleResults.get(server).all().keySet()) apply(server, id,now);
        for (var frozen : List.copyOf(store(server).frozen.values())) if (!isolated(frozen.entity)) { restore(frozen.entity); store(server).frozen.remove(frozen.entity.getUUID()); }
    }
    public static void stopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        for (var match : Set.copyOf(store(event.getServer()).matches.values())) match.abort();
        for (var frozen : store(event.getServer()).frozen.values()) restore(frozen.entity);
        SERVERS.remove(event.getServer());
    }
}
