package com.ktkps.tobattle.booster;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;
import com.google.gson.JsonParser;

/** Physical booster wrapper. Pack definitions and grant transactions are server-owned. */
public final class BoosterItems {
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("tobattle");
    private static final DeferredRegister<net.minecraft.core.component.DataComponentType<?>> COMPONENTS=DeferredRegister.create(net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE,"tobattle");
    public static final Supplier<net.minecraft.core.component.DataComponentType<String>> DEFINITION=COMPONENTS.register("booster_definition",()->net.minecraft.core.component.DataComponentType.<String>builder().persistent(net.minecraft.resources.ResourceLocation.CODEC.xmap(Object::toString,net.minecraft.resources.ResourceLocation::parse)).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8).build());
    public static final Supplier<net.minecraft.core.component.DataComponentType<String>> DISPLAY_NAMES=COMPONENTS.register("booster_display_names",()->net.minecraft.core.component.DataComponentType.<String>builder().persistent(com.mojang.serialization.Codec.STRING).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8).build());
    public static final Supplier<net.minecraft.core.component.DataComponentType<java.util.UUID>> INSTANCE=COMPONENTS.register("booster_instance",()->net.minecraft.core.component.DataComponentType.<java.util.UUID>builder().persistent(net.minecraft.core.UUIDUtil.CODEC).networkSynchronized(net.minecraft.core.UUIDUtil.STREAM_CODEC).build());
    public static final Supplier<Item> BOOSTER=ITEMS.register("booster",()->new Item(new Item.Properties().stacksTo(1).component(DEFINITION.get(),"tobattle:standard")){
        @Override public net.minecraft.network.chat.Component getName(ItemStack stack){
            String encoded=stack.get(DISPLAY_NAMES.get());
            if(encoded!=null)try{
                var names=JsonParser.parseString(encoded).getAsJsonObject();
                String language=net.minecraft.locale.Language.getInstance().getOrDefault("item.tobattle.language","en_us");
                String name=names.has(language)?names.get(language).getAsString():names.has("en_us")?names.get("en_us").getAsString():names.entrySet().stream().map(e->e.getValue().getAsString()).sorted().findFirst().orElse(null);
                if(name!=null&&!name.isBlank())return net.minecraft.network.chat.Component.translatable("item.tobattle.booster.named",net.minecraft.network.chat.Component.literal(name));
            }catch(RuntimeException ignored){}
            return super.getName(stack);
        }
        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
            if(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)com.ktkps.tobattle.server.BoosterOpenings.begin(serverPlayer,hand);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
    });
    private BoosterItems(){}
    public static void register(IEventBus bus){COMPONENTS.register(bus);ITEMS.register(bus);}
    public static String definition(ItemStack stack){return stack.getOrDefault(DEFINITION.get(),"tobattle:standard");}
    public static void setDefinition(ItemStack stack,com.ktkps.tobattle.booster.BoosterDefinition definition){
        stack.set(DEFINITION.get(),definition.id());
        var names=definition.deck()!=null||definition.style().editionName().isEmpty()?definition.name():definition.style().editionName();
        stack.set(DISPLAY_NAMES.get(),JSON.toJson(names));
    }
}
