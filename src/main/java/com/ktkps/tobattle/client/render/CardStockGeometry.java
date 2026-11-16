package com.ktkps.tobattle.client.render;

import java.util.List;
import java.util.ArrayList;

/** Printed stock dimensions only. Never used as board collision or targeting geometry. */
public final class CardStockGeometry {
    public static final float WIDTH = 144, HEIGHT = 200, RADIUS = 8, THICKNESS = .8f;
    public record Point(float x, float y) {}
    public static final List<Point> OUTLINE = outline(WIDTH, HEIGHT, RADIUS);

    private CardStockGeometry() {}

    static List<Point> outline(float width, float height, float radius) {
        float r = Math.clamp(radius, 0, Math.min(width, height) / 2);
        var points = new ArrayList<Point>(36);
        for (int corner = 0; corner < 4; corner++) {
            float cx = corner < 2 ? width - r : r;
            float cy = corner == 0 || corner == 3 ? r : height - r;
            for (int step = 0; step <= 8; step++) {
                double a = Math.toRadians(-90 + corner * 90 + step * 90f / 8);
                points.add(new Point(cx + (float)Math.cos(a) * r, cy + (float)Math.sin(a) * r));
            }
        }
        return List.copyOf(points);
    }
}
