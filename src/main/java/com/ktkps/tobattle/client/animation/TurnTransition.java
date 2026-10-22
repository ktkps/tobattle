package com.ktkps.tobattle.client.animation;

/** Immutable visual announcement, sampled by the animator and copied into a frame. */
public record TurnTransition(long number, boolean own, float progress) {
    public static final float DURATION = 1.25f;
}
