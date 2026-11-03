package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.server.CollectionService;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import java.util.*;
import java.util.function.Supplier;

/** ItemStack contents use a typed data component. Only the Minecraft boundary creates or consumes stacks. */
public final class CollectionItems {
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "tobattle");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("tobattle");
    private static final Codec<CardCollection.Pile> PILE_CODEC = CompoundTag.CODEC.xmap(tag -> {
        var snapshot = CollectionStorage.readSnapshot(tag);
        if (snapshot.piles().size() != 1 || snapshot.active() != null || snapshot.inspected() != null) throw new IllegalArgumentException("Expected one item pile");
        return snapshot.piles().getFirst();
    }, pile -> CollectionStorage.write(new CardCollection.Snapshot(0, List.of(pile), null)));
    public static final Supplier<DataComponentType<CardCollection.Pile>> CONTENTS = COMPONENTS.register("card_contents", () ->
            DataComponentType.<CardCollection.Pile>builder().persistent(PILE_CODEC).networkSynchronized(new StreamCodec<FriendlyByteBuf, CardCollection.Pile>() {
                public CardCollection.Pile decode(FriendlyByteBuf b) { return PILE_CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, Objects.requireNonNull(b.readNbt())).getOrThrow(); }
                public void encode(FriendlyByteBuf b, CardCollection.Pile pile) { b.writeNbt((CompoundTag) PILE_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, pile).getOrThrow()); }
            }).build());
    public static final Supplier<Item> CARD = ITEMS.register("card", () -> new StoredCards());
    public static final Supplier<Item> DECK = ITEMS.register("deck", () -> new StoredCards());
    public static final Supplier<Item> ADMIN = ITEMS.register("admin_deck_editor", () -> new Item(new Item.Properties().stacksTo(1)) {
        @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
            if (target instanceof Player) return InteractionResult.PASS;
            if (player instanceof ServerPlayer serverPlayer && serverPlayer.hasPermissions(2)) CollectionService.openAdmin(serverPlayer, target.getType());
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
    });
    private CollectionItems() {}
    public static void register(IEventBus bus) { COMPONENTS.register(bus); ITEMS.register(bus); }
    public static ItemStack stack(CardCollection.Pile pile) {
        ItemStack stack = new ItemStack(pile.cards().size() == 1 ? CARD.get() : DECK.get()); stack.set(CONTENTS.get(), pile); return stack;
    }
    private static final class StoredCards extends Item {
        StoredCards() { super(new Item.Properties().stacksTo(1)); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer serverPlayer) CollectionService.depositHeld(serverPlayer, hand);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
        @Override public net.minecraft.network.chat.Component getName(ItemStack stack) {
            var pile = stack.get(CONTENTS.get());
            return pile != null && !pile.name().isBlank() ? net.minecraft.network.chat.Component.literal(pile.name()) : super.getName(stack);
        }
    }
}
