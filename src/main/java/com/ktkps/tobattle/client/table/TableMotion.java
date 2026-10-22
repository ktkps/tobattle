package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;

/** Local free-flight animator. It reports rest; the gesture owner decides which command to request. */
public final class TableMotion {
    private BattlePresentation.Card flying;
    private BattleLayout layout;
    private boolean reversed;
    private float vx, vy, lastX, lastY;
    private long lastMovement, clock;
    public BattlePresentation.Card flying() { return flying; }
    public BattleLayout layout() { return layout; }
    public void begin(float x, float y) { lastX = x; lastY = y; lastMovement = System.nanoTime(); vx = vy = 0; }
    public void sample(float x, float y) {
        if (Math.hypot(x - lastX, y - lastY) <= .25) return;
        long now = System.nanoTime(); double dt = Math.clamp((now - lastMovement) / 1e9, .004, .1);
        vx = vx * .45f + (float)Math.clamp((x - lastX) / dt, -3200, 3200) * .55f;
        vy = vy * .45f + (float)Math.clamp((y - lastY) / dt, -3200, 3200) * .55f;
        lastMovement = now; lastX = x; lastY = y;
    }
    public boolean release(BattlePresentation.Card card, BattleLayout layout, boolean reversed) {
        if (System.nanoTime() - lastMovement > 120_000_000) vx = vy = 0;
        if (Math.hypot(vx, vy) <= 45) return false;
        flying = card; this.layout = layout; this.reversed = reversed; clock = System.nanoTime(); return true;
    }
    public boolean recapture(BattlePresentation.Card card) {
        if (card == null || card != flying) return false;
        flying = null; return true;
    }
    public void cancel() { flying = null; vx = vy = 0; }
    /** Returns the same card on reaching rest; no game state or command is created here. */
    public BattlePresentation.Card update() {
        if (flying == null) return null;
        if (flying.identity == null || flying.identity.confirmed() == null || flying.identity.confirmed().zone() != flying.shown().zone()) {
            cancel(); return null;
        }
        long now = System.nanoTime(); double dt = Math.min(.05, (now - clock) / 1e9); clock = now;
        // Closed-form drag avoids frame-dependent displacement and a second physics state for a card.
        float decay = (float)Math.exp(-3 * dt), distance = (1 - decay) / 3;
        flying.x += vx * distance; flying.y += vy * distance; vx *= decay; vy *= decay;
        if (flying.shown().zone() == Battle.Zone.PLAY_AREA) {
            var bounded = layout.board(layout.pose(flying.x, flying.y, flying.angle, reversed), reversed);
            if (Math.abs(flying.x - bounded.x()) > .1) { flying.x = bounded.x(); vx = 0; }
            if (Math.abs(flying.y - bounded.y()) > .1) { flying.y = bounded.y(); vy = 0; }
        }
        boolean outside = flying.shown().zone() == Battle.Zone.HAND && (flying.x + flying.width / 2 < 0
                || flying.x - flying.width / 2 > layout.width || flying.y + flying.height / 2 < 0 || flying.y - flying.height / 2 > layout.height);
        if (!outside && Math.hypot(vx, vy) >= 12) return null;
        var completed = flying; flying = null; return completed;
    }
}
