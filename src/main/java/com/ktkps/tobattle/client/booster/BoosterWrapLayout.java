package com.ktkps.tobattle.client.booster;

/** A single unrolled sheet. Its two cut edges meet only at the rear lap seam. */
final class BoosterWrapLayout {
    static final int WIDTH=640,HEIGHT=400,FACE_WIDTH=288,BACK_HALF=144,SIDE_WIDTH=32;
    static final int FRONT_X=BACK_HALF+SIDE_WIDTH,REAR_LEFT_X=FRONT_X+FACE_WIDTH+SIDE_WIDTH;
    static final float SEAM_START=.47f,SEAM_END=.53f;
    static final float TEAR_MARK_U=.045f;
    private BoosterWrapLayout(){}
    static float front(float u){return (FRONT_X+u*FACE_WIDTH)/WIDTH;}
    // A quad on either side of the cut must use its own copy of the seam vertex.
    static float back(float u,boolean lowHalf){return (lowHalf?REAR_LEFT_X+u*FACE_WIDTH:(u-.5f)*FACE_WIDTH)/WIDTH;}
    static float side(boolean left,float around){return (left?FRONT_X-SIDE_WIDTH*around:FRONT_X+FACE_WIDTH+SIDE_WIDTH*around)/WIDTH;}
}
