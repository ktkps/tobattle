package com.ktkps.tobattle.server;

import com.ktkps.tobattle.booster.BoosterItems;
import com.ktkps.tobattle.collection.CardItems;
import com.ktkps.tobattle.collection.CollectionItems;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class DeathRetention {
    private record RetainedItem(int slot, ItemStack stack) {
        private static final Codec<RetainedItem> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("slot").forGetter(RetainedItem::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(RetainedItem::stack)
        ).apply(instance, RetainedItem::new));
    }

    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, "tobattle");
    private static final Supplier<AttachmentType<Map<ItemStack, Integer>>> DEATH_SLOTS = TYPES.register(
            "death_slots", () -> AttachmentType.<Map<ItemStack, Integer>>builder(() -> new IdentityHashMap<>()).build());
    private static final Supplier<AttachmentType<List<RetainedItem>>> RETAINED = TYPES.register(
            "retained_items", () -> AttachmentType.<List<RetainedItem>>builder(() -> List.of())
                    .serialize(RetainedItem.CODEC.listOf()).build());

    private DeathRetention() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        TYPES.register(modBus);
        gameBus.addListener(EventPriority.LOWEST, DeathRetention::rememberSlots);
        gameBus.addListener(EventPriority.HIGHEST, DeathRetention::retainDrops);
        gameBus.addListener(DeathRetention::restore);
        gameBus.addListener(DeathRetention::login);
    }

    private static void rememberSlots(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;

        var slots = new IdentityHashMap<ItemStack, Integer>();
        var inventory = player.getInventory();
        var mode = WorldBattleConfig.DECK_RETENTION.get();
        if (mode == WorldBattleConfig.DeckRetention.KEEP_ONE_PLAYABLE) {
            var rules = ServerContent.current(player.server).collection().rules();
            int slot = InventoryDecks.chooseSlot(inventory, rules, player.getRandom());
            if (slot >= 0) slots.put(inventory.getItem(slot), slot);
        } else {
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                var stack = inventory.getItem(slot);
                if (keepCategory(stack, mode)) slots.put(stack, slot);
            }
        }
        player.setData(DEATH_SLOTS, slots);
    }

    private static void retainDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.hasData(DEATH_SLOTS)) return;
        var slots = player.removeData(DEATH_SLOTS);
        var mode = WorldBattleConfig.DECK_RETENTION.get();
        var retained = new ArrayList<>(player.getData(RETAINED));
        event.getDrops().removeIf(drop -> {
            var stack = drop.getItem();
            var slot = slots.get(stack);
            if (slot == null && !keepCategory(stack, mode)) return false;
            stack.setEntityRepresentation(null);
            retained.add(new RetainedItem(slot == null ? -1 : slot, stack));
            return true;
        });
        // The carried stack is still in the menu when vanilla collects death drops.
        var menu = player.containerMenu;
        if (keepCategory(menu.getCarried(), mode)) {
            retained.add(new RetainedItem(-1, menu.getCarried()));
            menu.setCarried(ItemStack.EMPTY);
        }
        net.minecraft.world.Container ingredients = switch (menu) {
            case InventoryMenu inventoryMenu -> inventoryMenu.getCraftSlots();
            // The crafting-table menu's first input follows its result slot.
            case CraftingMenu craftingMenu -> craftingMenu.getSlot(1).container;
            default -> null;
        };
        if (ingredients != null && mode != WorldBattleConfig.DeckRetention.KEEP_ONE_PLAYABLE) {
            for (int slot = 0; slot < ingredients.getContainerSize(); slot++) {
                if (keepCategory(ingredients.getItem(slot), mode)) {
                    retained.add(new RetainedItem(-1, ingredients.removeItemNoUpdate(slot)));
                }
            }
        }
        if (!retained.isEmpty()) player.setData(RETAINED, List.copyOf(retained));
    }

    private static boolean keepCategory(ItemStack stack, WorldBattleConfig.DeckRetention mode) {
        return mode != WorldBattleConfig.DeckRetention.KEEP_ONE_PLAYABLE
                && ((mode == WorldBattleConfig.DeckRetention.KEEP_ALL && CardItems.deck(stack))
                || (WorldBattleConfig.KEEP_CARDS.get() && stack.is(CollectionItems.CARD.get()))
                || (WorldBattleConfig.KEEP_BOOSTERS.get() && stack.is(BoosterItems.BOOSTER.get())));
    }

    private static void restore(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player
                && event.getOriginal().hasData(RETAINED)) {
            returnItems(player, event.getOriginal().removeData(RETAINED));
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isAlive() && player.hasData(RETAINED)) {
            returnItems(player, player.removeData(RETAINED));
        }
    }

    private static void returnItems(ServerPlayer player, List<RetainedItem> items) {
        var inventory = player.getInventory();
        for (var item : items) {
            if (item.slot() >= 0 && item.slot() < inventory.getContainerSize()
                    && inventory.getItem(item.slot()).isEmpty()) {
                inventory.setItem(item.slot(), item.stack());
            } else {
                inventory.placeItemBackInInventory(item.stack());
            }
        }
        inventory.setChanged();
    }
}
