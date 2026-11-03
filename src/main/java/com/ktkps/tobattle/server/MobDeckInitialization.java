package com.ktkps.tobattle.server;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.content.CollectionContent;
import com.ktkps.tobattle.core.BoardGeometry.Pose;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.*;

/** Minecraft boundary: inspect unspawned default mobs and persist a single independent deck per species. */
public final class MobDeckInitialization {
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(MobDeckInitialization.class);
    private MobDeckInitialization() {}

    public static void started(ServerStartedEvent event) {
        try { initialize(event.getServer(), ServerContent.current(event.getServer()).collection(), CollectionPersistence.MobCollectionsData.get(event.getServer())); }
        catch (IllegalArgumentException error) {
            LOGGER.error("Could not initialize mob decks; existing collections were preserved", error);
        }
    }

    public static double strength(Mob mob) {
        var temperament = mob instanceof NeutralMob ? MobDeckSelection.Temperament.NEUTRAL
                : mob instanceof Enemy ? MobDeckSelection.Temperament.HOSTILE : MobDeckSelection.Temperament.PEACEFUL;
        double damage = mob.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 0 : mob.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        return MobDeckSelection.strength(temperament, mob.getAttributeBaseValue(Attributes.MAX_HEALTH), damage);
    }

    public static int initialize(MinecraftServer server, CollectionContent content, CollectionPersistence.MobCollectionsData data) {
        var candidates = content.decks().entrySet().stream()
                .filter(entry -> entry.getValue().value() != null && content.rules().validate(entry.getValue().cards()).valid())
                .map(entry -> new MobDeckSelection.Candidate(entry.getKey(), entry.getValue().value())).toList();
        if (candidates.isEmpty()) return 0; // No choice has been made; a later content reload may supply eligible decks.
        int initialized = 0;
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            String entity = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            if (data.initialized(entity) || type == EntityType.PLAYER || !DefaultAttributes.hasSupplier(type)) continue;
            try {
                // No addFreshEntity, finalization, equipment rolls, effects, or ticking: only default type attributes.
                if (!(type.create(server.overworld()) instanceof Mob mob)) continue;
                String chosen = MobDeckSelection.choose(strength(mob), candidates, server.overworld().getRandom().nextDouble()).orElseThrow();
                var deck = content.decks().get(chosen);
                var collection = new CardCollection(content.rules());
                UUID pile = UUID.randomUUID();
                collection.insert(new CardCollection.Pile(pile, deck.cards().stream()
                        .map(card -> new CardCollection.Copy(UUID.randomUUID(), card)).toList(), chosen, new Pose(0, 0, 0)));
                if (!collection.activate(pile)) throw new IllegalArgumentException("Selected deck became invalid");
                if (data.initialize(entity, new MobCollection(collection.snapshot(), Map.of(pile, deck.hero())))) initialized++;
            } catch (RuntimeException error) {
                LOGGER.warn("Could not initialize deck for {}; will retry on a later reload", entity, error);
            }
        }
        if (initialized > 0) LOGGER.info("Initialized card decks for {} mob species", initialized);
        return initialized;
    }
}
