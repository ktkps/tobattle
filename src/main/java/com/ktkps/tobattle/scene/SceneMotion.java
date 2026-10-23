package com.ktkps.tobattle.scene;

import com.ktkps.tobattle.core.BoardGeometry;

/** Shared presentation geometry and analytic drag. No game rules or platform clock. */
public final class SceneMotion {
    public static final double HALF_WIDTH = 130, HALF_HEIGHT = 64;
    public static final double DRAG = 3, REST_SPEED = 4, REST_SPIN = 3, MAX_SPEED = 1400;
    // Legacy PhysicalCard: 20 time units/s, 72px card width; sampled at a fixed 60Hz.
    public static final double ROTATION_STEP=1.0/60, LEGACY_PIXELS_PER_UNIT=72/BoardGeometry.WIDTH;
    private static final double ROTATION_DECAY=Math.pow(.35,20*ROTATION_STEP), ROTATION_BRAKE=8*20*20*ROTATION_STEP;
    public static final long SAMPLE_NANOS = 50_000_000L, BUFFER_NANOS = 100_000_000L;
    public static final double MAX_EXTRAPOLATION = .15;
    private SceneMotion() {}
    public enum Shape { CARD, TOKEN }
    public static final double TOKEN_RADIUS=4;
    public record Bounds(double halfWidth,double halfHeight){
        public Bounds{if(!Double.isFinite(halfWidth) || !Double.isFinite(halfHeight) || halfWidth<16 || halfHeight<16 || halfWidth>500 || halfHeight>500)throw new IllegalArgumentException("Invalid motion bounds");}
    }
    public static final Bounds BOARD_BOUNDS=new Bounds(HALF_WIDTH,HALF_HEIGHT);
    public static Shape shape(long object){return SlotTokens.isToken(object)?Shape.TOKEN:Shape.CARD;}
    public record State(BoardGeometry.Pose pose, double vx, double vy, double spin, double rotationPhase) {
        public State(BoardGeometry.Pose pose,double vx,double vy,double spin){this(pose,vx,vy,spin,0);}
        public State {
            if (pose == null || !Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(spin)
                    || Math.hypot(vx, vy) > MAX_SPEED + .01 || Math.abs(spin) > 1440
                    || !Double.isFinite(rotationPhase) || rotationPhase<0 || rotationPhase>=ROTATION_STEP)
                throw new IllegalArgumentException("Invalid scene motion");
        }
        public static State still(BoardGeometry.Pose pose) { return new State(pose, 0, 0, 0); }
        public boolean resting() { return Math.hypot(vx, vy) < REST_SPEED && Math.abs(spin) < REST_SPIN; }
    }
    public static BoardGeometry.Pose bound(BoardGeometry.Pose pose) {
        return bound(pose,Shape.CARD);
    }
    public static BoardGeometry.Pose bound(BoardGeometry.Pose pose,Shape shape) {
        return bound(pose,shape,BOARD_BOUNDS);
    }
    public static BoardGeometry.Pose bound(BoardGeometry.Pose pose,Shape shape,Bounds bounds) {
        double rad = Math.toRadians(pose.angle()), c = Math.abs(Math.cos(rad)), s = Math.abs(Math.sin(rad));
        double hx = (BoardGeometry.WIDTH * c + BoardGeometry.HEIGHT * s) / 2;
        double hy = (BoardGeometry.WIDTH * s + BoardGeometry.HEIGHT * c) / 2;
        if(shape==Shape.TOKEN)hx=hy=TOKEN_RADIUS;
        return new BoardGeometry.Pose(Math.clamp(pose.x(), -bounds.halfWidth + hx, bounds.halfWidth - hx),
                Math.clamp(pose.y(), -bounds.halfHeight + hy, bounds.halfHeight - hy), pose.angle());
    }
    public static State advance(State state, double seconds, boolean bounded) {
        return advance(state,seconds,bounded,Shape.CARD);
    }
    public static State advance(State state, double seconds, boolean bounded,Shape shape) {
        return advance(state,seconds,bounded,shape,BOARD_BOUNDS);
    }
    public static State advance(State state, double seconds, boolean bounded,Shape shape,Bounds bounds) {
        double decay = Math.exp(-DRAG * Math.max(0, seconds)), distance = (1 - decay) / DRAG;
        double x = Math.clamp(state.pose.x() + state.vx * distance, -500, 500);
        double y = Math.clamp(state.pose.y() + state.vy * distance, -500, 500);
        // Exact legacy angular recurrence, with fractional-step interpolation for smooth rendering.
        // Carrying the phase keeps one 50ms server step equal to several shorter client steps.
        double spin=state.spin,phase=state.rotationPhase,remaining=phase+Math.max(0,seconds),elapsed=0;
        double angle=state.pose.angle()-spin*phase,speed=Math.hypot(state.vx,state.vy);
        while(remaining+1e-10>=ROTATION_STEP && spin!=0){
            angle+=spin*ROTATION_STEP;
            double legacySpeed=speed*Math.exp(-DRAG*(elapsed-phase))*LEGACY_PIXELS_PER_UNIT/20;
            spin=legacySpeed<4?0:Math.copySign(Math.max(0,Math.abs(spin)*ROTATION_DECAY-ROTATION_BRAKE),spin);
            if(Math.abs(spin)<.04*20)spin=0;
            remaining=Math.max(0,remaining-ROTATION_STEP);elapsed+=ROTATION_STEP;
        }
        if(spin==0)remaining=0;
        angle+=spin*remaining;
        var pose = new BoardGeometry.Pose(x, y, angle);
        var result = bounded ? bound(pose,shape,bounds) : pose;
        return new State(result, result.x() != x ? 0 : state.vx * decay,
                result.y() != y ? 0 : state.vy * decay, spin,remaining);
    }
    public static State interpolate(State first, State second, double t) {
        t = Math.clamp(t, 0, 1);
        var a = first.pose; var b = second.pose;
        double angle = Math.IEEEremainder(b.angle() - a.angle(), 360);
        return new State(new BoardGeometry.Pose(a.x() + (b.x()-a.x())*t, a.y() + (b.y()-a.y())*t, a.angle()+angle*t),
                first.vx+(second.vx-first.vx)*t, first.vy+(second.vy-first.vy)*t, first.spin+(second.spin-first.spin)*t);
    }
}
