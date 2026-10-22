package com.ktkps.tobattle.client.table;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * Кастомная мультяшная 3D-кнопка завершения хода в стиле Hearthstone.
 * - Один переворот при подтверждённой смене участника.
 * - В последние 15 секунд трансформируется в анимированный таймер-фитиль с обратным отсчетом.
 * - Поддерживает приятный мультяшный отклик при наведении (scale-bounce) и нажатии.
 */
public class EndTurnButton extends AbstractWidget {

    private boolean isPlayerTurn = false;
    private boolean isRopeActive = false;
    private int turnTimeRemainingSeconds = 75;
    private int maxTurnSeconds = 75;

    private float currentRotX = 0.0f;
    private float targetRotX = 0.0f;
    private long lastFrameTime = 0L;
    private boolean initialized = false;

    private final Runnable onClickAction;

    public EndTurnButton(int x, int y, int width, int height, Runnable onClickAction) {
        super(x, y, width, height, Component.literal("Конец хода"));
        this.onClickAction = onClickAction;
    }

    private long ropeStartTimeMs = 0L;
    private float ropeBaseSeconds = 15.0f;
    private int lastSoundSecond = -1;

    /** Rendering state only; time and turn ownership are confirmed by the server. */
    public void updateState(boolean own, boolean enabled, float remaining) {
        if (!initialized || own != isPlayerTurn) {
            if (!initialized) { targetRotX = own ? 0 : 180; currentRotX = targetRotX; initialized = true; }
            else targetRotX += 180;
            isPlayerTurn = own;
            lastSoundSecond = -1;
        }
        boolean rope = remaining >= 0 && remaining <= 15;
        isRopeActive = rope; active = enabled && own;
        turnTimeRemainingSeconds = (int)Math.ceil(Math.max(0, remaining));
        ropeStartTimeMs = System.currentTimeMillis(); ropeBaseSeconds = Math.max(0, remaining);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!this.active || !this.visible || !this.isPlayerTurn) {
            return false;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (active && isPlayerTurn && onClickAction != null) {
            // A click requests a command. Only confirmed ownership changes rotate the button.
            this.active = false;
            Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f)
            );
            onClickAction.run();
        }
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = System.currentTimeMillis();
        float dt = (lastFrameTime == 0L) ? 1.0f : (float) (now - lastFrameTime) / 50.0f;
        lastFrameTime = now;
        dt = Mth.clamp(dt, 0.02f, 2.5f);

        // Чёткое, энергичное вращение (snappy 3D-флип)
        currentRotX += (targetRotX - currentRotX) * Math.min(1.0f, dt * 0.38f);

        int cx = getX() + width / 2;
        int cy = getY() + height / 2;

        float angle = ((currentRotX % 360f) + 360f) % 360f;
        boolean showEnemy = (angle > 90.0f && angle < 270.0f);

        // Вертикальное перспективное сжатие для чистого 3D-флипа без инверсии Y и без артефактов исчезновения
        float cos = (float) Math.abs(Math.cos(Math.toRadians(angle)));
        float scaleY = Math.max(0.04f, cos);

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(1.0f, scaleY, 1.0f);
        g.pose().translate(-cx, -cy, 0);

        Font font = Minecraft.getInstance().font;
        if (showEnemy) {
            // Задняя сторона: Ход противника (рисуется прямо, 100% видима и стабильна)
            renderEnemySide(g, font);
        } else {
            // Передняя сторона: Ход игрока / Таймер
            renderPlayerSide(g, font, now);
        }

        g.pose().popPose();
    }

    private void renderPlayerSide(GuiGraphics g, Font font, long now) {
        int x = getX();
        int y = getY();
        int w = width;
        int h = height;
        boolean hovered = isHoveredOrFocused() && active;

        // Мягкая внешняя тень под плашкой
        g.fill(x + 1, y + h, x + w - 1, y + h + 2, 0x44000000);

        if (isRopeActive) {
            // ── АНИМИРОВАННЫЙ РЕЖИМ ГОРЯЩЕГО ТАЙМЕРА (Последние 15 секунд) ────
            // Непрерывный локальный отсчёт времени в реальном времени:
            float elapsedSec = (now - ropeStartTimeMs) / 1000.0f;
            float currentRemainingSeconds = Math.max(0.0f, ropeBaseSeconds - elapsedSec);
            int displaySeconds = Math.max(1, (int) Math.ceil(currentRemainingSeconds));

            // Звук тиканья секунды при смене секундного значения
            if (displaySeconds != lastSoundSecond && displaySeconds <= 15) {
                lastSoundSecond = displaySeconds;
                try {
                    Minecraft.getInstance().getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.5f + (15 - displaySeconds) * 0.035f)
                    );
                } catch (Exception ignored) {}
            }

            // Доля текущей секунды для тактильного упругого пульса
            float subSec = currentRemainingSeconds - (float) Math.floor(currentRemainingSeconds);

            // Ускорение пульсации по мере приближения к нулю
            float urgency = 1.0f + (15.0f - displaySeconds) * 0.15f;
            float pulse = 0.5f + 0.5f * (float) Math.sin(now * 0.008 * urgency);
            int pulseBorder = 0xFFDD3300 | ((int) (pulse * 50) << 16) | ((int) (pulse * 40) << 8);

            // Тёмно-угольная полупрозрачная основа с багровым жаром
            g.fillGradient(x, y, x + w, y + h, 0xEE220C0C, 0xEE140606);

            // Горящая рамка таймера 1px
            g.renderOutline(x, y, w, h, pulseBorder);

            // Верхний тонкий янтарный блик
            g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF662211);

            // Текст таймера с тактильным пульсом каждую секунду
            float tickBounce = (float) Math.exp(-subSec * 4.0) * 0.16f; // эффект удара секундной стрелки
            String timerIcon = (subSec < 0.5f) ? "⏳ " : "⌛ ";
            String timerStr = timerIcon + displaySeconds + " сек";
            int textW = font.width(timerStr);
            int textX = x + (w - textW) / 2;
            int textY = y + (h - 8) / 2;

            int textCol = (tickBounce > 0.08f) ? 0xFFFFFFFF : (displaySeconds <= 5 ? 0xFFFF6644 : 0xFFFFCC33);

            g.pose().pushPose();
            int tcx = textX + textW / 2;
            int tcy = textY + 4;
            g.pose().translate(tcx, tcy, 0);
            g.pose().scale(1.0f + tickBounce, 1.0f + tickBounce, 1.0f);
            g.pose().translate(-tcx, -tcy, 0);

            g.drawString(font, timerStr, textX + 1, textY + 1, 0xDD000000, false);
            g.drawString(font, timerStr, textX, textY, textCol, false);

            g.pose().popPose();

        } else {
            // ── СТАНДАРТНЫЙ РЕЖИМ (Ход игрока — точная копия референса пользователя) ─
            // 1. Тёмно-оливковый / бронзовый фон (как на скриншоте)
            int bgTop = hovered ? 0xEE4E400C : 0xEE3E3408;
            int bgBot = hovered ? 0xEE40340A : 0xEE322A06;
            g.fillGradient(x, y, x + w, y + h, bgTop, bgBot);

            // 2. Чёткая 1px золотисто-жёлтая рамка (как на скриншоте)
            int borderColor = hovered ? 0xFFFFEE44 : 0xFFECC010;
            g.renderOutline(x, y, w, h, borderColor);

            // 3. Тонкая 1px линия верхнего скоса / фаски (как на скриншоте)
            int bevelColor = hovered ? 0xFFC8B858 : 0xFF9C8C40;
            g.fill(x + 1, y + 1, x + w - 1, y + 2, bevelColor);

            // 4. Текст «Конец хода» (чисто белый с тенью, как на скриншоте)
            String label = "Конец хода";
            int textX = x + (w - font.width(label)) / 2;
            int textY = y + (h - 8) / 2;

            g.drawString(font, label, textX + 1, textY + 1, 0xFF000000, false);
            g.drawString(font, label, textX, textY, 0xFFFFFFFF, false);
        }
    }

    private void renderEnemySide(GuiGraphics g, Font font) {
        int x = getX();
        int y = getY();
        int w = width;
        int h = height;

        // Мягкая тень под плашкой
        g.fill(x + 1, y + h, x + w - 1, y + h + 2, 0x44000000);

        // Тёмный полупрозрачный фон
        g.fillGradient(x, y, x + w, y + h, 0xEE181A20, 0xEE101216);

        // Сдержанная серо-стальная рамка 1px
        g.renderOutline(x, y, w, h, 0xFF3E4856);

        // Верхний приглушённый скос
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF28303C);

        // Текст: чёткий, полностью видимый
        String label = "Ход врага";
        int textX = x + (w - font.width(label)) / 2;
        int textY = y + (h - 8) / 2;

        g.drawString(font, label, textX + 1, textY + 1, 0xDD000000, false);
        g.drawString(font, label, textX, textY, 0xFF8E9BAE, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
