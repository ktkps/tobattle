package com.ktkps.tobattle.server;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WorldBattleConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MOB_LOOT_ROLLS;
    public static final ModConfigSpec.BooleanValue WORLD_BOOSTERS;
    public static final ModConfigSpec.IntValue BOOSTER_TERRITORY_CHUNKS;
    public static final ModConfigSpec.ConfigValue<String> WORLD_BOOSTER,BOSS_BOOSTER;
    static {
        var builder = new ModConfigSpec.Builder();
        MOB_LOOT_ROLLS = builder.comment("Total loot-table rolls for non-boss mobs killed by a card battle. Equipment and XP are not multiplied.")
                .defineInRange("mobLootRolls", 4, 1, 64);
        WORLD_BOOSTERS=builder.comment("Assign booster rewards to eligible world spawns. Does not change mob despawning.").define("worldBoosters",true);
        BOOSTER_TERRITORY_CHUNKS=builder.comment("Side length of a booster territory in chunks. Independent seeded deadlines occur every 20–60 minutes of server world time.").defineInRange("boosterTerritoryChunks",4,1,64);
        WORLD_BOOSTER=builder.comment("Datapack booster definition carried by ordinary eligible mobs.").define("worldBooster","tobattle:standard",v->v instanceof String id&&net.minecraft.resources.ResourceLocation.tryParse(id)!=null);
        BOSS_BOOSTER=builder.comment("Datapack booster definition guaranteed on eligible bosses, independently of territory rights.").define("bossBooster","tobattle:boss",v->v instanceof String id&&net.minecraft.resources.ResourceLocation.tryParse(id)!=null);
        SPEC = builder.build();
    }
    private WorldBattleConfig() {}
}
