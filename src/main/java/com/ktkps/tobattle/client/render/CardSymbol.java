package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Standard Unicode symbols present in Minecraft's small monochrome bitmap font. */
enum CardSymbol {
    HERO("\u2691"), CREATURE("\u2620"), BUILDING("\u2302"), SPELL("\u26A1"), WEAPON("\u2694"),
    RANGED("\uD83C\uDFF9"), HEALTH("\u2665"), DURABILITY("\uD83D\uDEE1"), STAR("\u2605");

    private final String text;

    CardSymbol(String text) {
        this.text = text;
    }

    static CardSymbol type(CardDefinition.Type type) {
        return switch (type) {
            case HERO -> HERO;
            case CREATURE -> CREATURE;
            case BUILDING -> BUILDING;
            case SPELL -> SPELL;
            case WEAPON -> WEAPON;
        };
    }

    void draw(GuiGraphics graphics, Font font, float center, float top, float size, int color) {
        try (var pose = GuiRenderScope.pose(graphics)) {
            float scale = size / 8;
            graphics.pose().translate(center, top, 3);
            graphics.pose().scale(scale, scale, 1);
            // Advance includes a trailing pixel; center the visible glyph instead of that padding.
            graphics.pose().translate(-(font.width(text) - 1) / 2f, 0, 0);
            graphics.drawString(font, text, 0, 0, color, false);
        }
    }
}
