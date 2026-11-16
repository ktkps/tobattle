package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterCreativeTabs;
import com.ktkps.tobattle.booster.BoosterItems;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

/** Adds only pack items, never individual cards, to ToBattle's booster tab. */
@EventBusSubscriber(modid = "tobattle", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class BoosterCreativeTabContents {
    private BoosterCreativeTabContents() {}

    @SubscribeEvent
    public static void build(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() != BoosterCreativeTabs.BOOSTERS.get()) return;
        BoosterAppearance.definitions().values().stream().sorted(java.util.Comparator.comparing(com.ktkps.tobattle.booster.BoosterDefinition::id)).forEach(definition -> {
            var stack = new ItemStack(BoosterItems.BOOSTER.get());
            BoosterItems.setDefinition(stack,definition);
            event.accept(stack);
        });
    }
}
