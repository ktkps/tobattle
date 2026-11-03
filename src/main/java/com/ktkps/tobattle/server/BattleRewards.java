package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.BoosterItems;
import com.ktkps.tobattle.content.MinecraftBoosters;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Persistent world-battle progress, mob familiarity and rewards waiting for result confirmation. */
public final class BattleRewards extends SavedData {
    public static final int BASE_GOAL = 1000;
    public static final int MAX_SURRENDER_SURCHARGE = BASE_GOAL;
    public static final int MAX_POINTS_PER_BATTLE = BASE_GOAL * 5 / 2;
    private static final long COOLING_STEP_MS = 5 * 60_000L;
    private static final float MIN_MULTIPLIER = .25f;

    private static final class MobRecord {
        float fatigue; long lastWin;
        MobRecord(float fatigue, long lastWin) { this.fatigue = Math.clamp(fatigue, 0, 5); this.lastWin = Math.max(0, lastWin); }
    }
    private static final class PlayerRecord {
        int progress, surcharge;
        String nextBooster="";
        final Map<String, MobRecord> mobs = new HashMap<>();
        final Set<String> earnedAdvancements = new HashSet<>();
        final Map<UUID, List<String>> pending = new LinkedHashMap<>();
    }
    private final Map<UUID, PlayerRecord> players = new HashMap<>();
    private BattleRewards() {}

