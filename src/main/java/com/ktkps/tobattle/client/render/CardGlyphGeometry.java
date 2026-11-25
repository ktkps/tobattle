package com.ktkps.tobattle.client.render;

import org.joml.Matrix4f;

/** Expand glyph sampling by a fraction of a physical pixel, without changing its layout or ink shape. */
public final class CardGlyphGeometry {
    private static final int[] COMPONENTS={0,1,2,7,8};
    private CardGlyphGeometry(){}
    /** Four vertices in font order: position XYZ, color RGBA, atlas UV. */
    public static void expand(float[] quad,Matrix4f clip,int width,int height){
        float ax=project(quad,0,clip,true),ay=project(quad,0,clip,false);
        float bx=project(quad,27,clip,true),by=project(quad,27,clip,false);
        float cx=project(quad,9,clip,true),cy=project(quad,9,clip,false);
        float lengthX=(float)Math.hypot((bx-ax)*width/2,(by-ay)*height/2);
        float lengthY=(float)Math.hypot((cx-ax)*width/2,(cy-ay)*height/2);
        if(lengthX<.001f||lengthY<.001f)return;
        float px=.70f/lengthX,py=.70f/lengthY;
        // The quad may be italic or rotated; extend along its own two edges.
        for(int component:COMPONENTS){
            float origin=quad[component],x=quad[27+component]-origin,y=quad[9+component]-origin;
            quad[component]=origin-x*px-y*py;
            quad[9+component]=origin-x*px+y*(1+py);
            quad[18+component]=origin+x*(1+px)+y*(1+py);
            quad[27+component]=origin+x*(1+px)-y*py;
        }
    }
    private static float project(float[] q,int i,Matrix4f m,boolean horizontal){
        float x=q[i],y=q[i+1],z=q[i+2],w=m.m03()*x+m.m13()*y+m.m23()*z+m.m33();
        return (horizontal?m.m00()*x+m.m10()*y+m.m20()*z+m.m30():m.m01()*x+m.m11()*y+m.m21()*z+m.m31())/w;
    }
}
