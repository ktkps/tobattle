package com.ktkps.tobattle.booster;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;

/** The booster tab is filled from the server-synchronized active datapack catalog on the client. */
public final class BoosterCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "tobattle");
    public static final Supplier<CreativeModeTab> BOOSTERS = TABS.register("boosters", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.tobattle.boosters"))
            .icon(() -> BoosterItems.BOOSTER.get().getDefaultInstance())
            .build());

    private BoosterCreativeTabs() {}
    public static void register(IEventBus bus) { TABS.register(bus); }
}
