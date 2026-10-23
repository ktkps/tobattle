package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Owns disposable visual assets. Only the server's allowlisted face selects an item or entity. */
public final class BattleCardArt {
    private static final Map<Long, ResourceLocation> BACKGROUNDS = new LinkedHashMap<>();
    private static final Map<String, LivingEntity> ENTITIES = new LinkedHashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private static final Map<UUID, LivingEntity> PARTICIPANTS = new LinkedHashMap<>();
    private BattleCardArt() {}
    public static void render(GuiGraphics graphics, Battle.Art art) {
        render(graphics, art, null);
    }
    public static void prepare() {var current=Minecraft.getInstance().level;if(level!=current){clear();level=current;}}
    public static LivingEntity participant(UUID id) {
        prepare();
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (var entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(id) && entity instanceof LivingEntity living) return living;
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
        if (info == null) return null;
        if(!PARTICIPANTS.containsKey(id) && PARTICIPANTS.size()>=64)PARTICIPANTS.remove(PARTICIPANTS.keySet().iterator().next());
        return PARTICIPANTS.computeIfAbsent(id, ignored -> new net.minecraft.client.player.RemotePlayer(mc.level, info.getProfile()));
    }
    public static void render(GuiGraphics graphics, Battle.Art art, LivingEntity participant) {
        var background = background(art == null ? 0 : art.seed());
        RoundedArtQuad.draw(graphics, Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                0, 0, 144, 200, 8, 0, 0, 1, 1);
        if(art!=null)subject(graphics, art, participant, 0, 0, 144, 200, 94, 8);
    }
    /** History keeps a square crop around the upper artwork and a separately fitted subject. */
    public static void thumbnail(GuiGraphics graphics, Battle.Art art, LivingEntity participant, int x, int y, int size, float radius) {
        if (art == null) return;
        var background = background(art.seed());
        RoundedArtQuad.draw(graphics, Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                x, y, size, size, radius, 0, 0, 1, 144f / 200);
        subject(graphics, art, participant, x, y, size, size, Math.round(size * .6f), radius);
    }
    private static ResourceLocation background(long seed) {
        Minecraft mc = Minecraft.getInstance();
        prepare();
        ResourceLocation background = BACKGROUNDS.get(seed);
        if (background == null) {
            if (BACKGROUNDS.size() >= 256) {
                var entry = BACKGROUNDS.entrySet().iterator().next();
                mc.getTextureManager().release(entry.getValue()); BACKGROUNDS.remove(entry.getKey());
            }
            background = ResourceLocation.fromNamespaceAndPath("tobattle", "generated/card_" + Long.toUnsignedString(seed));
            mc.getTextureManager().register(background, new DynamicTexture(CardBgGenerator.generate(Long.toString(seed))));
            BACKGROUNDS.put(seed, background);
        }
        return background;
    }
    private static void subject(GuiGraphics graphics, Battle.Art art, LivingEntity participant,
                                int x, int y, int w, int h, int itemSize, float radius) {
        var mc = Minecraft.getInstance();
        boolean portrait = h > w;
        float centerY = portrait ? .43f : .5f;
        if (participant != null) { CreaturePortraitRenderer.render(graphics, participant, x, y, w, h, radius, centerY); return; }
        if (!art.entity().isEmpty() && mc.level != null) {
            if (!ENTITIES.containsKey(art.entity()) && ENTITIES.size() < 128) {
                var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(art.entity())).orElse(null);
                var entity = type == null ? null : type.create(mc.level);
                ENTITIES.put(art.entity(), entity instanceof LivingEntity living ? living : null);
            }
            var entity = ENTITIES.get(art.entity());
            if (entity != null) { CreaturePortraitRenderer.render(graphics, entity, x, y, w, h, radius, centerY); return; }
        }
        if (art.item().isEmpty() && art.entity().isEmpty()) return;
        var item = art.item().isEmpty() ? Items.PAPER : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(art.item())).orElse(Items.PAPER);
        FlatItemArt.render(graphics, new ItemStack(item), x + w / 2, y + Math.round(h * (portrait ? .38f : .5f)),
                itemSize, CardBgGenerator.getItemRotation(Long.toString(art.seed()), true), portrait);
    }
    public static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        RuntimeException failure=null;
        for(var texture:BACKGROUNDS.values())try{manager.release(texture);}catch(RuntimeException current){
            if(failure==null)failure=current;else failure.addSuppressed(current);
        }
        BACKGROUNDS.clear();ENTITIES.clear();PARTICIPANTS.clear();level=null;
        try{CreaturePortraitRenderer.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        if(failure!=null)throw failure;
    }
}
