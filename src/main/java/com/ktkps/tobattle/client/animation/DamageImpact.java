package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.BoardGeometry;

/** A confirmed impact keeps its own visual lifetime even after its card has departed. */
public record DamageImpact(long sequence, long card, BoardGeometry.Pose pose, int amount, boolean fatal, float age) {
    public static final float DURATION=.7f;
}
