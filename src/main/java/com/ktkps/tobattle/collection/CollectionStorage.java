package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.core.BoardGeometry.Pose;
import net.minecraft.nbt.*;
import java.util.*;

/** Versioned Minecraft persistence boundary. Rehydration passes through aggregate invariant checks. */
public final class CollectionStorage {
    private CollectionStorage() {}
    public static CompoundTag write(CardCollection.Snapshot snapshot) {
        CompoundTag root = new CompoundTag(); root.putInt("schema", 4); root.putLong("revision", snapshot.revision());
        if (snapshot.active() != null) root.putUUID("active", snapshot.active());
        if (snapshot.inspected() != null) root.putUUID("inspected", snapshot.inspected());
        ListTag piles = new ListTag();
        for (var pile : snapshot.piles()) {
            CompoundTag entry = new CompoundTag(); entry.putUUID("id", pile.id()); entry.putString("name", pile.name());
            entry.putDouble("x", pile.pose().x()); entry.putDouble("y", pile.pose().y()); entry.putDouble("angle", pile.pose().angle());
            ListTag cards = new ListTag();
            for (var card : pile.cards()) {
                CompoundTag copy = new CompoundTag(); copy.putUUID("id", card.id()); copy.putString("definition", card.definition());
                copy.putString("finish",card.finish());copy.putInt("foilSeed",card.foilSeed());cards.add(copy);
            }
            entry.put("cards", cards); piles.add(entry);
        }
        root.put("piles", piles); return root;
    }
    public static CardCollection read(CompoundTag root, DeckRules rules) {
        return CardCollection.restore(rules, readSnapshot(root));
    }
    public static CardCollection.Snapshot readSnapshot(CompoundTag root) {
        if (root.getInt("schema") != 4) throw new IllegalArgumentException("Unsupported collection schema");
        List<CardCollection.Pile> piles = new ArrayList<>();
        for (Tag raw : root.getList("piles", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            List<CardCollection.Copy> cards = new ArrayList<>();
            for (Tag value : entry.getList("cards", Tag.TAG_COMPOUND)) {
                CompoundTag card = (CompoundTag) value;
                cards.add(new CardCollection.Copy(card.getUUID("id"),card.getString("definition"),card.getString("finish"),card.getInt("foilSeed")));
            }
            piles.add(new CardCollection.Pile(entry.getUUID("id"), cards, entry.getString("name"),
                    new Pose(entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("angle"))));
        }
        return new CardCollection.Snapshot(root.getLong("revision"), piles, root.hasUUID("active") ? root.getUUID("active") : null, root.hasUUID("inspected") ? root.getUUID("inspected") : null);
    }
}
