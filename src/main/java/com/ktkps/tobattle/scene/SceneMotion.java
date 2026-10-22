package com.ktkps.tobattle.scene;

import com.ktkps.tobattle.core.BoardGeometry;

/** Shared presentation geometry and analytic drag. No game rules or platform clock. */
public final class SceneMotion {
    public static final double HALF_WIDTH = 100, HALF_HEIGHT = 50;
    public static final double DRAG = 3, REST_SPEED = 4, REST_SPIN = 3, MAX_SPEED = 1400;
    public static final double SPIN_DRAG = 12, SPIN_MIN_SPEED = 20;
    public static final long SAMPLE_NANOS = 50_000_000L, BUFFER_NANOS = 100_000_000L;
    public static final double MAX_EXTRAPOLATION = .15;
    private SceneMotion() {}
    public record State(BoardGeometry.Pose pose, double vx, double vy, double spin) {
        public State {
            if (pose == null || !Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(spin)
                    || Math.hypot(vx, vy) > MAX_SPEED + .01 || Math.abs(spin) > 1440)
                throw new IllegalArgumentException("Invalid scene motion");
        }
        public static State still(BoardGeometry.Pose pose) { return new State(pose, 0, 0, 0); }
        public boolean resting() { return Math.hypot(vx, vy) < REST_SPEED && Math.abs(spin) < REST_SPIN; }
    }
    public static BoardGeometry.Pose bound(BoardGeometry.Pose pose) {
        double rad = Math.toRadians(pose.angle()), c = Math.abs(Math.cos(rad)), s = Math.abs(Math.sin(rad));
        double hx = (BoardGeometry.WIDTH * c + BoardGeometry.HEIGHT * s) / 2;
        double hy = (BoardGeometry.WIDTH * s + BoardGeometry.HEIGHT * c) / 2;
        return new BoardGeometry.Pose(Math.clamp(pose.x(), -HALF_WIDTH + hx, HALF_WIDTH - hx),
                Math.clamp(pose.y(), -HALF_HEIGHT + hy, HALF_HEIGHT - hy), pose.angle());
    }
    public static State advance(State state, double seconds, boolean bounded) {
        double decay = Math.exp(-DRAG * Math.max(0, seconds)), distance = (1 - decay) / DRAG;
        double x = Math.clamp(state.pose.x() + state.vx * distance, -500, 500);
        double y = Math.clamp(state.pose.y() + state.vy * distance, -500, 500);
        // Rotation dies sooner than sliding and cannot keep a slowly placed card spinning.
        double speed=Math.hypot(state.vx,state.vy);
        double spinLifetime=speed>SPIN_MIN_SPEED?Math.log(speed/SPIN_MIN_SPEED)/DRAG:0;
        double spinTime=Math.min(Math.max(0,seconds),spinLifetime);
        double spinDecay=Math.exp(-SPIN_DRAG*spinTime);
        var pose = new BoardGeometry.Pose(x, y, state.pose.angle() + state.spin * (1-spinDecay)/SPIN_DRAG);
        var result = bounded ? bound(pose) : pose;
        return new State(result, result.x() != x ? 0 : state.vx * decay,
                result.y() != y ? 0 : state.vy * decay, seconds>=spinLifetime?0:state.spin * spinDecay);
    }
    public static State interpolate(State first, State second, double t) {
        t = Math.clamp(t, 0, 1);
        var a = first.pose; var b = second.pose;
        double angle = Math.IEEEremainder(b.angle() - a.angle(), 360);
        return new State(new BoardGeometry.Pose(a.x() + (b.x()-a.x())*t, a.y() + (b.y()-a.y())*t, a.angle()+angle*t),
                first.vx+(second.vx-first.vx)*t, first.vy+(second.vy-first.vy)*t, first.spin+(second.spin-first.spin)*t);
    }
}
