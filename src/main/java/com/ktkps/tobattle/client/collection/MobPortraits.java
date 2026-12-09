package com.ktkps.tobattle.client.collection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.ktkps.tobattle.client.render.CreaturePortraitRenderer;
import com.ktkps.tobattle.client.render.CardArtStage;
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
            try{var entity=type.create(mc.level);return entity instanceof Mob mob?Optional.of(mob):Optional.empty();}catch(RuntimeException unavailable){return Optional.empty();}
        }).orElse(null);
    }

    void render(GuiGraphics graphics, String id, int x, int y, int width, int height, int mouseX, int mouseY) {
        Mob entity = get(id);
        if(entity==null){graphics.drawCenteredString(Minecraft.getInstance().font,"?",x+width/2,y+height/2-4,0xFF8290A2);return;}
        // The desktop's flat GUI pass has no independent model depth. Reuse the isolated portrait target.
        CreaturePortraitRenderer.render(graphics,entity,x,y,width,height,0,.5f,205,CardArtStage.INVENTORY_PORTRAIT,null);

    }
}
