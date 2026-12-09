package com.ktkps.tobattle.server;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** Durable terminal outcomes: disconnects and restarts cannot erase a result awaiting confirmation. */
public final class WorldBattleResults extends SavedData {
    public record Pending(UUID battle, float health, UUID opponent, boolean surrender, long due,boolean opponentPlayer,String opponentName,String opponentType,String opponentDisplayName,String booster,float strikeDamage) {
        public Pending(UUID battle,float health,UUID opponent,boolean surrender,long due,boolean opponentPlayer,String opponentName,String opponentType,String opponentDisplayName){this(battle,health,opponent,surrender,due,opponentPlayer,opponentName,opponentType,opponentDisplayName,"",1);}
        public Pending(UUID battle,float health,UUID opponent,boolean surrender,long due,boolean opponentPlayer,String opponentName){this(battle,health,opponent,surrender,due,opponentPlayer,opponentName,"","");}
        public Pending(UUID battle,float health,UUID opponent,boolean surrender,long due){this(battle,health,opponent,surrender,due,false,"");}
        public Pending {
            Objects.requireNonNull(booster);if(booster.length()>256||!Float.isFinite(strikeDamage)||strikeDamage<0)throw new IllegalArgumentException("Invalid terminal reward/strike");
            Objects.requireNonNull(battle); Objects.requireNonNull(opponent);Objects.requireNonNull(opponentName);Objects.requireNonNull(opponentType);Objects.requireNonNull(opponentDisplayName);
            if(opponentType.length()>256||opponentDisplayName.length()>8192)throw new IllegalArgumentException("Invalid opponent identity");
            if(opponentPlayer&&(opponentName.isBlank()||opponentName.length()>16))throw new IllegalArgumentException("Invalid opponent profile");
            if (!Float.isFinite(health) || health < 0) throw new IllegalArgumentException("Invalid world health");
        }
    }
    private final Map<UUID, Pending> pending = new HashMap<>();
    public static WorldBattleResults get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(WorldBattleResults::new, WorldBattleResults::load), "tobattle_world_results");
    }
    public Pending get(UUID participant) { return pending.get(participant); }
    public Map<UUID, Pending> all() { return Map.copyOf(pending); }
    public void put(UUID participant, Pending result) { pending.put(participant, result); setDirty(); }
    public void remove(UUID participant) { if (pending.remove(participant) != null) setDirty(); }
    public void confirm(UUID battle) {
        pending.replaceAll((id, result) -> result.battle().equals(battle)
                ? new Pending(result.battle(), result.health(), result.opponent(), result.surrender(), 0,result.opponentPlayer(),result.opponentName(),result.opponentType(),result.opponentDisplayName(),result.booster(),result.strikeDamage()) : result);
        setDirty();
    }
    public static WorldBattleResults load(CompoundTag root, HolderLookup.Provider provider) {
        if (root.getInt("schema") != 1&&root.getInt("schema")!=2) throw new IllegalArgumentException("Unsupported world results schema");
        var data = new WorldBattleResults();
        for (Tag raw : root.getList("results", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            data.pending.put(entry.getUUID("participant"), new Pending(entry.getUUID("battle"), entry.getFloat("health"),
                    entry.getUUID("opponent"), entry.getBoolean("surrender"), entry.getLong("due"),entry.getBoolean("opponent_player"),entry.getString("opponent_name"),entry.getString("opponent_type"),entry.getString("opponent_display_name"),entry.getString("booster"),entry.contains("strike_damage")?entry.getFloat("strike_damage"):1));
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        root.putInt("schema", 2); var results = new ListTag();
        pending.forEach((id, result) -> {
            var entry = new CompoundTag(); entry.putUUID("participant", id); entry.putUUID("battle", result.battle());
            entry.putFloat("health", result.health()); entry.putUUID("opponent", result.opponent());
            entry.putBoolean("opponent_player",result.opponentPlayer());entry.putString("opponent_name",result.opponentName());
            entry.putString("opponent_type",result.opponentType());entry.putString("opponent_display_name",result.opponentDisplayName());
            entry.putString("booster",result.booster());entry.putFloat("strike_damage",result.strikeDamage());
            entry.putBoolean("surrender", result.surrender()); entry.putLong("due", result.due()); results.add(entry);
        });
        root.put("results", results); return root;
    }
}
