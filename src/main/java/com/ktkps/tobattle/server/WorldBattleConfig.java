package com.ktkps.tobattle.server;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class WorldBattleConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MOB_LOOT_ROLLS;
    static {
        var builder = new ModConfigSpec.Builder();
        MOB_LOOT_ROLLS = builder.comment("Total loot-table rolls for non-boss mobs killed by a card battle. Equipment and XP are not multiplied.")
                .defineInRange("mobLootRolls", 4, 1, 64);
        SPEC = builder.build();
    }
    private WorldBattleConfig() {}
}
