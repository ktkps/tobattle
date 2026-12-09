package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.BoosterItems;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.bus.api.IEventBus;
import java.util.function.Supplier;

/** Adds a low-chance random addon pack to chest loot without replacing any chest table. */
public final class BoosterChestLoot {
    private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, "tobattle");
    public static final Supplier<MapCodec<AddonBooster>> ADDON_BOOSTER = SERIALIZERS.register("addon_booster", () -> AddonBooster.CODEC);

    private BoosterChestLoot() {}
    public static void register(IEventBus bus) { SERIALIZERS.register(bus); }

    public static final class AddonBooster extends LootModifier {
        public static final MapCodec<AddonBooster> CODEC = RecordCodecBuilder.mapCodec(instance -> LootModifier.codecStart(instance)
                .and(Codec.floatRange(0f, 1f).fieldOf("chance").forGetter(value -> value.chance))
                .apply(instance, AddonBooster::new));
        private final float chance;

        private AddonBooster(LootItemCondition[] conditions, float chance) {
            super(conditions);
            this.chance = chance;
        }

        @Override public MapCodec<? extends IGlobalLootModifier> codec() { return CODEC; }

        @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
            var table = context.getQueriedLootTableId();
            // Structure contents use chests/* both when opened and when a deferred chest
            // is broken. The chest block itself uses blocks/chest and is intentionally excluded.
            if (table == null || !table.getPath().startsWith("chests/") || context.getRandom().nextFloat() >= chance) return generatedLoot;
            try {
                var packs = BoosterService.catalog(context.getLevel().getServer()).definitions().values().stream()
                        .filter(def -> def.cards() != null && def.deck() == null && !def.id().equals(WorldBattleConfig.BOSS_BOOSTER.get()))
                        .sorted(java.util.Comparator.comparing(com.ktkps.tobattle.booster.BoosterDefinition::id)).toList();
                if (packs.isEmpty()) return generatedLoot;
                int count = 1 + context.getRandom().nextInt(2);
                for (int i = 0; i < count; i++) {
                    var definition = packs.get(context.getRandom().nextInt(packs.size()));
                    var stack = new ItemStack(BoosterItems.BOOSTER.get());
                    BoosterItems.setDefinition(stack,definition);
                    generatedLoot.add(stack);
                }
            } catch (RuntimeException failure) {
                com.mojang.logging.LogUtils.getLogger().error("Could not select an addon booster for chest loot", failure);
            }
            return generatedLoot;
        }
    }
}
