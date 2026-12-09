package com.ktkps.tobattle.booster;

import java.util.function.Supplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.*;

/** The public reward attached to a particular entity. It never changes despawn or persistence flags. */
public final class BoosterCarriers {
    private static final DeferredRegister<AttachmentType<?>> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,"tobattle");
    public static final Supplier<AttachmentType<String>> BOOSTER=TYPES.register("carried_booster",()->AttachmentType.builder(()->"").serialize(com.mojang.serialization.Codec.STRING).sync(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8).build());
    public static void register(IEventBus bus){TYPES.register(bus);}
    private BoosterCarriers(){}
}
