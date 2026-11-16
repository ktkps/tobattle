package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.BoosterItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Delivers the starter pack once per player and stores the entitlement with the player's data. */
public final class StarterBoosterDelivery {
    private static final String STARTER_DEFINITION = "tobattle:starter_deck";
    private StarterBoosterDelivery() {}

    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.getData(CollectionPersistence.STARTER_BOOSTER_GIVEN.get())) return;

        var definition=ServerContent.current(player.server).boosters().definitions().get(STARTER_DEFINITION);
        if (definition==null) return;

        ItemStack booster = new ItemStack(BoosterItems.BOOSTER.get());
        BoosterItems.setDefinition(booster,definition);
        int slot = player.getInventory().getFreeSlot();
        if (slot >= 0) player.getInventory().setItem(slot, booster);
        else player.drop(booster, false);

        player.setData(CollectionPersistence.STARTER_BOOSTER_GIVEN.get(), true);
        player.containerMenu.broadcastChanges();
    }
}
