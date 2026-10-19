package com.ktkps.tobattle.core;

/** Abstract table coordinates, independent of screen size and Minecraft coordinates. */
public final class BoardGeometry {
    public static final double WIDTH = 20;
    public static final double HEIGHT = 30;
    private BoardGeometry() {}

    public record Pose(double x, double y, double angle) {
        public Pose {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(angle)
                    || Math.abs(x) > 512 || Math.abs(y) > 512) throw new IllegalArgumentException("Invalid board pose");
            angle = (angle % 360 + 360) % 360;
        }
    }
    public static double distanceSquared(Pose a, Pose b) {
        return (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y);
    }
    /** Ray starts at the front edge and intersects the target's rotated rectangle. */
    public static boolean inRay(Pose source, Pose target) {
        double sourceAngle = Math.toRadians(source.angle);
        double dx = Math.sin(sourceAngle), dy = -Math.cos(sourceAngle);
        double ox = source.x + dx * HEIGHT / 2 - target.x;
        double oy = source.y + dy * HEIGHT / 2 - target.y;
        double targetAngle = Math.toRadians(target.angle), c = Math.cos(targetAngle), s = Math.sin(targetAngle);
        double[] origin = {ox * c + oy * s, -ox * s + oy * c};
        double[] direction = {dx * c + dy * s, -dx * s + dy * c};
        double[] half = {WIDTH / 2, HEIGHT / 2};
        double near = 0, far = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 2; axis++) {
            if (Math.abs(direction[axis]) < 1e-10) {
                if (Math.abs(origin[axis]) > half[axis]) return false;
            } else {
                double a = (-half[axis] - origin[axis]) / direction[axis];
                double b = (half[axis] - origin[axis]) / direction[axis];
                near = Math.max(near, Math.min(a, b)); far = Math.min(far, Math.max(a, b));
                if (near > far) return false;
            }
        }
        return true;
    }
}
