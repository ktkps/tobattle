package com.ktkps.tobattle.booster;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;

/** Physical booster wrapper. Pack definitions and grant transactions are server-owned. */
public final class BoosterItems {
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("tobattle");
    private static final DeferredRegister<net.minecraft.core.component.DataComponentType<?>> COMPONENTS=DeferredRegister.create(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE,"tobattle");
    public static final Supplier<net.minecraft.core.component.DataComponentType<String>> DEFINITION=COMPONENTS.register("booster_definition",()->net.minecraft.core.component.DataComponentType.<String>builder().persistent(net.minecraft.resources.ResourceLocation.CODEC.xmap(Object::toString,net.minecraft.resources.ResourceLocation::parse)).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8).build());
    public static final Supplier<net.minecraft.core.component.DataComponentType<java.util.UUID>> INSTANCE=COMPONENTS.register("booster_instance",()->net.minecraft.core.component.DataComponentType.<java.util.UUID>builder().persistent(net.minecraft.core.UUIDUtil.CODEC).networkSynchronized(net.minecraft.core.UUIDUtil.STREAM_CODEC).build());
    public static final Supplier<Item> BOOSTER=ITEMS.register("booster",()->new Item(new Item.Properties().stacksTo(1).component(DEFINITION.get(),"tobattle:standard")){
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
            if(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)com.ktkps.tobattle.server.BoosterOpenings.begin(serverPlayer,hand);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
    });
    private BoosterItems(){}
    public static void register(IEventBus bus){COMPONENTS.register(bus);ITEMS.register(bus);}
    public static String definition(ItemStack stack){return stack.getOrDefault(DEFINITION.get(),"tobattle:standard");}
}
