package com.ktkps.tobattle.client.animation;

/** The result is announced only after the presentation queue and its visible effect tails finish. */
public record BattleResult(Kind kind,float age) {
    public enum Kind { VICTORY, DEFEAT, DRAW }
    public boolean canConfirm(){return age>=.8f;}
}
