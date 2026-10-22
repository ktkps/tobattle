package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.client.table.BattlePresentation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Quaternionf;
import java.util.List;

/** Legacy card materials and proportions; content comes exclusively from the permitted face. */
public final class BattleCardRenderer {
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/card/" + name + ".png");
    }
    private static final ResourceLocation SHADOW = texture("card_shadow"), BACK = texture("card_back"), NEUTRAL = texture("card_mask_neutral"), ACCENT = texture("card_mask_accent");
    private BattleCardRenderer() {}
    public static void render(GuiGraphics g, Font font, BattlePresentation.Card visual, boolean highlight, boolean selected, int layer, String participantName, boolean reverseFace) {
        g.flush();
        boolean blended = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.setShaderColor(1, 1, 1, 1);
        g.pose().pushPose();
        g.pose().translate(0, 0, layer);
        g.pose().translate(visual.x + visual.lungeX, visual.y + visual.lungeY, 0);
        g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(visual.angle + (reverseFace ? 180 : 0))));
        float life = 1 - visual.dissolve;
        g.pose().scale(visual.width / 144 * life, visual.height / 200 * life, 1);
        g.pose().translate(-72, -100, 0);
        float burn = visual.burn;
        int edge = Math.round(200 * (1 - burn));
        if (highlight || selected) {
            int color = selected ? 0xFFFFCC66 : 0xFF77DDC6;
            g.renderOutline(-3, -3, 150, 206, color); g.renderOutline(-4, -4, 152, 208, color);
        }
        boolean depthMask = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.depthMask(false);
        g.blit(SHADOW, -4, -3, 0, 0, 156, 212, 156, 212); g.flush();
        RenderSystem.depthMask(depthMask);
        if (burn > 0) g.enableScissor(0, 0, 144, edge);
        cardFace(g, font, visual.shown(), participantName);
        if (burn > 0) g.disableScissor();
        if (visual.flash > 0) g.renderOutline(0, 0, 144, 200, ((int)(visual.flash * 255) << 24) | 0xFFFFFF);
        if (burn > 0) {
            g.fill(1, edge - 2, 143, edge + 1, 0xFFFFB34E);
            // Deterministic particles travel upward from the current burn edge.
            for (int i = 0; i < 28; i++) {
                float age = (burn * 3 + i * .137f) % 1;
                int x = (int)((i * 47 + visual.id * 13) % 140) + 2 + (int)(Math.sin(i + age * 5) * 5);
                int y = edge - (int)(age * 46);
                int alpha = (int)((1 - age) * 200);
                g.fill(x, y, x + 2, y + 2, (alpha << 24) | (i % 3 == 0 ? 0xFFBC65 : 0xB9B6AF));
            }
        }
        g.flush(); g.pose().popPose();
        if (!blended) RenderSystem.disableBlend();
    }
    /** A permitted historical snapshot, rendered without creating another live card object. */
    public static void cardFace(GuiGraphics g, Font font, Battle.CardView card, String participantName) {
        Battle.Face face = card == null ? null : card.face();
        Battle.Stats stats = card == null ? null : card.visibleStats();
        net.minecraft.world.entity.LivingEntity participant = stats != null && stats.type() == CardDefinition.Type.HERO
                ? BattleCardArt.participant(card.controller()) : null;
        if (face != null && stats != null && stats.type() == CardDefinition.Type.HERO) face = new Battle.Face(
                participantName != null ? participantName : participant != null ? participant.getDisplayName().getString() : "Участник",
                face.description(), face.cost(), new Battle.Art("", "", "legendary", face.art() == null ? 0 : face.art().seed()));
        face(g, font, face, stats, participant);
    }
    /** Empty draw is a zone decoration, not a second card identity. */
    public static void emptyDraw(GuiGraphics g, float x, float y, float width, float height, float angle) {
        g.flush(); boolean blended = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        boolean depthMask = org.lwjgl.opengl.GL11.glGetBoolean(org.lwjgl.opengl.GL11.GL_DEPTH_WRITEMASK);
        RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.depthMask(false); RenderSystem.setShaderColor(1, 1, 1, .18f);
        g.pose().pushPose(); g.pose().translate(x, y, 20);
        g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(angle)));
        g.pose().scale(width / 144, height / 200, 1); g.pose().translate(-72, -100, 0);
        g.blit(BACK, 0, 0, 0, 0, 144, 200, 144, 200); g.flush(); g.pose().popPose();
        RenderSystem.setShaderColor(1, 1, 1, 1); RenderSystem.depthMask(depthMask);
        if (!blended) RenderSystem.disableBlend();
    }
    public static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats) {
        face(g, font, face, stats, null);
    }
    public static void backThumbnail(GuiGraphics g, int x, int y, int size, float radius) {
        RoundedArtQuad.draw(g, net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),
                x, y, size, size, radius, 0, 0, 1, 1);
    }
    private static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, net.minecraft.world.entity.LivingEntity participant) {
        if (face == null) { g.blit(BACK, 0, 0, 0, 0, 144, 200, 144, 200); g.flush(); return; }
        g.blit(NEUTRAL, 0, 0, 0, 0, 144, 200, 144, 200); g.flush();
        BattleCardArt.render(g, face.art(), participant); g.flush();
        String frame = face.art() == null ? "common" : face.art().frame();
        int color = switch (frame) { case "rare" -> -12814104; case "mythic" -> -5945119; case "legendary" -> -873442; default -> -6906193; };
        RenderSystem.setShaderColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        g.blit(ACCENT, 0, 0, 0, 0, 144, 200, 144, 200); g.flush(); RenderSystem.setShaderColor(1, 1, 1, 1);
        // The original texture already supplies the cost circle, title ribbon and description area.
        fitted(g, font, Integer.toString(face.cost()), 12.5f, 6.9f, 16, 0xFFFFFFFF, 1.35f, true);
        int stars = switch (frame) { case "rare" -> 2; case "mythic" -> 3; case "legendary" -> 4; default -> 1; };
        float titleScale = Math.min(1, (126 - stars * 6) / (float)Math.max(1, font.width(face.name())));
        g.pose().pushPose(); g.pose().translate(9, 99 + (13 - 9 * titleScale) / 2 + .5f, 2); g.pose().scale(titleScale, titleScale, 1);
        g.drawString(font, face.name(), 0, 0, 0xFFFFFFFF, true); g.pose().popPose();
        for (int i = 0; i < stars; i++) {
            int x = 136 - stars * 6 + i * 6;
            g.fill(x + 2, 103, x + 3, 108, 0xFFFFFFFF); g.fill(x, 105, x + 5, 106, 0xFFFFFFFF);
        }
        String type = stats == null ? "" : switch (stats.type()) { case CREATURE -> "СУЩЕСТВО"; case HERO -> "ГЕРОЙ"; case WEAPON -> "ОРУЖИЕ"; case SPELL -> "ЧАРЫ"; };
        fitted(g, font, "• " + type + " •", 72, 118, 120, 0xFF1B8020, .82f, false);
        float textScale = 1.3f;
        List<FormattedCharSequence> lines;
        do { lines = font.split(Component.literal(face.description()), (int)(126 / textScale));
            if (lines.size() * 9.5f * textScale <= 66 || textScale <= .65f) break;
            textScale -= .03f;
        } while (true);
        int count = Math.min(lines.size(), (int)(66 / (9.5f * textScale)));
        float top = 128 + Math.max(0, (66 - count * 9.5f * textScale) / 2);
        g.pose().pushPose(); g.pose().translate(72, top, 2); g.pose().scale(textScale, textScale, 1);
        for (int i = 0; i < count; i++) g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, (int)(i * 9.5f), 0xFF222019, false);
        g.pose().popPose();
        if (stats != null) {
            if (stats.type() == CardDefinition.Type.CREATURE || stats.type() == CardDefinition.Type.WEAPON)
                stat(g, font, 23, stats.attack(), 0xFF493820, 0xFFB18C45);
            if (stats.type() != CardDefinition.Type.SPELL)
                stat(g, font, stats.type() == CardDefinition.Type.HERO ? 72 : 121,
                        stats.type() == CardDefinition.Type.WEAPON ? stats.durability() : stats.health(), 0xFF4A2531, 0xFFA35B70);
        }
        g.flush();
    }
    private static void stat(GuiGraphics g, Font font, int center, int number, int fill, int border) {
        String text = Integer.toString(number); int w = Math.max(30, Math.min(36, font.width(text) + 6)), x = center - w / 2;
        g.pose().pushPose(); g.pose().translate(0, 0, 3);
        g.fill(x + 2, 73, x + w - 2, 95, border); g.fill(x, 75, x + w, 93, border);
        g.fill(x + 2, 75, x + w - 2, 93, fill);
        fitted(g, font, text, center, 77, w - 4, 0xFFFFF6E7, 1.5f, true);
        g.pose().popPose();
    }
    private static void fitted(GuiGraphics g, Font font, String value, float center, float y, int width, int color, float maximum, boolean shadow) {
        float scale = Math.min(maximum, width / (float)Math.max(1, font.width(value)));
        g.pose().pushPose(); g.pose().translate(center, y, 2); g.pose().scale(scale, scale, 1);
        g.drawString(font, value, -font.width(value) / 2, 0, color, shadow); g.pose().popPose();
    }
}
