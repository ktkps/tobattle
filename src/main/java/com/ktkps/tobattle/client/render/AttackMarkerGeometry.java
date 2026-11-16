package com.ktkps.tobattle.client.render;

/** The legacy flattened chevron, in card-local screen units. */
public final class AttackMarkerGeometry {
    private AttackMarkerGeometry(){}
    public static float edgeDistance(float height){return height/2+4;}
    public static float y(float x,float width){return Math.abs(x)/Math.max(1,width/2)*5-3;}
}
