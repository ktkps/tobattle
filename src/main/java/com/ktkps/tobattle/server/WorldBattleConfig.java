package com.ktkps.tobattle.server;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WorldBattleConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MOB_LOOT_ROLLS;
    public static final ModConfigSpec.BooleanValue BATTLE_BOOSTER_REWARDS;
    static {
        var builder = new ModConfigSpec.Builder();
        MOB_LOOT_ROLLS = builder.comment("Total loot-table rolls for non-boss mobs killed by a card battle. Equipment and XP are not multiplied.")
                .defineInRange("mobLootRolls", 4, 1, 64);
        BATTLE_BOOSTER_REWARDS = builder.comment("Whether victories in world battles advance booster reward progress.")
                .define("battleBoosterRewards", true);
        SPEC = builder.build();
    }
    private WorldBattleConfig() {}
}