    public static BattleRewards get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(BattleRewards::new, BattleRewards::load), "tobattle_rewards");
    }

    /** Applies one terminal world-battle outcome and saves a deterministic preview for the result screen. */
    public static com.ktkps.tobattle.network.BattleRewardNetwork.Offer resolve(ServerPlayer player, UUID battle,
            boolean victory, boolean surrender, boolean draw, String mobType, float maxHealth, long now) {
        var data = get(player.server); var record = data.players.computeIfAbsent(player.getUUID(), ignored -> new PlayerRecord());
        int previousProgress = record.progress, previousGoal = BASE_GOAL + record.surcharge;
        if (surrender) record.surcharge = Math.min(MAX_SURRENDER_SURCHARGE, record.surcharge + BASE_GOAL / 10);
        if (victory && !surrender && !draw) {
            var mob = "minecraft:player".equals(mobType) ? null : record.mobs.computeIfAbsent(mobType, ignored -> new MobRecord(0, now));
            if (mob != null && now >= mob.lastWin) mob.fatigue = Math.max(0, mob.fatigue - (now - mob.lastWin) / (float)COOLING_STEP_MS);
            float multiplier = mob == null ? 1f : Math.max(MIN_MULTIPLIER, 1f - .15f * mob.fatigue);
            int points = Math.min(MAX_POINTS_PER_BATTLE, Math.max(0, Math.round(Math.max(0, maxHealth) * 10f * multiplier)));
            record.progress = Math.addExact(record.progress, points);
            if (mob != null) { mob.fatigue = Math.min(5, mob.fatigue + 1); mob.lastWin = now; }
        }
        int goal = BASE_GOAL + record.surcharge; var boosters = new ArrayList<String>();
        try {
            var catalog = BoosterService.catalog(player.server);
            var eligible = catalog.definitions().values().stream().filter(def -> def.deck() == null).map(def -> def.id()).sorted().toList();
            if(!eligible.isEmpty()){
                if(!eligible.contains(record.nextBooster))record.nextBooster=eligible.get(player.server.overworld().getRandom().nextInt(eligible.size()));
                while (record.progress >= goal && boosters.size() < 3 && !eligible.isEmpty()) {
                    record.progress -= goal; boosters.add(record.nextBooster);
                    record.nextBooster=eligible.get(player.server.overworld().getRandom().nextInt(eligible.size()));
                    record.surcharge = 0; goal = BASE_GOAL;
                }
                if (!boosters.isEmpty()) record.pending.put(battle, List.copyOf(boosters));
            }
        } catch (RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().error("Could not select battle reward for {}", player.getUUID(), failure);
        }
        data.setDirty();
        return new com.ktkps.tobattle.network.BattleRewardNetwork.Offer(battle, Math.min(previousProgress, previousGoal - 1), previousGoal,
                Math.min(record.progress, goal - 1), goal, record.surcharge, boosters.isEmpty()?record.nextBooster:boosters.getFirst(), boosters);
    }

    /** Called only at the server's existing terminal-result application boundary. */
    public static void deliver(ServerPlayer player, UUID battle) {
        var data = get(player.server); var record = data.players.get(player.getUUID());
        if (record == null) return;
        var rewards = record.pending.remove(battle); if (rewards == null || rewards.isEmpty()) return;
        for (var id : rewards) giveOrDrop(player, id);
        data.setDirty(); player.containerMenu.broadcastChanges();
    }

    /** Actual achievements reward once; silent tab roots and recipe bookkeeping do not. */
    public static void advancement(ServerPlayer player,net.minecraft.advancements.AdvancementHolder advancement) {
        var value=advancement.value();
        if(value.display().isEmpty()||value.parent().isEmpty()&&!value.display().get().shouldShowToast())return;
        var data=get(player.server);var record=data.players.computeIfAbsent(player.getUUID(),ignored->new PlayerRecord());
        String key=advancement.id().toString();if(record.earnedAdvancements.contains(key))return;
        try {
            var catalog = BoosterService.catalog(player.server);
            var eligible = catalog.definitions().values().stream().filter(def -> def.deck() == null).map(def -> def.id()).sorted().toList();
            if (eligible.isEmpty()) return;
            giveOrDrop(player, eligible.get(player.server.overworld().getRandom().nextInt(eligible.size())));
            record.earnedAdvancements.add(key);data.setDirty();
        } catch (RuntimeException failure) {
            com.mojang.logging.LogUtils.getLogger().error("Could not grant advancement booster to {}", player.getUUID(), failure);
        }
    }

    public static void advancementEarned(net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) advancement(player,event.getAdvancement());
    }

    /** Awards the regular datapack advancement when a pig kills a player during a tabletop match. */
    public static void pigDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !BattleSessions.contains(player)
                || !(event.getSource().getEntity() instanceof Pig)) return;
        var advancement = player.server.getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tobattle", "nasvinjachilsya"));
        if (advancement != null) player.getAdvancements().award(advancement, "pig_death_in_battle");
    }

    private static void giveOrDrop(ServerPlayer player, String definition) {
        var stack = new ItemStack(BoosterItems.BOOSTER.get()); stack.set(BoosterItems.DEFINITION.get(), definition);
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    public static BattleRewards load(CompoundTag root, HolderLookup.Provider provider) {
        if (root.getInt("schema") != 1) throw new IllegalArgumentException("Unsupported battle reward schema");
        var data = new BattleRewards();
        for (var raw : root.getList("players", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)raw; var record = new PlayerRecord(); record.progress = Math.max(0, entry.getInt("progress"));
            record.surcharge = Math.clamp(entry.getInt("surcharge"), 0, MAX_SURRENDER_SURCHARGE);
            record.nextBooster=entry.getString("next_booster");
            for(var id:entry.getList("earned_advancements",Tag.TAG_STRING))record.earnedAdvancements.add(id.getAsString());
            for (var mobRaw : entry.getList("mobs", Tag.TAG_COMPOUND)) { var mob = (CompoundTag)mobRaw; record.mobs.put(mob.getString("id"), new MobRecord(mob.getFloat("fatigue"), mob.getLong("last_win"))); }
            for (var rewardRaw : entry.getList("pending", Tag.TAG_COMPOUND)) {
                var reward = (CompoundTag)rewardRaw; var ids = new ArrayList<String>();
                for (var id : reward.getList("boosters", Tag.TAG_STRING)) ids.add(id.getAsString());
                if (ids.size() <= 3) record.pending.put(reward.getUUID("battle"), List.copyOf(ids));
            }
            data.players.put(entry.getUUID("player"), record);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        root.putInt("schema", 1); var entries = new ListTag();
        players.forEach((id, record) -> {
            var entry = new CompoundTag(); entry.putUUID("player", id); entry.putInt("progress", record.progress); entry.putInt("surcharge", record.surcharge);entry.putString("next_booster",record.nextBooster);
            var earned=new ListTag();record.earnedAdvancements.stream().sorted().forEach(value->earned.add(StringTag.valueOf(value)));entry.put("earned_advancements",earned);
            var mobs = new ListTag(); record.mobs.forEach((type, mob) -> { var value = new CompoundTag(); value.putString("id", type); value.putFloat("fatigue", mob.fatigue); value.putLong("last_win", mob.lastWin); mobs.add(value); }); entry.put("mobs", mobs);
            var pending = new ListTag(); record.pending.forEach((battle, ids) -> { var value = new CompoundTag(); value.putUUID("battle", battle); var boosters = new ListTag(); ids.forEach(idValue -> boosters.add(StringTag.valueOf(idValue))); value.put("boosters", boosters); pending.add(value); }); entry.put("pending", pending);
            entries.add(entry);
        });
        root.put("players", entries); return root;
    }
}
