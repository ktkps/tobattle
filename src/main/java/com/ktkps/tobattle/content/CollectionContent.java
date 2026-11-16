package com.ktkps.tobattle.content;

import com.ktkps.tobattle.collection.DeckRules;
import com.ktkps.tobattle.core.*;
import java.util.*;

/** Construction metadata is server content, independent of appearance.frame. */
public record CollectionContent(BattleContent battle, DeckRules rules, Map<String,MinecraftBattleDecks.Deck> decks) {
    public CollectionContent(BattleContent battle,DeckRules rules){this(battle,rules,Map.of());}
    public CollectionContent { decks=Map.copyOf(decks); }
    public static CollectionContent load(net.minecraft.server.packs.resources.ResourceManager manager) throws java.io.IOException {
        var content=of(MinecraftBattleContent.load(manager));
        Map<String,MinecraftBattleDecks.Deck> decks=new TreeMap<>();
        MinecraftBattleDecks.loadAll(manager,content.battle()).forEach((id,deck)->decks.put(id.toString(),deck));
        return new CollectionContent(content.battle(),content.rules(),decks);
    }
    public static CollectionContent of(BattleContent content) {
        Map<String, DeckRules.Card> cards = new LinkedHashMap<>();
        for (var definition : content.cards().values()) {
            Object raw = definition.data().get("tobattle:collection");
            boolean legendary = false;
            if (raw != null) {
                if (!(raw instanceof Map<?, ?> fields) || !fields.keySet().equals(Set.of("rarity"))
                        || !(fields.get("rarity") instanceof String rarity)
                        || !Set.of("common", "rare", "mythic", "legendary").contains(rarity))
                    throw new IllegalArgumentException(definition.id() + ": invalid tobattle:collection metadata");
                legendary = rarity.equals("legendary");
            }
            cards.put(definition.id(), new DeckRules.Card(legendary,definition.collectible(),definition.tags().contains(CardDefinition.STARTING_HERO_TAG)));
        }
        return new CollectionContent(content, new DeckRules(cards));
    }
    public void requireHero(String id) {
        if (battle.card(id).type() != CardDefinition.Type.HERO) throw new IllegalArgumentException("Base hero must be a hero card");
    }
    public void requireCollectible(String id){
        if(!battle.card(id).collectible())throw new IllegalArgumentException("Non-collectible card: "+id);
    }
}
