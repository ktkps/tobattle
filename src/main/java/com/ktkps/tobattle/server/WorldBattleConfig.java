package com.ktkps.tobattle.server;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WorldBattleConfig {
    public enum DeckRetention { DROP_ALL, KEEP_ALL, KEEP_ONE_PLAYABLE }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MOB_LOOT_ROLLS;
    public static final ModConfigSpec.BooleanValue WORLD_BOOSTERS;
    public static final ModConfigSpec.IntValue BOOSTER_TERRITORY_CHUNKS;
    public static final ModConfigSpec.ConfigValue<String> WORLD_BOOSTER,BOSS_BOOSTER;
    public static final ModConfigSpec.EnumValue<DeckRetention> DECK_RETENTION;
    public static final ModConfigSpec.BooleanValue KEEP_CARDS;
    public static final ModConfigSpec.BooleanValue KEEP_BOOSTERS;
    static {
        var builder = new ModConfigSpec.Builder();
        MOB_LOOT_ROLLS = builder.comment("Total loot-table rolls for non-boss mobs killed by a card battle. Equipment and XP are not multiplied.")
                .defineInRange("mobLootRolls", 4, 1, 64);
        WORLD_BOOSTERS=builder.comment("Assign booster rewards to eligible world spawns. Does not change mob despawning.").define("worldBoosters",true);
        BOOSTER_TERRITORY_CHUNKS=builder.comment("Side length of a booster territory in chunks. Independent seeded deadlines occur every 20–60 minutes of server world time.").defineInRange("boosterTerritoryChunks",4,1,64);
        WORLD_BOOSTER=builder.comment("Datapack booster definition carried by ordinary eligible mobs.").define("worldBooster","tobattle:standard",v->v instanceof String id&&net.minecraft.resources.ResourceLocation.tryParse(id)!=null);
        BOSS_BOOSTER=builder.comment("Datapack booster definition guaranteed on eligible bosses, independently of territory rights.").define("bossBooster","tobattle:boss",v->v instanceof String id&&net.minecraft.resources.ResourceLocation.tryParse(id)!=null);
        builder.comment("ToBattle items retained on player death when Minecraft keepInventory is false.").push("deathRetention");
        DECK_RETENTION = builder.comment("KEEP_ONE_PLAYABLE retains one random battle-eligible hotbar deck, if any. All other ToBattle items drop in this mode.")
                .defineEnum("decks", DeckRetention.KEEP_ALL);
        KEEP_CARDS = builder.comment("Retain standalone cards. Ignored in KEEP_ONE_PLAYABLE mode.").define("keepCards", true);
        KEEP_BOOSTERS = builder.comment("Retain boosters. Ignored in KEEP_ONE_PLAYABLE mode.").define("keepBoosters", true);
        builder.pop();
        SPEC = builder.build();
    }
    private WorldBattleConfig() {}
}
