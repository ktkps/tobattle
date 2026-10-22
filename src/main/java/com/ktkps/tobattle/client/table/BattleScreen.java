package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.client.ClientBattleConnection;
import com.ktkps.tobattle.client.render.BattleCardRenderer;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Input and drawing only. Gestures, confirmed identities and animation each have their own owner. */
public final class BattleScreen extends Screen {
    private final ClientBattleConnection connection;
    private final com.ktkps.tobattle.client.ClientBattleSession session;
    private final BattlePresentation presentation;
    private final BattleInteraction input;
    private final HandPresentation hand = new HandPresentation();
    private final ActionHistoryBar history = new ActionHistoryBar();
    private BattleLayout layout;
    private BattleAnimator.Card hovered;
    private float mouseX, mouseY;
    private int hoverIndex = -1, galleryPage;
    private boolean menu;
    private UUID galleryChoice;
    private EndTurnButton endTurn;
    private List<Battle.CardView> inspected = List.of();
    private String inspectedTitle = "";
    public BattleScreen(com.ktkps.tobattle.client.ClientBattleSession session) {
        super(Component.literal("ToBattle")); this.session = session;
        connection = session.connection(); presentation = session.presentation(); input = session.interaction();
    }
    public boolean belongsTo(com.ktkps.tobattle.client.ClientBattleSession session) { return this.session == session; }
    @Override protected void init() {
        hand.clear();
        layout = new BattleLayout(width, height);
        session.resize(layout);
        endTurn = new EndTurnButton((int)layout.width - 118, (int)layout.height / 2 - 12, 82, 24,
                () -> input.send(Action.END_TURN, 0, null));
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void onClose() { menu = !menu; input.cancelGesture(); }
    @Override public void removed() { input.cancelGesture(); }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partialTick) {
        g.fillGradient(0, 0, width, height, 0x89141C23, 0xBA101B20);
    }
    private boolean inside(float x, float y, float left, float top, float w, float h) {
        return x >= left && x <= left + w && y >= top && y <= top + h;
    }
    @Override public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        mouseX = mx / layout.scale; mouseY = my / layout.scale;
        session.input(mouseX, mouseY);
        if (!inspected.isEmpty()) inspected = inspected.stream().map(card -> connection.state().cards().get(card.id()))
                .filter(Objects::nonNull).map(com.ktkps.tobattle.client.ClientBattleState.CardObject::confirmed)
                .filter(card -> card != null && card.zone() == Battle.Zone.DISCARD).toList();
        hovered = pick(mouseX, mouseY);
        hoverIndex = hovered == null ? -1 : presentation.hand(true).indexOf(hovered);
        session.advance(hoverIndex);
        UUID choiceToken = input.choice() == null ? null : input.choice().token();
        if (!Objects.equals(choiceToken, galleryChoice)) { galleryChoice = choiceToken; galleryPage = 0; }
        g.pose().pushPose(); g.pose().scale(layout.scale, layout.scale, 1);
        var view = presentation.view();
        if (view == null) { label(g, "Ожидание состояния партии…", layout.width / 2, layout.height / 2, 0xFFE6E1D5); g.pose().popPose(); return; }
        g.flush();
        boolean blended = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        piles(g);
        arrows(g);
        var cards = orderedCards();
        int layer = 100;
        for (var card : cards) if (card != hovered && card.id != input.held()) { drawCard(g, card, layer); layer += 25; }
        if (hovered != null && hovered.id != input.held() && cards.contains(hovered)) { drawCard(g, hovered, layer); layer += 25; }
        var held = presentation.card(input.held()); if (held != null && cards.contains(held)) drawCard(g, held, layer);
        g.flush(); g.pose().pushPose(); g.pose().translate(0, 0, 2000);
        resources(g, view.resources(), true); resources(g, view.opponentResources(), false);
        if (presentation.turnBanner() > 0 && input.choice() == null) label(g,
                view.activePlayer().equals(presentation.viewer()) ? "Ваш ход" : "Ход соперника", layout.width / 2, layout.height / 2 - 20, 0xFFF1D39A);
        endTurn.updateState(view.activePlayer().equals(presentation.viewer()),
                input.ready() && view.stage() == Battle.Stage.ACTIVE, connection.state().secondsRemaining());
        endTurn.render(g, (int)mouseX, (int)mouseY, partialTick);
        history.render(g, font, presentation, layout.width, layout.height, mouseX, mouseY, this::participantName,
                !menu && inspected.isEmpty() && input.choice() == null && !input.dragging());
        if (!input.feedback().isEmpty()) label(g, input.feedback(), layout.width / 2, layout.height - 112, 0xFFFFB99F);
        if (!connection.state().available()) label(g, "Восстановление связи…", layout.width / 2, 70, 0xFFFFCF82);
        if (input.dragging() && held != null && held.shown().zone() == Battle.Zone.HAND) dropFeedback(g, held);
        if (!menu && inspected.isEmpty()) choices(g);
        if (!menu && inspected.isEmpty() && input.choice() == null && !input.dragging()) pileTooltip(g);
        if (!inspected.isEmpty()) inspect(g);
        if (view.stage() == Battle.Stage.FINISHED && !presentation.busy()) {
            g.pose().pushPose(); g.pose().translate(0, 0, 2300); outcome(g, view); g.pose().popPose();
        }
        if (view.stage() == Battle.Stage.FAULTED) {
            label(g, "Бой остановлен из-за ошибки", layout.width / 2, layout.height / 2, 0xFFFFB99F);
            button(g, "Завершить", layout.width / 2 - 70, layout.height / 2 + 24, 140, 24, input.ready());
        }
        if (menu) { g.pose().pushPose(); g.pose().translate(0, 0, 2500); settings(g); g.pose().popPose(); }
        g.flush(); g.pose().popPose(); g.pose().popPose();
        if (!blended) com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }
    private String participantName(UUID participant) {
        var info = connection.state().sessionInfo();
        return info == null ? null : info.participants().stream().filter(member -> member.id().equals(participant))
                .map(com.ktkps.tobattle.network.BattleProtocol.ParticipantInfo::name).findFirst().orElse(null);
    }
    private void drawCard(GuiGraphics g, BattleAnimator.Card card, int layer) {
        String name = participantName(card.shown().controller());
        BattleCardRenderer.render(g, font, card, input.candidate(card.id), input.selectedCard(card.id), layer, name, !card.shown().controller().equals(presentation.viewer()));
        attackMarker(g, card, layer + 6);
        g.pose().pushPose(); g.pose().translate(0, 0, layer + 8);
        if (card.numberLife > 0 && card.healthDelta != 0) label(g, (card.healthDelta > 0 ? "+" : "") + card.healthDelta,
                card.x(), card.y() - 12 - (1 - card.numberLife / .8f) * 24, card.healthDelta > 0 ? 0xFF97E2A1 : 0xFFFF9B84);
        if (input.selectedCard(card.id) && input.choice() != null && input.choice().ordered()) {
            int index = input.choice().options().stream().filter(option -> option.card() == card.id).findFirst().orElseThrow().index();
            label(g, Integer.toString(input.selected().indexOf(index) + 1), card.x(), card.y(), 0xFFFFCF77);
        }
        g.flush(); g.pose().popPose();
    }
    private List<BattleAnimator.Card> orderedCards() {
        var cards = new ArrayList<>(presentation.visibleCards());
        cards.sort(Comparator.comparingInt((BattleAnimator.Card card) -> card.shown().zone() != Battle.Zone.HAND ? 1
                : card.shown().controller().equals(presentation.viewer()) ? 2 : 0)
                .thenComparingLong(card -> card.shown().zone() == Battle.Zone.PLAY_AREA ? card.stackOrder : 0));
        return cards;
    }
    private boolean markerShown(BattleAnimator.Card card) {
        var stats = card.shown() == null ? null : card.shown().visibleStats();
        if (stats == null || card.shown().zone() != Battle.Zone.PLAY_AREA) return false;
        var view = presentation.view();
        if (view == null || !card.shown().controller().equals(view.activePlayer())
                || view.stage() != Battle.Stage.ACTIVE && view.stage() != Battle.Stage.ATTACKS) return false;
        return (stats.type() == com.ktkps.tobattle.core.CardDefinition.Type.CREATURE
                || stats.type() == com.ktkps.tobattle.core.CardDefinition.Type.HERO)
                && (stats.attackReady() || stats.attackSkipped());
    }
    private BattleLayout.Point markerPoint(BattleAnimator.Card card) {
        double angle = Math.toRadians(card.angle()); float offset = card.height / 2 + 6;
        return new BattleLayout.Point(card.x() + (float)Math.sin(angle) * offset, card.y() - (float)Math.cos(angle) * offset, card.angle());
    }
    private BattleAnimator.Card markerAt(float x, float y) {
        var cards = orderedCards();
        for (int i = cards.size() - 1; i >= 0; i--) {
            var card = cards.get(i); if (!markerShown(card)) continue;
            var point = markerPoint(card);
            if (BattleLayout.hit(x, y, point.x(), point.y(), point.angle(), card.width + 4, 12)) return card;
        }
        return null;
    }
    private void attackMarker(GuiGraphics g, BattleAnimator.Card card, int layer) {
        if (!markerShown(card)) return;
        var point = markerPoint(card); var stats = card.shown().visibleStats();
        g.pose().pushPose(); g.pose().translate(point.x(), point.y(), layer);
        g.pose().mulPose(new org.joml.Quaternionf().rotateZ((float)Math.toRadians(point.angle())));
        int w = Math.round(card.width), left = -w / 2;
        if (stats.attackSkipped()) {
            markerBand(g, left, -1, w, 3, 0xFF92999F);
        } else {
            float half = w / 2f;
            for (int x = left; x < left + w; x++) {
                int y = Math.round(Math.abs(x + .5f) / half * 5 - 3);
                g.fill(x, y, x + 1, y + 2, 0xFFFFE6A9);
            }
        }
        g.flush(); g.pose().popPose();
    }
    private static void markerBand(GuiGraphics g, int x, int y, int width, int height, int color) {
        float radius = height / 2f;
        for (int row = 0; row < height; row++) {
            float dy = row + .5f - radius;
            float inset = radius - (float)Math.sqrt(Math.max(0, radius * radius - dy * dy));
            g.fill(x + (int)Math.floor(inset), y + row, x + width - (int)Math.floor(inset), y + row + 1, color);
        }
    }
    private List<BattleAnimator.Card> pileCards(Battle.Zone zone, boolean own) {
        return presentation.cards().stream().filter(card -> !card.retired && !card.inFlight && card.shown() != null && card.shown().zone() == zone
                && card.shown().controller().equals(presentation.viewer()) == own).sorted(Comparator.comparingLong(card -> card.shown().zoneOrder())).toList();
    }
    private void piles(GuiGraphics g) {
        for (boolean own : List.of(true, false)) for (Battle.Zone zone : List.of(Battle.Zone.DRAW, Battle.Zone.DISCARD)) {
            var point = layout.pile(zone, own); var pile = pileCards(zone, own);
            if (!pile.isEmpty()) drawCard(g, pile.getLast(), 20);
            else if (zone == Battle.Zone.DRAW) BattleCardRenderer.emptyDraw(g, point.x(), point.y(),
                    layout.cardWidth, layout.cardHeight, point.angle() + (own ? 0 : 180));
        }
    }
    private void pileTooltip(GuiGraphics g) {
        for (boolean own : List.of(true, false)) for (Battle.Zone zone : List.of(Battle.Zone.DRAW, Battle.Zone.DISCARD)) {
            var point = layout.pile(zone, own); int count = pileCards(zone, own).size();
            if (zone == Battle.Zone.DISCARD && count == 0) continue;
            if (!BattleLayout.hit(mouseX, mouseY, point.x(), point.y(), point.angle(), layout.cardWidth, layout.cardHeight)) continue;
            int rem100 = count % 100, rem10 = count % 10;
            String word = rem100 >= 11 && rem100 <= 14 ? "карт" : rem10 == 1 ? "карта" : rem10 >= 2 && rem10 <= 4 ? "карты" : "карт";
            String text = (zone == Battle.Zone.DRAW ? "Добор: " : "Сброс: ") + count + " " + word;
            int w = font.width(text) + 12;
            int x = (int)Math.clamp(mouseX + 12, 4, layout.width - w - 4);
            int y = (int)Math.clamp(mouseY + 10, 4, layout.height - 22);
            g.pose().pushPose(); g.pose().translate(0, 0, 2300);
            g.fill(x, y, x + w, y + 18, 0xF210141E); g.renderOutline(x, y, w, 18, 0xFF445577);
            g.drawString(font, text, x + 6, y + 5, 0xFFE5E1D7, false); g.flush(); g.pose().popPose();
            return;
        }
    }
    private void resources(GuiGraphics g, Map<String, Integer> values, boolean own) {
        float x = 8, y = own ? layout.height - 25 : 8;
        int energy = Math.max(0, values.getOrDefault("energy", 0)), maximum = Math.max(0, values.getOrDefault("maximum_energy", 0));
        int slots = Math.max(energy, maximum);
        String text = energy + "/" + maximum;
        g.drawString(font, text, (int)x, (int)y + 5, own ? 0xFF44FF88 : 0xFF55DDFF, true);
        int start = (int)x + font.width(text) + 6;
        int columns = Math.max(1, ((int)layout.width / 3 - start) / 14);
        for (int i = 0; i < slots; i++) {
            var texture = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/energy/emerald_" + (i < energy ? "full" : "empty") + ".png");
            int row = i / columns;
            g.blit(texture, start + (i % columns) * 14, (int)y + (own ? -row : row) * 16, 14, 14, 0, 0, 16, 16, 16, 16);
        }
        int row = 0;
        for (var entry : new TreeMap<>(values).entrySet()) if (entry.getKey().startsWith("token:") && entry.getValue() != 0) {
            float tx = layout.width - 138, ty = own ? layout.height - 42 + row * 12 : 28 + row * 12;
            g.fill((int)tx, (int)ty, (int)tx + 9, (int)ty + 9, 0xFFC6A46A);
            String token = entry.getKey().substring(6);
            var lines = font.split(Component.literal(entry.getValue() + " " + token), 90);
            if (!lines.isEmpty()) g.drawString(font, lines.getFirst(), (int)tx + 13, (int)ty + 1, 0xFFE1D1B4, false);
            row++;
        }
    }
    private void arrows(GuiGraphics g) {
        for (var card : presentation.visibleCards()) if (card == hovered && card.shown().visibleStats() != null && card.shown().visibleStats().attackReady() && card.shown().attackTarget() != null && card.shown().zone() == Battle.Zone.PLAY_AREA) {
            var target = presentation.card(card.shown().attackTarget());
            if (target == null || target.retired) continue;
            float dx = target.x() - card.x(), dy = target.y() - card.y(), length = (float)Math.hypot(dx, dy);
            if (length < 1) continue;
            float start = card.height / 2 + 3;
            for (float t = start; t < length - target.height / 2; t += 7) {
                int x = (int)(card.x() + dx / length * t), y = (int)(card.y() + dy / length * t);
                g.fill(x - 1, y - 1, x + 1, y + 1, 0xAAE5C488);
            }
        }
    }
    private BattleAnimator.Card pick(float x, float y) {
        if (input.dragging() || menu || !inspected.isEmpty() || input.choice() != null) hand.clear();
        else {
            var handCard = hand.pick(layout, presentation.hand(true), x, y);
            if (handCard != null) return handCard;
        }
        var marker = markerAt(x, y); if (marker != null) return marker;
        var cards = orderedCards();
        for (int i = cards.size() - 1; i >= 0; i--) {
            var card = cards.get(i);
            if (card.shown().zone() == Battle.Zone.HAND && card.shown().controller().equals(presentation.viewer())) continue;
            if (BattleLayout.hit(x, y, card.x(), card.y(), card.angle(), card.width, card.height)) return card;
        }
        return null;
    }
    private void dropFeedback(GuiGraphics g, BattleAnimator.Card card) {
        var drop = layout.drop(card.x(), card.y());
        if (drop == BattleLayout.Drop.SACRIFICE) g.renderOutline(1, 1, (int)layout.width - 2, (int)layout.height - 2, 0xFFDB874C);
        if (drop == BattleLayout.Drop.PLAY) g.renderOutline(85, 38, (int)layout.width - 210, (int)layout.height - 96, 0x4474CDB2);
    }
    private void choices(GuiGraphics g) {
        var choice = input.choice(); if (choice == null || presentation.busy()) return;
        label(g, choice.prompt(), layout.width / 2, 42, 0xFFFFD99A);
        if (!input.boardChoice()) {
            g.fill(78, 66, (int)layout.width - 78, (int)layout.height - 80, 0xE0141C22);
            int first = galleryPage * 5;
            for (int index = first; index < Math.min(first + 5, choice.options().size()); index++) {
                var option = choice.options().get(index);
                float x = galleryX(index, choice.options().size());
                g.pose().pushPose(); g.pose().translate(x - 36, layout.height / 2 - 76, 200); g.pose().scale(.5f, .5f, 1);
                BattleCardRenderer.face(g, font, option.face(), option.stats());
                if (input.selected().contains(index)) g.renderOutline(-3, -3, 150, 206, 0xFFFFCC66);
                g.pose().popPose();
            }
            if (choice.options().size() > 5) {
                button(g, "‹", layout.width / 2 - 245, layout.height / 2 - 30, 30, 30, galleryPage > 0);
                button(g, "›", layout.width / 2 + 215, layout.height / 2 - 30, 30, 30, first + 5 < choice.options().size());
            }
        }
        button(g, "Подтвердить " + input.selected().size() + "/" + choice.maximum(), layout.width / 2 - 90, layout.height - 122, 180, 24, input.canConfirm());
        if (choice.cancelable()) button(g, "Отмена · ПКМ", layout.width / 2 - 70, layout.height - 96, 140, 20, input.ready());
    }
    private void inspect(GuiGraphics g) {
        g.fill(110, 70, (int)layout.width - 120, (int)layout.height - 85, 0xF0141C22);
        label(g, inspectedTitle, layout.width / 2, 80, 0xFFE6D7B6);
        int first = galleryPage * 5;
        for (int i = first; i < Math.min(first + 5, inspected.size()); i++) {
            var card = inspected.get(i); float x = galleryX(i, inspected.size());
            g.pose().pushPose(); g.pose().translate(x - 36, layout.height / 2 - 76, 200); g.pose().scale(.5f, .5f, 1);
            BattleCardRenderer.face(g, font, card.face(), card.visibleStats()); g.pose().popPose();
        }
        button(g, "Закрыть", layout.width / 2 - 60, layout.height - 120, 120, 20, true);
        button(g, "‹", layout.width / 2 - 245, layout.height / 2 - 30, 30, 30, galleryPage > 0);
        button(g, "›", layout.width / 2 + 215, layout.height / 2 - 30, 30, 30, first + 5 < inspected.size());
    }
    private void outcome(GuiGraphics g, Battle.View view) {
        g.fill(0, 0, (int)layout.width, (int)layout.height, 0xAA0C1319);
        label(g, view.draw() ? "Ничья" : presentation.viewer().equals(view.winner()) ? "Победа" : "Поражение", layout.width / 2, layout.height / 2 - 20, 0xFFFFD99A);
        button(g, "Подтвердить", layout.width / 2 - 90, layout.height / 2 + 14, 180, 30, input.ready());
    }
    private void settings(GuiGraphics g) {
        g.fill(0, 0, (int)layout.width, (int)layout.height, 0x88000000);
        int x = (int)layout.width / 2 - 110, y = (int)layout.height / 2 - 45;
        g.fill(x, y, x + 220, y + 90, 0xF60E121D); g.renderOutline(x, y, 220, 90, 0xFF4A689A);
        g.fill(x + 2, y + 2, x + 218, y + 4, 0xFF658DD8);
        label(g, "Сдаться?", layout.width / 2, y + 12, 0xFFFF5555);
        label(g, "Будет засчитано поражение", layout.width / 2, y + 33, 0xFFCCDDEE);
        g.fill(x + 18, y + 58, x + 102, y + 78, 0xDD400E0E);
        g.renderOutline(x + 18, y + 58, 84, 20, 0xFFCC3333);
        button(g, "Сдаться", x + 18, y + 58, 84, 20, input.canSurrender());
        g.fill(x + 118, y + 58, x + 202, y + 78, 0xDD182234);
        g.renderOutline(x + 118, y + 58, 84, 20, 0xFF447799);
        button(g, "Отмена", x + 118, y + 58, 84, 20, true);
    }
    private void label(GuiGraphics g, String text, float x, float y, int color) { g.drawCenteredString(font, text, (int)x, (int)y, color); }
    private void button(GuiGraphics g, String text, float x, float y, float w, float h, boolean enabled) {
        boolean hover = enabled && inside(mouseX, mouseY, x, y, w, h);
        label(g, text, x + w / 2, y + h / 2 - 4, !enabled ? 0xFF78827F : hover ? 0xFFFFD392 : 0xFFE4DED1);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        float mx = (float)x / layout.scale, my = (float)y / layout.scale;
        var view = presentation.view(); if (view == null) return true;
        if (menu) {
            float dx = layout.width / 2 - 110, dy = layout.height / 2 - 45;
            if (button == 1 || inside(mx, my, dx + 118, dy + 58, 84, 20)) menu = false;
            else if (button == 0 && inside(mx, my, dx + 18, dy + 58, 84, 20)) { input.send(Action.SURRENDER, 0, null); menu = false; }
            return true;
        }
        if (view.stage() == Battle.Stage.FINISHED || view.stage() == Battle.Stage.FAULTED) {
            if (!presentation.busy() && button == 0) input.send(Action.ACKNOWLEDGE_RESULT, 0, null);
            return true;
        }
        if (button == 1) {
            if (!inspected.isEmpty()) { inspected = List.of(); return true; }
            if (input.dragging()) { input.cancelGesture(); return true; }
            if (input.choice() != null) { input.choose(true); return true; }
            var card = pick(mx, my);
            if (card != null && card.shown().zone() == Battle.Zone.PLAY_AREA && card.shown().controller().equals(presentation.viewer())
                    && card.shown().visibleStats() != null && (card.shown().visibleStats().attackReady() || card.shown().visibleStats().attackSkipped()))
                input.send(Action.TOGGLE_ATTACK_SKIP, card.id, null);
            return true;
        }
        if (button != 0) return true;
        if (!inspected.isEmpty()) {
            if (inside(mx, my, layout.width / 2 - 60, layout.height - 120, 120, 20)) inspected = List.of();
            else pageClick(mx, my, inspected.size());
            return true;
        }
        if (endTurn.mouseClicked(mx, my, button)) return true;
        if (input.choice() == null) {
            var marker = markerAt(mx, my);
            if (marker != null && marker.shown().controller().equals(presentation.viewer())) {
                input.send(Action.TOGGLE_ATTACK_SKIP, marker.id, null); return true;
            }
        }
        var choice = input.choice();
        if (choice != null && !presentation.busy()) {
            if (inside(mx, my, layout.width / 2 - 90, layout.height - 122, 180, 24)) { input.choose(false); return true; }
            if (choice.cancelable() && inside(mx, my, layout.width / 2 - 70, layout.height - 96, 140, 20)) { input.choose(true); return true; }
            if (!input.boardChoice()) {
                pageClick(mx, my, choice.options().size());
                for (int i = galleryPage * 5; i < Math.min(galleryPage * 5 + 5, choice.options().size()); i++)
                    if (inside(mx, my, galleryX(i, choice.options().size()) - 36, layout.height / 2 - 76, 72, 100)) input.select(i);
                return true;
            }
        }
        var card = pick(mx, my);
        if (input.press(card, mx, my)) return true;
        if (choice == null) for (boolean own : List.of(true, false)) {
            var point = layout.pile(Battle.Zone.DISCARD, own);
            if (!pileCards(Battle.Zone.DISCARD, own).isEmpty() && BattleLayout.hit(mx, my, point.x(), point.y(), point.angle(), layout.cardWidth, layout.cardHeight)) {
                inspected = connection.state().view().cards().stream().filter(candidate -> candidate.zone() == Battle.Zone.DISCARD
                        && candidate.controller().equals(presentation.viewer()) == own).toList();
                inspectedTitle = own ? "Ваш сброс" : "Сброс соперника"; galleryPage = 0;
            }
        }
        return true;
    }
    private void pageClick(float x, float y, int count) {
        if (inside(x, y, layout.width / 2 - 245, layout.height / 2 - 30, 30, 30)) galleryPage = Math.max(0, galleryPage - 1);
        if (inside(x, y, layout.width / 2 + 215, layout.height / 2 - 30, 30, 30)) galleryPage = Math.min(Math.max(0, (count - 1) / 5), galleryPage + 1);
    }
    private float galleryX(int index, int count) {
        int first = galleryPage * 5, visible = Math.min(5, count - first);
        return layout.width / 2 + (index - first - (visible - 1) / 2f) * 84;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0) input.move((float)x / layout.scale, (float)y / layout.scale); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) input.release((float)x / layout.scale, (float)y / layout.scale, layout); return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) { if (!history.scroll(vertical)) input.rotate(vertical); return true; }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_T || key == GLFW.GLFW_KEY_SLASH) {
            input.cancelGesture(); minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen(key == GLFW.GLFW_KEY_SLASH ? "/" : "")); return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (!inspected.isEmpty()) inspected = List.of();
            else if (input.dragging()) input.cancelGesture();
            else if (input.choice() != null && input.choice().cancelable()) input.choose(true);
            else onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
