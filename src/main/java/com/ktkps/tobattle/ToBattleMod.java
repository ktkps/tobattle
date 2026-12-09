package com.ktkps.tobattle;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import com.ktkps.tobattle.server.DevelopmentCommands;
import com.ktkps.tobattle.server.BattleSessions;
import com.ktkps.tobattle.network.BattleNetwork;
import com.ktkps.tobattle.content.StandardDatapack;

/**
 * Entry point for ToBattle.
 *
 * Game content and mechanics should be data-driven; this class only wires
 * platform integration as the mod grows.
 */
@Mod(ToBattleMod.MOD_ID)
public final class ToBattleMod {
    public static final String MOD_ID = "tobattle";

    public ToBattleMod(IEventBus modEventBus,net.neoforged.fml.ModContainer container) {
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ServerContent::reload);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ServerContent::starting);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ServerContent::sync);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ServerContent::stopped);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,com.ktkps.tobattle.server.WorldBattleConfig.SPEC);
        com.ktkps.tobattle.server.CollectionPersistence.register(modEventBus);
        com.ktkps.tobattle.server.DeathRetention.register(modEventBus, NeoForge.EVENT_BUS);
        com.ktkps.tobattle.collection.CollectionItems.register(modEventBus);
        com.ktkps.tobattle.booster.BoosterItems.register(modEventBus);
        com.ktkps.tobattle.booster.BoosterCreativeTabs.register(modEventBus);
        com.ktkps.tobattle.server.BoosterChestLoot.register(modEventBus);
        com.ktkps.tobattle.server.BoosterOpenings.register(modEventBus);
        modEventBus.addListener(com.ktkps.tobattle.network.BoosterOpeningNetwork::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterOpenings::logout);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterOpenings::login);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterOpenings::death);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterOpenings::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterOpenings::tick);
        modEventBus.addListener(com.ktkps.tobattle.network.CardDisplayNetwork::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ItemCardDisplays::sync);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ItemCardDisplays::stopped);
        modEventBus.addListener(com.ktkps.tobattle.network.BoosterNetwork::register);
        modEventBus.addListener(com.ktkps.tobattle.network.ContentTextNetwork::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BoosterService::sync);
        modEventBus.addListener(com.ktkps.tobattle.network.CollectionNetwork::register);
        modEventBus.addListener(com.ktkps.tobattle.network.CardInventoryNetwork::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.DeckTooltipSessions::logout);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.DeckTooltipSessions::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.InventoryDecks::tick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.MobDeckInitialization::started);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.CollectionService::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.CollectionService::loggedOut);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.CollectionService::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.CollectionService::tick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.CollectionService::contentSynced);
        modEventBus.addListener(com.ktkps.tobattle.network.StatisticsNetwork::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.network.StatisticsNetwork::logout);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.network.StatisticsNetwork::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.BattleAnalytics::stopped);
        modEventBus.addListener(BattleNetwork::register);
        com.ktkps.tobattle.booster.BoosterCarriers.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBoosterRewards::position);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBoosterRewards::joined);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBoosterRewards::dragonRemoved);
        modEventBus.addListener(com.ktkps.tobattle.network.SurrenderStrikeNetwork::register);
        modEventBus.addListener(StandardDatapack::register);
        if (!FMLEnvironment.production) NeoForge.EVENT_BUS.addListener(DevelopmentCommands::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.VerificationCommands::register);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.VerificationCommands::stopping);
        NeoForge.EVENT_BUS.addListener(BattleSessions::tick);
        NeoForge.EVENT_BUS.addListener(BattleSessions::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ai.MobBattleAgents::tick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.ai.MobBattleAgents::stopped);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::attack);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::incoming);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::projectile);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::visibility);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::target);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::heal);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::knockback);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::teleport);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::dimension);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::mount);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::beforeTick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::afterTick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::joined);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::drops);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::tick);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::stopping);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.WorldBattles::pigDeath);
        NeoForge.EVENT_BUS.addListener(BattleSessions::loggedIn);
        NeoForge.EVENT_BUS.addListener(com.ktkps.tobattle.server.StarterBoosterDelivery::loggedIn);
        NeoForge.EVENT_BUS.addListener(BattleSessions::loggedOut);
    }
}
