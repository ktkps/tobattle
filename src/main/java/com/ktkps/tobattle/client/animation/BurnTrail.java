package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.core.BoardGeometry;

/** Only visual geometry and time; contains no face or executable card data. */
public record BurnTrail(long sequence,long card,BoardGeometry.Pose pose,boolean reverseFace,float age) {
    public static final float DURATION=.9f, TAIL=.55f;
    /** Card-local burn edge. Noise vanishes at both endpoints: no initial holes or final scraps. */
    public static float edge(long seed,float progress,float x) {
        float p=Math.clamp(progress,0,1);
        double phase=(seed%997)*.317;
        double noise=Math.sin(x*.13+phase)*4+Math.sin(x*.41-phase*2)*2+Math.sin(x*.91+phase)*.8;
        return (float)Math.clamp(200*(1-p)+noise*Math.sin(p*Math.PI),0,200);
    }
}
