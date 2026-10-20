package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.List;
import java.util.UUID;

/** Table UI translates input and renders model objects; all gameplay requests go through TableControls. */
public final class BattleScreen extends Screen {
    private final ClientBattleConnection connection;
    private final TableControls controls;
    private double scale, originX, originY, zoom = 1;
    private long renderedAt;
    private TableLayout layout;
    private TableLayout.ZoneBox inspection;
    private int page;
    private List<TableLayout.Slot> slots = List.of();
    private ClientBattleState.CardObject hovered;
    private Button end, sync, surrender, confirmSurrender, cancelSurrender;
    private boolean surrenderConfirmation;
    private Button choiceConfirm, choiceCancel;
    private int choicePage;
    private UUID shownChoice;
    public BattleScreen(ClientBattleConnection connection, TableControls controls) {
        super(Component.literal("ToBattle")); this.connection = connection; this.controls = controls;
    }
    private ClientBattleState model() { return connection.state(); }
    private UUID viewer() { return minecraft.player.getUUID(); }
    @Override protected void init() {
        scale = Math.max(.01, Math.min(width / TableLayout.WIDTH, height / TableLayout.HEIGHT));
        originX = (width - TableLayout.WIDTH * scale) / 2; originY = (height - TableLayout.HEIGHT * scale) / 2;
        end = button("Завершить ход", 865, 645, 120, 24, () -> controls.endTurn());
        sync = button("Обновить", 865, 673, 72, 21, () -> { controls.cancel(); connection.synchronize(); });
        button("×", 943, 673, 42, 21, this::onClose);
        surrender = button("Сдаться", 865, 445, 120, 24, () -> { controls.cancel(); surrenderConfirmation = true; });
        confirmSurrender = button("Да, сдаться", 865, 473, 120, 24, () -> { controls.surrender(); surrenderConfirmation = false; });
        cancelSurrender = button("Отмена", 865, 501, 120, 24, () -> surrenderConfirmation = false);
        confirmSurrender.visible = cancelSurrender.visible = false;
        choiceConfirm = button("Подтвердить", 350, 474, 140, 24, () -> controls.confirmChoice(false));
        choiceCancel = button("Отменить", 510, 474, 140, 24, () -> controls.confirmChoice(true));
        choiceConfirm.visible = choiceCancel.visible = false;
    }
    @Override public void tick() {
        if (model().view() == null) onClose();
    }
    private Button button(String label, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), button -> action.run())
                .bounds(x, y, w, h).build());
    }
    private double cx(double mouseX) { return (mouseX - originX) / scale; }
    private double cy(double mouseY) { return (mouseY - originY) / scale; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF101B1B);
        long now = System.nanoTime(); double dt = renderedAt == 0 ? .05 : Math.min(.1, (now - renderedAt) / 1e9); renderedAt = now;
        model().animator().advance(now);
        graphics.pose().pushPose(); graphics.pose().translate(originX, originY, 0); graphics.pose().scale((float) scale, (float) scale, 1);
        double x = cx(mouseX), y = cy(mouseY);
        boolean running = model().view() != null && (model().view().stage() == Battle.Stage.ACTIVE || model().view().stage() == Battle.Stage.WAITING);
        if (!running) surrenderConfirmation = false;
        surrender.visible = running && !surrenderConfirmation;
        surrender.active = connection.ready();
        confirmSurrender.visible = cancelSurrender.visible = surrenderConfirmation;
        confirmSurrender.active = connection.ready() && !model().gesture.active();
        choiceConfirm.visible = choiceCancel.visible = false;
        if (model().view() == null || minecraft.player == null) {
            graphics.drawCenteredString(font, "Нет активной партии", 500, 310, 0xFFE3E9DE);
            end.active = false;
        } else {
            layout = new TableLayout(model(), viewer(), zoom);
            pointer(x, y);
            background(graphics);
            if (inspection != null) inspection = layout.zones().stream().filter(zone -> zone.zone() == inspection.zone()
                    && java.util.Objects.equals(zone.owner(), inspection.owner())).findFirst().orElse(null);
            slots = layout.slots(inspection, page);
            TableGesture gesture = model().gesture;
            for (TableLayout.Slot slot : slots) {
                boolean dragging = gesture.object == slot.object() && gesture.active() && !gesture.cancelled
                        && gesture.phase != TableGesture.Phase.GRAB;
                double px = dragging ? gesture.x + gesture.offsetX : slot.x();
                double py = dragging ? gesture.y + gesture.offsetY : slot.y();
                double angle = dragging && gesture.source == Battle.Zone.PLAY_AREA ? layout.screenAngle(gesture.pose.angle()) : slot.angle();
                model().animator().place(slot.object(), px, py, slot.width(), slot.height(), angle, dt, dragging);
            }
            hovered = cardAt(x, y);
            CardPainter painter = new CardPainter(font);
            for (var slot : slots) {
                if (slot.object() != gesture.object && (!insideInspection() || !inspected(slot.object()))) drawCard(graphics, painter, slot.object(), slot.object() == hovered, now);
            }
            for (var object : model().cards().values()) if (object.shown == null && object != gesture.object) drawCard(graphics, painter, object, false, now);
            if (inspection != null) {
                graphics.fill(145, 95, 855, 515, 0xEE182E2B);
                graphics.drawCenteredString(font, inspection.title() + " · " + inspection.count() + " · " + (page + 1) + "/" + Math.max(1, (inspection.count() + 17) / 18), 500, 105, 0xFFE7D6A9);
                for (var slot : slots) if (inspected(slot.object())) painter.draw(graphics, slot.object(), viewer(), slot.object() == hovered, now);
            }
            if (gesture.object != null) drawCard(graphics, painter, gesture.object, true, now);
            if (inspection == null) {
                clipBoard(graphics);
                for (var slot : slots) if (slot.object().shown != null && slot.object().shown.zone() == Battle.Zone.PLAY_AREA) painter.indicator(graphics, slot.object(), slot.object() == hovered);
                boolean confirmedAim = !gesture.active() || gesture.object == hovered && hovered != null && hovered.confirmed() != null
                        && java.util.Objects.equals(gesture.pose, hovered.confirmed().pose());
                if (hovered != null && hovered.shown != null && hovered.shown.attackTarget() != null && confirmedAim) {
                    var target = model().cards().get(hovered.shown.attackTarget());
                    if (target != null && target.shown != null) {
                        graphics.pose().pushPose(); graphics.pose().translate(target.x, target.y, 110);
                        graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) target.angle));
                        graphics.renderOutline((int) (-target.width / 2 - 3), (int) (-target.height / 2 - 3),
                                (int) target.width + 6, (int) target.height + 6, 0xFFE0BD69); graphics.pose().popPose();
                    }
                }
                graphics.disableScissor();
            }
            painter.preview(graphics, hovered == null ? null : hovered.shown(), viewer());
            end.active = !surrenderConfirmation && controls.interactive() && !gesture.active() && viewer().equals(model().view().activePlayer());
            sync.active = !surrenderConfirmation;
            String notice = controls.notice();
            if (!notice.isEmpty()) graphics.drawCenteredString(font, notice, 500, 536, 0xFFFFCC9B);
            String fatigue = model().animator().fatigueNotice(viewer());
            if (!fatigue.isEmpty()) graphics.drawCenteredString(font, fatigue, 500, 552, 0xFFFF9B83);
            if (model().view().stage() == Battle.Stage.WAITING) renderChoice(graphics);
            if (finished()) outcome(graphics);
        }
        graphics.pose().pushPose(); graphics.pose().translate(0, 0, 210);
        super.render(graphics, (int) x, (int) y, partialTick);
        graphics.pose().popPose();
        graphics.pose().popPose();
    }
    private void renderChoice(GuiGraphics graphics) {
        var choice = controls.choice();
        if (choice == null) {
            graphics.drawCenteredString(font, "Ожидание выбора другого участника…", 500, 535, 0xFFE8CF93); return;
        }
        if (!choice.token().equals(shownChoice)) { shownChoice = choice.token(); choicePage = 0; inspection = null; }
        graphics.pose().pushPose(); graphics.pose().translate(0, 0, 180);
        graphics.fill(145, 95, 855, 515, 0xF0182E2B);
        graphics.drawCenteredString(font, choice.prompt(), 500, 108, 0xFFE7D6A9);
        graphics.drawCenteredString(font, "Выбрано " + controls.selection().size() + " · от " + choice.minimum() + " до " + choice.maximum()
                + (choice.ordered() ? " · порядок: по кликам" : "") + " · страница " + (choicePage + 1), 500, 125, 0xFFB7C4B5);
        for (int slot = 0; slot < 8; slot++) {
            int index = choicePage * 8 + slot; if (index >= choice.options().size()) break;
            var option = choice.options().get(index); int x = 160 + slot % 2 * 340, y = 151 + slot / 2 * 77;
            int order = controls.selection().indexOf(index);
            graphics.fill(x, y, x + 330, y + 69, order >= 0 ? 0xFF426B4E : 0xFF243E38);
            String name = option.face() == null ? "Закрытая карта" : option.face().name() + " · " + option.face().cost();
            graphics.drawString(font, font.plainSubstrByWidth((order >= 0 ? "[" + (order + 1) + "] " : "") + name, 312), x + 8, y + 9, 0xFFE7D6A9);
            if (option.face() != null) {
                var stats = option.stats();
                String values = switch (stats.type()) {
                    case CREATURE -> "Атака " + stats.attack() + " · Здоровье " + stats.health() + "/" + stats.maximumHealth();
                    case HERO -> "Здоровье " + stats.health() + "/" + stats.maximumHealth();
                    case WEAPON -> "Атака " + stats.attack() + " · Прочность " + stats.durability();
                    case SPELL -> "Чары";
                };
                graphics.drawString(font, values, x + 8, y + 24, 0xFFC9D8C5);
                graphics.drawWordWrap(font, Component.literal(font.plainSubstrByWidth(option.face().description(), 570)), x + 8, y + 39, 310, 0xFFB7C4B5);
            }
        }
        graphics.pose().popPose();
        choiceConfirm.visible = true; choiceCancel.visible = choice.cancelable();
        choiceConfirm.active = !surrenderConfirmation && controls.choosing() && controls.selection().size() >= choice.minimum() && controls.selection().size() <= choice.maximum();
        choiceCancel.active = !surrenderConfirmation && controls.choosing();
    }
    private void clipBoard(GuiGraphics graphics) {
        var box = TableLayout.FIELD;
        graphics.enableScissor((int) (originX + box.x() * scale), (int) (originY + box.y() * scale),
                (int) (originX + (box.x() + box.width()) * scale), (int) (originY + (box.y() + box.height()) * scale));
    }
    private void drawCard(GuiGraphics graphics, CardPainter painter, ClientBattleState.CardObject object, boolean hover, long now) {
        boolean board = object.appearance() != null && object.appearance().zone() == Battle.Zone.PLAY_AREA;
        if (board) clipBoard(graphics);
        painter.draw(graphics, object, viewer(), hover, now);
        if (board) graphics.disableScissor();
    }
    private ClientBattleState.CardObject cardAt(double x, double y) {
        for (int index = slots.size() - 1; index >= 0; index--) {
            var object = slots.get(index).object();
            if (object.shown != null && object.alpha > .5 && (!insideInspection() || inspected(object))
                    && (object.shown.zone() != Battle.Zone.PLAY_AREA || TableLayout.FIELD.contains(x, y))
                    && TableLayout.hit(object, x, y)) return object;
        }
        return null;
    }
    private boolean insideInspection() { return inspection != null; }
    private boolean inspected(ClientBattleState.CardObject object) {
        return inspection != null && object.shown != null && object.shown.zone() == inspection.zone()
                && (inspection.owner() == null || object.shown.controller().equals(inspection.owner()));
    }
    private void background(GuiGraphics graphics) {
        graphics.fill(8, 8, 992, 692, 0xFF1B302C);
        graphics.fill(142, 92, 858, 518, 0xFF967C4B); graphics.fill(145, 95, 855, 515, 0xFF24483F);
        graphics.hLine(160, 840, 305, 0x665A8770);
        graphics.drawCenteredString(font, "ПРОТИВНИК", 500, 12, 0xFFCBA89A);
        Battle.View view = model().animator().shownView();
        if (view == null) view = model().view();
        String turn = "Ход " + view.turn() + (viewer().equals(view.activePlayer()) ? " · Ваш ход" : " · Ход противника");
        graphics.drawCenteredString(font, turn, 500, 77, 0xFFE9D5A4);
        for (var zone : layout.zones()) {
            var box = zone.box(); graphics.fill((int) box.x(), (int) box.y(), (int) (box.x() + box.width()), (int) (box.y() + box.height()), 0xFF152B28);
            graphics.drawCenteredString(font, zone.title(), (int) box.centerX(), (int) box.y() + 4, 0xFFB7C4B5);
            graphics.drawString(font, Integer.toString(zone.count()), (int) (box.x() + 86), (int) box.y() + 43, 0xFFE3CEA1);
        }
        graphics.drawCenteredString(font, "VOID", 72, 540, 0xFF71877C);
        boolean sacrifice = model().gesture.active() && model().gesture.source == Battle.Zone.HAND && TableLayout.SACRIFICE.contains(model().gesture.x, model().gesture.y);
        graphics.fill(865, 535, 985, 640, sacrifice ? 0xFF76503A : 0xFF332E27);
        graphics.drawCenteredString(font, "ЖЕРТВА", 925, 565, 0xFFE4B778);
        graphics.drawCenteredString(font, "Карта из руки", 925, 587, 0xFFB9AD96);
        graphics.drawCenteredString(font, "Энергия", 72, 575, 0xFF9ECBD5);
        graphics.drawCenteredString(font, view.resources().getOrDefault("energy", 0) + " / " + view.resources().getOrDefault("maximum_energy", 0), 72, 594, 0xFFE7F3EA);
        graphics.drawCenteredString(font, "Потолок " + view.resources().getOrDefault("energy_cap", 9), 72, 613, 0xFF8DA99D);
        graphics.drawCenteredString(font, "ЛКМ — перенести · ПКМ — пропуск атаки · Колесо — поворот/масштаб · Esc — отмена · " + ToBattleClient.openKeyLabel() + " — стол", 480, 681, 0xFF9AB2A3);
        if (!model().available()) graphics.drawCenteredString(font, "Обновление состояния…", 500, 326, 0xFFE8CF93);
        else if (model().view().stage() == Battle.Stage.FAULTED) graphics.drawCenteredString(font, "Партия остановлена", 500, 326, 0xFFE89C8C);
    }
    private boolean finished() { return model().view() != null
            && (model().view().stage() == Battle.Stage.FINISHED || model().view().stage() == Battle.Stage.FAULTED)
            && model().animator().settled(); }
    private void outcome(GuiGraphics graphics) {
        graphics.pose().pushPose(); graphics.pose().translate(0, 0, 200);
        graphics.fill(145, 95, 855, 515, 0xE810201F);
        String title = model().view().stage() == Battle.Stage.FAULTED ? "БОЙ ОСТАНОВЛЕН ИЗ-ЗА ОШИБКИ"
                : model().view().draw() ? "НИЧЬЯ" : viewer().equals(model().view().winner()) ? "ПОБЕДА" : "ПОРАЖЕНИЕ";
        graphics.drawCenteredString(font, title, 500, 280, 0xFFF0D194);
        graphics.drawCenteredString(font, connection.ready() ? "Нажмите, чтобы подтвердить результат и выйти" : "Ожидание сервера…", 500, 317, 0xFFC5D2C5);
        graphics.pose().popPose();
    }
    private void pointer(double x, double y) {
        TableGesture gesture = model().gesture;
        double angle = gesture.pose == null ? 0 : gesture.pose.angle();
        double bx = layout.boardX(x + gesture.offsetX), by = layout.boardY(y + gesture.offsetY);
        controls.pointer(gesture.source == Battle.Zone.PLAY_AREA ? bx - gesture.offsetX : x,
                gesture.source == Battle.Zone.PLAY_AREA ? by - gesture.offsetY : y, layout.boardPose(bx, by, angle));
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (finished()) { controls.acknowledgeResult(); return true; }
        if (super.mouseClicked(cx(mouseX), cy(mouseY), button)) return true;
        if (surrenderConfirmation) return true;
        if (layout == null || model().view() == null) return false;
        double x = cx(mouseX), y = cy(mouseY);
        if (model().view().stage() == Battle.Stage.WAITING) {
            var choice = controls.choice();
            if (button == 0 && choice != null) for (int slot = 0; slot < 8; slot++) {
                int px = 160 + slot % 2 * 340, py = 151 + slot / 2 * 77;
                if (x >= px && x < px + 330 && y >= py && y < py + 69) controls.toggleChoice(choicePage * 8 + slot);
            }
            if (button == 1 && choice != null && choice.cancelable()) controls.confirmChoice(true);
            return true;
        }
        if (button == 1) {
            // A drag or open stack consumes the click as cancellation, never as an attack choice.
            if (model().gesture.active() || inspection != null) { controls.cancel(); inspection = null; }
            else controls.toggleAttackSkip(cardAt(x, y), viewer());
            return true;
        }
        if (button != 0) return false;
        for (var zone : layout.zones()) if (zone.box().contains(x, y)) {
            controls.cancel(); inspection = inspection != null && zone.zone() == inspection.zone() && java.util.Objects.equals(zone.owner(), inspection.owner()) ? null : zone;
            page = 0; return true;
        }
        var clicked = cardAt(x, y);
        if (clicked != null && inspection == null) { controls.begin(clicked, x, y, viewer()); return true; }
        return false;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (model().gesture.active() && button == 0) { pointer(cx(x), cy(y)); return true; }
        return super.mouseDragged(cx(x), cy(y), button, dx / scale, dy / scale);
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && model().gesture.active() && layout != null) {
            pointer(cx(x), cy(y));
            double angle = model().view().reversed() ? 180 : 0;
            controls.drop(TableLayout.FIELD.contains(cx(x), cy(y)), TableLayout.SACRIFICE.contains(cx(x), cy(y)),
                    layout.boardPose(layout.boardX(cx(x) + model().gesture.offsetX), layout.boardY(cy(y) + model().gesture.offsetY), angle)); return true;
        }
        return super.mouseReleased(cx(x), cy(y), button);
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (surrenderConfirmation || finished()) return true;
        if (controls.choice() != null) {
            choicePage = (int) Math.clamp(choicePage - Math.signum(dy), 0, Math.max(0, (controls.choice().options().size() - 1) / 8)); return true;
        }
        if (model().gesture.active()) controls.rotate(dy * (hasShiftDown() ? 1 : 10));
        else if (inspection != null) page = (int) Math.clamp(page - Math.signum(dy), 0, Math.max(0, (inspection.count() - 1) / 18));
        else zoom = Math.clamp(zoom * Math.pow(1.12, dy), .25, 2.5);
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && surrenderConfirmation) { surrenderConfirmation = false; return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE && controls.choice() != null && controls.choice().cancelable()) { controls.confirmChoice(true); return true; }
        if (key == GLFW.GLFW_KEY_ENTER && controls.choice() != null) { controls.confirmChoice(false); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE && finished()) { controls.acknowledgeResult(); return true; }
        if (key == GLFW.GLFW_KEY_ESCAPE && (inspection != null || model().gesture.active() && !model().gesture.cancelled
                && model().gesture.phase != TableGesture.Phase.RESULT)) { controls.cancel(); inspection = null; return true; }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public void removed() { controls.cancel(); super.removed(); }
}
