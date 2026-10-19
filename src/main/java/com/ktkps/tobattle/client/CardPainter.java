package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.UUID;

/** Procedural first card skin. Every label and stat comes from permitted server data. */
final class CardPainter {
    private final Font font;
    CardPainter(Font font) { this.font = font; }
    void draw(GuiGraphics graphics, ClientBattleState.CardObject object, UUID viewer, boolean hovered, long now) {
        Battle.CardView card = object.appearance();
        if (card == null || object.alpha < .04 || !object.positioned) return;
        double x = object.x, y = object.y;
        if (object.attackTo != null) {
            x += (object.attackTo.x - object.x) * .65 * object.lunge;
            y += (object.attackTo.y - object.y) * .65 * object.lunge;
        }
        graphics.pose().pushPose(); graphics.pose().translate(x, y, 20);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) object.angle));
        if (card.zone() == Battle.Zone.PLAY_AREA && object.width < 50) {
            mini(graphics, card, viewer, object, hovered, now); graphics.pose().popPose(); return;
        }
        graphics.pose().scale((float) (object.width / 76), (float) (object.height / 110), 1);
        face(graphics, card, viewer, hovered, object.alpha, now < object.flashUntil);
        graphics.pose().popPose();
    }
    void preview(GuiGraphics graphics, Battle.CardView card, UUID viewer) {
        if (card == null || card.face() == null) return;
        graphics.pose().pushPose(); graphics.pose().translate(925, 215, 120); graphics.pose().scale(1.5f, 1.5f, 1);
        face(graphics, card, viewer, false, 1, false); graphics.pose().popPose();
        if (card.visibleStats() != null && card.visibleStats().attackSkipped()) {
            graphics.drawCenteredString(font, "Атака пропущена", 925, 299, 0xFFE4B778);
        }
        wrapped(graphics, card.face().description(), 870, 310, 115, 18, 0xFFD7DED6);
    }
    private void face(GuiGraphics graphics, Battle.CardView card, UUID viewer, boolean hover, double alpha, boolean hit) {
        int border = hover ? 0xFFE6C578 : card.controller().equals(viewer) ? 0xFF69ABBD : 0xFFC87E78;
        graphics.fill(-39, -56, 39, 56, color(border, alpha));
        if (card.face() == null || card.visibleStats() == null) {
            graphics.fill(-36, -53, 36, 53, color(0xFF243D47, alpha));
            graphics.fill(-29, -46, 29, 46, color(0xFF36555E, alpha));
            graphics.fill(-23, -40, 23, 40, color(0xFF1E353D, alpha));
            text(graphics, "T", 0, -8, 0xFFD2B57B, alpha); return;
        }
        Battle.Stats stats = card.visibleStats();
        graphics.fill(-36, -53, 36, 53, color(hit ? 0xFFE4B3A3 : 0xFFE1D7BB, alpha));
        graphics.fill(-32, -48, 32, -8, color(0xFF526E60, alpha));
        text(graphics, type(stats.type()), 0, -34, 0xFFF5EEDB, alpha);
        String name = font.plainSubstrByWidth(card.face().name(), 65);
        text(graphics, name, 0, -2, 0xFF24332E, alpha);
        graphics.pose().pushPose(); graphics.pose().scale(.7f, .7f, 1);
        wrapped(graphics, card.face().description(), -44, 15, 88, 4, color(0xFF354239, alpha));
        graphics.pose().popPose();
        graphics.fill(-40, -57, -21, -39, color(0xFF255F87, alpha));
        text(graphics, Integer.toString(card.face().cost()), -30, -53, 0xFFFFFFFF, alpha);
        if (stats.type() == CardDefinition.Type.CREATURE || stats.type() == CardDefinition.Type.WEAPON) {
            graphics.fill(-39, 39, -15, 56, color(0xFF9B712E, alpha)); text(graphics, Integer.toString(stats.attack()), -27, 43, 0xFFFFFFFF, alpha);
        }
        if (stats.type() != CardDefinition.Type.SPELL) {
            int value = stats.type() == CardDefinition.Type.WEAPON ? stats.durability() : stats.health();
            graphics.fill(15, 39, 39, 56, color(0xFF943F3D, alpha)); text(graphics, Integer.toString(value), 27, 43, 0xFFFFFFFF, alpha);
        }
        if (card.holder() != null) graphics.fill(-32, 34, 32, 36, color(0xFFE4B658, alpha));
        if (stats.attackSkipped()) {
            graphics.fill(-32, 27, 32, 38, color(0xFF534339, alpha));
            text(graphics, "ПРОПУСК", 0, 29, 0xFFFFD39A, alpha);
        }
    }
    private void mini(GuiGraphics graphics, Battle.CardView card, UUID viewer, ClientBattleState.CardObject object, boolean hovered, long now) {
        int w = (int) object.width / 2, h = (int) object.height / 2;
        int border = hovered ? 0xFFE6C578 : card.controller().equals(viewer) ? 0xFF69ABBD : 0xFFC87E78;
        graphics.fill(-w - 1, -h - 1, w + 1, h + 1, color(border, object.alpha));
        graphics.fill(-w + 1, -h + 1, w - 1, h - 1, color(now < object.flashUntil ? 0xFFBA6254 : 0xFF46685A, object.alpha));
        if (object.width < 22) return;
        if (card.visibleStats() == null || card.face() == null) { text(graphics, "T", 0, -4, 0xFFE7D8AE, object.alpha); return; }
        text(graphics, type(card.visibleStats().type()).substring(0, 1), 0, -5, 0xFFF5EEDB, object.alpha);
        badge(graphics, Integer.toString(card.face().cost()), -w + 5, -h + 5, 0xFF255F87, object.alpha);
        var stats = card.visibleStats();
        if (stats.type() == CardDefinition.Type.CREATURE || stats.type() == CardDefinition.Type.WEAPON) badge(graphics, Integer.toString(stats.attack()), -w + 5, h - 5, 0xFF9B712E, object.alpha);
        if (stats.type() != CardDefinition.Type.SPELL) badge(graphics, Integer.toString(stats.type() == CardDefinition.Type.WEAPON ? stats.durability() : stats.health()), w - 5, h - 5, 0xFF943F3D, object.alpha);
        if (card.holder() != null) graphics.fill(-w, -h - 3, w, -h - 1, color(0xFFE4B658, object.alpha));
    }
    private void badge(GuiGraphics graphics, String value, int x, int y, int color, double alpha) {
        int half = Math.max(6, font.width(value) / 2 + 2);
        graphics.fill(x - half, y - 6, x + half, y + 6, color(color, alpha)); text(graphics, value, x, y - 4, 0xFFFFFFFF, alpha);
    }
    private void wrapped(GuiGraphics graphics, String text, int x, int y, int width, int limit, int color) {
        int line = 0;
        for (var part : font.split(net.minecraft.network.chat.Component.literal(text), width)) {
            if (line == limit) break;
            graphics.drawString(font, part, x, y + line++ * 9, color, false);
        }
    }
    void indicator(GuiGraphics graphics, ClientBattleState.CardObject object, boolean ray) {
        if (object.shown == null || object.alpha < .95) return;
        boolean skipped = object.shown.visibleStats() != null && object.shown.visibleStats().attackSkipped();
        if (!skipped && object.shown.attackTarget() == null) return;
        graphics.pose().pushPose(); graphics.pose().translate(object.x, object.y, 100);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) object.angle));
        float half = (float) (object.width / 2), top = (float) (-object.height / 2 - 4);
        if (skipped) {
            line(graphics, -4, top - 8, 4, top, 2, 0xFFE4B778);
            line(graphics, 4, top - 8, -4, top, 2, 0xFFE4B778);
            graphics.pose().popPose(); return;
        }
        line(graphics, -half, top, 0, top - 6, 1.5, 0xFFE8C879);
        line(graphics, 0, top - 6, half, top, 1.5, 0xFFE8C879);
        if (ray) line(graphics, 0, top - 6, 0, top - 150, .7, 0x779EDBD7);
        graphics.pose().popPose();
    }
    static void line(GuiGraphics graphics, double x1, double y1, double x2, double y2, double thickness, int color) {
        double dx = x2 - x1, dy = y2 - y1;
        graphics.pose().pushPose(); graphics.pose().translate(x1, y1, 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) Math.toDegrees(Math.atan2(dy, dx))));
        graphics.fill(0, -(int) Math.ceil(thickness / 2), (int) Math.ceil(Math.hypot(dx, dy)), (int) Math.ceil(thickness / 2), color);
        graphics.pose().popPose();
    }
    private void text(GuiGraphics graphics, String text, int x, int y, int color, double alpha) {
        graphics.drawString(font, text, x - font.width(text) / 2, y, color(color, alpha), false);
    }
    private static int color(int color, double alpha) { return ((int) (((color >>> 24) & 255) * alpha) << 24) | color & 0xFFFFFF; }
    private static String type(CardDefinition.Type type) {
        return switch (type) { case HERO -> "ГЕРОЙ"; case CREATURE -> "СУЩЕСТВО"; case SPELL -> "ЧАРЫ"; case WEAPON -> "ОРУЖИЕ"; };
    }
}
