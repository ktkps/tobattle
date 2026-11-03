package com.ktkps.tobattle.client.collection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import java.util.*;

/** Preview entities belong only to this screen; they are never added to the Minecraft world. */
final class MobPortraits {
    private final Map<String, Optional<Mob>> previews = new HashMap<>();

    Mob get(String id) {
        return previews.computeIfAbsent(id, key -> {
            var mc = Minecraft.getInstance();
            if (mc.level == null) return Optional.empty();
            var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(key));
            var entity = type.create(mc.level);
            return entity instanceof Mob mob ? Optional.of(mob) : Optional.empty();
        }).orElse(null);
    }

    void render(GuiGraphics graphics, String id, int x, int y, int width, int height, int mouseX, int mouseY) {
        Mob entity = get(id);
        if (entity == null) return;
        int scale = Math.max(1, (int) Math.min((height - 8) / Math.max(.2f, entity.getBbHeight()),
                (width - 12) / Math.max(.2f, entity.getBbWidth() * 1.5f)));
        try (var state = com.ktkps.tobattle.client.render.GuiRenderScope.state(graphics)) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, x, y, x + width, y + height,
                    scale, 0, mouseX, mouseY, entity);
        }
    }
}
