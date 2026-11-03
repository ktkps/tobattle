package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.network.CollectionProtocol;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

/** The unselected administrative session owns no mob lock and displays only the searchable mob grid. */
public final class MobSelectionScreen extends Screen {
    private final ClientCollection model;
    private final UUID session;
    private final MobPortraits portraits = new MobPortraits();
    private EditBox search;
    private List<CollectionProtocol.MobType> available = List.of();
    private int scroll;
    private static final int CELL_WIDTH = 72, CELL_HEIGHT = 80, TOP = 48;

    public MobSelectionScreen(ClientCollection model) {
        super(Component.literal("Выбор вида моба"));
        this.model = model;
        session = model.update().session();
    }

    @Override protected void init() {
        search = new EditBox(font, 16, 22, Math.max(80, width - 32), 18, Component.literal("Поиск моба"));
        search.setHint(Component.literal("Имя или ID моба"));
        search.setMaxLength(128);
        search.setResponder(value -> scroll = 0);
        addRenderableWidget(search);
        available = model.update().mobs().stream().filter(mob -> portraits.get(mob.id()) != null).toList();
        setFocused(search);
    }

    private List<CollectionProtocol.MobType> matching() {
        String query = search.getValue().toLowerCase(Locale.ROOT);
        return available.stream().filter(mob -> mob.id().contains(query)
                || Component.translatable(mob.translationKey()).getString().toLowerCase(Locale.ROOT).contains(query)).toList();
    }
    private int columns() { return Math.max(1, (width - 24) / CELL_WIDTH); }
    private int left() { return (width - columns() * CELL_WIDTH) / 2; }
    private int rows() { return Math.max(1, (height - TOP - 12) / CELL_HEIGHT); }
    private int maxScroll() { return Math.max(0, (matching().size() + columns() - 1) / columns() - rows()); }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}
    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        if (model.update() == null) return;
        g.fillGradient(0, 0, width, height, 0xFF0B0E1B, 0xFF05070E);
        g.drawString(font, title, 16, 7, 0xFFE4E8F0, false);
        var mobs = matching();
        scroll = Math.clamp(scroll, 0, maxScroll());
        int first = scroll * columns();
        CollectionProtocol.MobType hovered = null;
        for (int i = first; i < Math.min(mobs.size(), first + columns() * rows()); i++) {
            var mob = mobs.get(i);
            int x = left() + (i - first) % columns() * CELL_WIDTH, y = TOP + (i - first) / columns() * CELL_HEIGHT;
            boolean hover = mx >= x && mx < x + CELL_WIDTH - 4 && my >= y && my < y + CELL_HEIGHT - 4;
            g.fill(x, y, x + CELL_WIDTH - 4, y + CELL_HEIGHT - 4, hover ? 0xFF25334A : 0xFF141C2B);
            portraits.render(g, mob.id(), x + 4, y + 3, CELL_WIDTH - 12, CELL_HEIGHT - 28, mx, my);
            g.drawString(font, font.plainSubstrByWidth(Component.translatable(mob.translationKey()).getString(), CELL_WIDTH - 12), x + 5, y + CELL_HEIGHT - 20, 0xFFE4E8F0, false);
            if (hover) hovered = mob;
        }
        if (mobs.isEmpty()) g.drawCenteredString(font, "Ничего не найдено", width / 2, TOP + 20, 0xFF9AAAC7);
        String message = model.update().message();
        if (!message.isBlank()) g.drawString(font, font.plainSubstrByWidth(message, width - 24), 12, height - 12, 0xFFE3B67E, false);
        super.render(g, mx, my, partial);
        if (hovered != null) g.renderTooltip(font, List.of(Component.translatable(hovered.translationKey()).getVisualOrderText(), Component.literal(hovered.id()).getVisualOrderText()), mx, my);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button != 0 || model.busy() || x < left() || x >= left() + columns() * CELL_WIDTH || y < TOP || y >= TOP + rows() * CELL_HEIGHT) return true;
        int index = (scroll + (int)(y - TOP) / CELL_HEIGHT) * columns() + (int)(x - left()) / CELL_WIDTH;
        var mobs = matching();
        if (index < mobs.size()) model.send(CollectionProtocol.Action.SELECT_MOB, null, null, null, null, mobs.get(index).id(), 0);
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.clamp(scroll - (int)Math.signum(vertical), 0, maxScroll());
        return true;
    }
    @Override public void removed() { model.close(session); super.removed(); }
    @Override public void onClose() { model.close(session); super.onClose(); }
    @Override public boolean isPauseScreen() { return false; }
}
