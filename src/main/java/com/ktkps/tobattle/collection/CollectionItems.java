package com.ktkps.tobattle.collection;

import com.ktkps.tobattle.server.CollectionService;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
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
    public static final Supplier<Item> CARD = ITEMS.register("card", () -> new StoredCards(4));
    public static final Supplier<Item> DECK = ITEMS.register("deck", () -> new StoredCards(1));
    public static final Supplier<Item> ADMIN = ITEMS.register("admin_deck_editor", () -> new Item(new Item.Properties().stacksTo(1)) {
        @Override public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
            if (target instanceof Player) return InteractionResult.PASS;
            if (player instanceof ServerPlayer serverPlayer && serverPlayer.hasPermissions(2)) CollectionService.openAdmin(serverPlayer, target.getType());
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
    });
    private CollectionItems() {}
    private static java.util.function.Consumer<InteractionHand> inspector=hand->{};
    public static void installInspector(java.util.function.Consumer<InteractionHand> handler){inspector=Objects.requireNonNull(handler);}
    public static void register(IEventBus bus) { COMPONENTS.register(bus); ITEMS.register(bus); }
    public static final Supplier<DataComponentType<String>> DECK_ID = COMPONENTS.register("deck_identity", () -> DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final Supplier<DataComponentType<Integer>> DECK_SLOTS = COMPONENTS.register("deck_slots", () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(0,256)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final Supplier<DataComponentType<Boolean>> ACTIVE = COMPONENTS.register("active_deck", () -> DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
    public static final Supplier<DataComponentType<String>> STATUS = COMPONENTS.register("deck_status", () -> DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static ItemStack stack(CardCollection.Pile pile,DeckRules rules) {
        var first=pile.cards().getFirst();
        if(pile.cards().size()<=rules.stackLimit(first.definition())&&pile.cards().stream().allMatch(c->c.definition().equals(first.definition())&&c.finish().equals(first.finish())))
            return CardItems.card(first,rules).copyWithCount(pile.cards().size());
        return CardItems.deck(pile,rules);
    }
    /** Administrative export callers must also supply authoritative content rules. */
    private static final class StoredCards extends Item {
        StoredCards(int limit) { super(new Item.Properties().stacksTo(limit)); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if(level.isClientSide)inspector.accept(hand);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
        @Override public boolean overrideOtherStackedOnMe(ItemStack stack,ItemStack other,net.minecraft.world.inventory.Slot slot,net.minecraft.world.inventory.ClickAction action,Player player,net.minecraft.world.entity.SlotAccess access){
            if(CardItems.deck(stack)&&other.isEmpty()&&action==net.minecraft.world.inventory.ClickAction.SECONDARY&&slot.allowModification(player)){
                if(player instanceof ServerPlayer server&&com.ktkps.tobattle.server.BattleSessions.contains(server))return true;
                var extracted=CardItems.takeLast(stack);if(!extracted.isEmpty()){access.set(extracted);slot.set(CardItems.unwrap(stack));}return true;
            }
            return CardItems.combine(stack,other,slot,action,player,access);
        }
        @Override public boolean overrideStackedOnOther(ItemStack stack,net.minecraft.world.inventory.Slot slot,net.minecraft.world.inventory.ClickAction action,Player player){
            if(CardItems.deck(stack)&&slot.getItem().isEmpty()&&action==net.minecraft.world.inventory.ClickAction.SECONDARY){
                var next=CardItems.peekLast(stack);
                if(next.isEmpty()||!slot.mayPlace(next)||!slot.allowModification(player))return false;
                if(player instanceof ServerPlayer server&&com.ktkps.tobattle.server.BattleSessions.contains(server))return true;
                slot.set(CardItems.takeLast(stack));player.containerMenu.setCarried(CardItems.unwrap(stack));return true;
            }
            if(!CardItems.deck(stack)||!CardItems.card(slot.getItem())||!slot.mayPickup(player)||!slot.allowModification(player))return false;
            if(!(player instanceof ServerPlayer serverPlayer)||!com.ktkps.tobattle.server.BattleSessions.contains(serverPlayer)){
                var contents=CardItems.slots(stack);CardItems.insert(contents,slot.getItem(),action==net.minecraft.world.inventory.ClickAction.SECONDARY?1:slot.getItem().getCount());CardItems.write(stack,contents);slot.setChanged();
            }
            return true;
        }
        @Override public void appendHoverText(ItemStack stack,Item.TooltipContext context,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
            if(!CardItems.deck(stack))return;
            lines.add(net.minecraft.network.chat.Component.translatable("deck.tobattle.count",CardItems.count(CardItems.slots(stack)),DeckRules.MIN_CARDS,DeckRules.MAX_CARDS));
            if(stack.getOrDefault(ACTIVE.get(),false))lines.add(net.minecraft.network.chat.Component.translatable("deck.tobattle.active").withStyle(net.minecraft.ChatFormatting.GREEN));
            for(String problem:stack.getOrDefault(STATUS.get(),"").split(","))if(!problem.isBlank())lines.add(net.minecraft.network.chat.Component.translatable("deck.tobattle.problem."+problem.toLowerCase(Locale.ROOT)).withStyle(net.minecraft.ChatFormatting.RED));
        }
    }
}
