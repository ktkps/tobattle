package com.ktkps.tobattle.client.booster;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Object-sized cells; changing camera distance preserves the number of model pixels. */
public record BoosterPixelGrid(float x,float y,float width,float height,float step){
    public int columns(){return Math.round(width/step);}
    public int rows(){return Math.round(height/step);}
    public static float step(Matrix4f clip,int viewportWidth,int viewportHeight){
        var center=new Vector4f(0,0,0,1).mul(clip);
        float x=(float)Math.hypot(clip.m00()*viewportWidth,clip.m01()*viewportHeight);
        float y=(float)Math.hypot(clip.m10()*viewportWidth,clip.m11()*viewportHeight);
        return Math.max(.01f,Math.max(x,y)/Math.max(.00001f,Math.abs(center.w))/200f);
    }
    public static BoosterPixelGrid bounds(Matrix4f clip,int viewportWidth,int viewportHeight,float step,boolean opening){
        float left=Float.POSITIVE_INFINITY,right=Float.NEGATIVE_INFINITY,bottom=left,top=right;
        for(int i=0;i<8;i++){
            var p=new Vector4f((i&1)==0?(opening?-1.2f:-.34f):(opening?1.4f:.34f),(i&2)==0?(opening?-3f:-.52f):(opening?1.5f:.52f),(i&4)==0?-.20f:.20f,1).mul(clip);
            if(p.w<=.00001f)return new BoosterPixelGrid(0,0,(float)Math.ceil(viewportWidth/step)*step,(float)Math.ceil(viewportHeight/step)*step,step);
            float x=(p.x/p.w+1)*viewportWidth*.5f,y=(p.y/p.w+1)*viewportHeight*.5f;
            left=Math.min(left,x);right=Math.max(right,x);bottom=Math.min(bottom,y);top=Math.max(top,y);
        }
        var center=new Vector4f(0,0,0,1).mul(clip);
        float ox=(center.x/center.w+1)*viewportWidth*.5f,oy=(center.y/center.w+1)*viewportHeight*.5f;
        float x=ox+(float)Math.floor((left-ox)/step)*step-step,y=oy+(float)Math.floor((bottom-oy)/step)*step-step;
        float r=ox+(float)Math.ceil((right-ox)/step)*step+step,t=oy+(float)Math.ceil((top-oy)/step)*step+step;
        return new BoosterPixelGrid(x,y,Math.max(0,r-x),Math.max(0,t-y),step);
    }
    /** Full-resolution print captures only visible pixels, never the off-screen projection. */
    public BoosterPixelGrid visible(int viewportWidth,int viewportHeight){
        float left=Math.clamp(x,0,viewportWidth),bottom=Math.clamp(y,0,viewportHeight);
        float right=Math.clamp(x+width,0,viewportWidth),top=Math.clamp(y+height,0,viewportHeight);
        return new BoosterPixelGrid(left,bottom,Math.max(0,right-left),Math.max(0,top-bottom),1);
    }
    public Matrix4f projection(Matrix4f original,int viewportWidth,int viewportHeight){
        return new Matrix4f().translation((viewportWidth-2f*x-width)/width,(viewportHeight-2f*y-height)/height,0)
            .scale(viewportWidth/(float)width,viewportHeight/(float)height,1).mul(original);
    }
}
