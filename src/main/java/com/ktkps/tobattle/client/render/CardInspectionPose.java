package com.ktkps.tobattle.client.render;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import java.util.Objects;

/** Inspector-owned visual motion and its inverse projection; no gameplay pose is changed. */
public final class CardInspectionPose {
    private static final float MAX_ANGLE = (float)Math.toRadians(13);
    private Object subject;
    private long lastTime;
    private float pitch, yaw;

    public Matrix4f update(Object key, CardTextLayout.Rect rect, double mx, double my, long now) {
        if (!Objects.equals(key, subject) || lastTime == 0 || now - lastTime > 250_000_000L) {
            pitch = yaw = 0;
            subject = key;
            lastTime = now;
        }
        float dt = Math.clamp((now - lastTime) / 1_000_000_000f, 0, .05f);
        lastTime = now;
        float x = 0, y = 0;
        if (rect.contains(mx, my)) {
            x = (float)((mx - rect.x()) / rect.width() * 2 - 1);
            y = (float)((my - rect.y()) / rect.height() * 2 - 1);
        }
        float follow = 1 - (float)Math.exp(-dt * 14);
        pitch += (-y * MAX_ANGLE - pitch) * follow;
        yaw += (x * MAX_ANGLE - yaw) * follow;
        return matrix(rect, pitch, yaw);
    }

    public static Matrix4f matrix(CardTextLayout.Rect rect, float pitch, float yaw) {
        float scale = rect.width() / CardStockGeometry.WIDTH;
        return new Matrix4f().translate(rect.x() + rect.width()/2, rect.y() + rect.height()/2, 0)
                .scale(scale).rotateX(pitch).rotateY(yaw).translate(-72, -100, 0);
    }

    /** Intersect the GUI pointer with the displayed front plane, including combined X/Y tilt. */
    public static Vector2f local(Matrix4f m, double x, double y) {
        double dx = x - m.m30(), dy = y - m.m31();
        double determinant = m.m00()*m.m11() - m.m10()*m.m01();
        return new Vector2f((float)((dx*m.m11() - dy*m.m10()) / determinant),
                (float)((dy*m.m00() - dx*m.m01()) / determinant));
    }
}
