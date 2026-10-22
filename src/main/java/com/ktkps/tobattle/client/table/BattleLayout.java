package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;

/** One coordinate system for rendering, picking and the three hand-gesture regions. */
public final class BattleLayout {
    public enum Drop { CANCEL, PLAY, SACRIFICE }
    public record Point(float x, float y, float angle) {}
    public final float width, height, scale, boardScale, cardWidth, cardHeight;
    public BattleLayout(int width, int height) {
        scale = Math.min(width / 640f, height / 360f);
        this.width = width / scale; this.height = height / scale;
        boardScale = Math.min((this.width - 200) / 180, (this.height - 100) / 100);
        cardWidth = (float)BoardGeometry.WIDTH * boardScale;
        cardHeight = (float)BoardGeometry.HEIGHT * boardScale;
    }
    public Point board(BoardGeometry.Pose pose, boolean reversed) {
        float sign = reversed ? -1 : 1;
        return new Point(width / 2 + (float)pose.x() * boardScale,
                height / 2 + (float)pose.y() * sign * boardScale, reversed ? 180 - (float)pose.angle() : (float)pose.angle());
    }
    public BoardGeometry.Pose pose(float x, float y, float angle, boolean reversed) {
        float sign = reversed ? -1 : 1;
        float marginX = (float)BoardGeometry.WIDTH * boardScale / 2;
        float marginY = (float)BoardGeometry.HEIGHT * boardScale / 2;
        x = Math.clamp(x, 90 + marginX, width - 125 - marginX);
        y = Math.clamp(y, 38 + marginY, height - 42 - marginY);
        return new BoardGeometry.Pose(Math.clamp((x - width / 2) / boardScale, -150, 150),
                Math.clamp((y - height / 2) / boardScale * sign, -130, 130), reversed ? 180 - angle : angle);
    }
    public Point hand(int index, int count, boolean own, int hover) {
        float step = Math.min(cardWidth * (own ? .56f : .48f), width * (own ? .44f : .36f) / Math.max(1, count - 1));
        float offset = index - (count - 1) / 2f;
        float x = width / 2 + offset * step;
        if (own && hover >= 0 && index != hover) x += (index < hover ? -1 : 1) * cardWidth * .23f;
        float angle = offset * Math.min(2.4f, 12f / Math.max(1, count - 1));
        float drop = 2 * offset * offset / Math.max(1, (count - 1) * (count - 1) / 4f);
        return new Point(x, own ? (hover == index ? height - cardHeight / 2 - 10 : height + drop) : -drop,
                own ? (hover == index ? 0 : angle) : 180 - angle);
    }
    public Point pile(Battle.Zone zone, boolean own) {
        return new Point(zone == Battle.Zone.DRAW ? 42 : width - 78,
                height / 2 + (own ? 72 : -72), own ? 0 : 180);
    }
    public boolean ownHand(float y) { return y > height - 105; }
    public Drop drop(float x, float y) {
        if (x < 0 || y < 0 || x > width || y > height) return Drop.SACRIFICE;
        if (y < 38 || y > height - 58 || x < 85 || x > width - 125) return Drop.CANCEL;
        return Drop.PLAY;
    }
    public static boolean hit(float x, float y, float cx, float cy, float angle, float width, float height) {
        double rad = Math.toRadians(-angle), dx = x - cx, dy = y - cy;
        return Math.abs(dx * Math.cos(rad) - dy * Math.sin(rad)) <= width / 2
                && Math.abs(dx * Math.sin(rad) + dy * Math.cos(rad)) <= height / 2;
    }
}
