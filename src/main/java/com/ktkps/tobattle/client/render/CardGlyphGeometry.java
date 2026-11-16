package com.ktkps.tobattle.client.render;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Expand glyph sampling by a fraction of a physical pixel, without changing its layout or ink shape. */
public final class CardGlyphGeometry {
    private static final int[] COMPONENTS={0,1,2,7,8};
    private CardGlyphGeometry(){}
    /** Four vertices in font order: position XYZ, color RGBA, atlas UV. */
    public static void expand(float[] quad,Matrix4f clip,int width,int height){
        var a=new Vector4f(quad[0],quad[1],quad[2],1).mul(clip);
        var b=new Vector4f(quad[27],quad[28],quad[29],1).mul(clip);
        var c=new Vector4f(quad[9],quad[10],quad[11],1).mul(clip);
        float lengthX=(float)Math.hypot((b.x/b.w-a.x/a.w)*width/2,(b.y/b.w-a.y/a.w)*height/2);
        float lengthY=(float)Math.hypot((c.x/c.w-a.x/a.w)*width/2,(c.y/c.w-a.y/a.w)*height/2);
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
}
