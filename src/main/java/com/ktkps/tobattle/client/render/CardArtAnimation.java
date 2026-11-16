package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.CardFinish;

/** Client presentation time and motion. Never ticks an entity, advances a battle or sends input. */
public final class CardArtAnimation {
    public static final int PORTRAIT_FPS = 20, WORLD_FPS = 12;
    private static final double TAU = Math.PI * 2;
    private static final Clock CLOCK = new Clock(System.nanoTime());

    public record Frame(long stamp, double seconds) {}
    public record Pose(int ticks, float partial, float look, float nod, float breath,
                       float turn, float lean, float shift) {}
    public record ItemMotion(float x, float y, float roll) {}
    public record Flow(float first, float second) {}

    /** A pause keeps the current pose. Resuming continues without a time jump. */
    public static final class Clock {
        private long started;
        private double held;
        private boolean enabled = true;

        public Clock(long now) { started = now; }
        public boolean enabled() { return enabled; }
        public double seconds(long now) { return held + (enabled ? (now - started) / 1_000_000_000.0 : 0); }
        public void setEnabled(boolean value, long now) {
            if (value == enabled) return;
            held = seconds(now);
            started = now;
            enabled = value;
        }
    }

    private CardArtAnimation() {}
    public static boolean enabled() { return CLOCK.enabled(); }
    public static void setEnabled(boolean value) { CLOCK.setEnabled(value, System.nanoTime()); }
    public static double seconds() { return CLOCK.seconds(System.nanoTime()); }
    public static boolean applies(Battle.Art art) {
        return art != null && CardFinish.fromId(art.finish()).holographic();
    }
    public static boolean hasPortrait(Battle.Art art) {
        return applies(art) && (!art.entity().isEmpty() || art.participant() != null);
    }

    /** Eight reusable phases keep identical copies from moving in unison or multiplying captures indefinitely. */
    public static int phaseSlot(Battle.Art art) {
        int hash = Integer.rotateLeft(art.foilSeed() * 0x9E3779B9, 13) ^ Long.hashCode(art.seed());
        return hash & 7;
    }

    public static Frame frame(Battle.Art art, int rate) { return frameAt(art, seconds(), rate); }
    public static Frame frameAt(Battle.Art art, double seconds, int rate) {
        double offset = phaseSlot(art) / 8.0;
        long stamp = (long)Math.floor(seconds * rate + offset);
        return new Frame(stamp, Math.max(0, (stamp - offset) / rate));
    }

    public static Pose pose(Battle.Art art, double seconds, float width, float height) {
        double phase = phaseSlot(art) * TAU / 8;
        double time = seconds * tempo(width, height);
        double age = (time + phase * 1.7) * 20;
        long ticks = (long)Math.floor(age);
        // Each gaze has a soft transition and a dwell, rather than an uninterrupted pendulum.
        double step = (time + phaseSlot(art) * .73) / 3.2;
        long index = (long)Math.floor(step);
        double progress = Math.clamp((step - index - .14) / .58, 0, 1);
        double blend = progress * progress * progress * (progress * (progress * 6 - 15) + 10);
        double from = Math.sin(index * 2.39996323 + phase) * 17;
        double to = Math.sin((index + 1) * 2.39996323 + phase) * 17;
        return new Pose((int)ticks, (float)(age - ticks),
                (float)(from + (to - from) * blend + Math.sin(time * .8 + phase) * 1.2),
                (float)Math.sin(time * .73 + phase * .7) * 4,
                1 + (float)Math.sin(time * 1.8 + phase) * .022f,
                (float)Math.sin(time * .6 + phase) * 2.6f,
                (float)Math.sin(time * .85 + phase + .6) * .75f,
                (float)Math.sin(time * .85 + phase) * .75f);
    }

    public static double tempo(float width, float height) {
        return Math.clamp(1 / Math.sqrt(Math.max(.12, width * height)), .68, 1.22);
    }

    public static ItemMotion item(Battle.Art art, CardDefinition.Type type, double seconds) {
        if (!applies(art) || hasPortrait(art) || type == CardDefinition.Type.STRUCTURE) return new ItemMotion(0, 0, 0);
        double phase = phaseSlot(art) * TAU / 8;
        return new ItemMotion((float)Math.sin(seconds * .7 + phase) * .8f,
                (float)Math.sin(seconds * 1.1 + phase) * (type==CardDefinition.Type.ITEM?3.2f:3.8f),
                (float)Math.toRadians(Math.sin(seconds * .85 + phase * .9) * 4));
    }

    /** Reduce angles, rather than elapsed time: long sessions cannot jump at a loop boundary. */
    public static Flow flow(Battle.Art art, double seconds) {
        double phase = phaseSlot(art) * TAU / 8;
        return new Flow(angle(seconds * .55 + phase), angle(seconds * .37 + phase * .7));
    }
    private static float angle(double value) { return (float)(value - Math.floor(value / TAU) * TAU); }
}
