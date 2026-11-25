package com.ktkps.tobattle.client.booster;

import org.joml.*;

/** One world-plane transform is used for physical rendering and cursor ray intersection. */
public record BoosterWorldView(Matrix4f pose,Matrix4f inverse,float unit,int width,int height){
    /** Entity shaders light vertex normals in world space, before applying ModelViewMat. */
    public static Matrix3f worldNormal(Quaternionfc camera,Matrix3fc viewNormal){return new Matrix3f().rotation(camera).mul(viewNormal);}
    /** Blend complete model poses, including the real first-person item scale and orientation. */
    public static Matrix4f blend(Matrix4f from,Matrix4f to,float t){
        if(t<=0)return new Matrix4f(from);if(t>=1)return new Matrix4f(to);
        var position=from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()),t);
        var start=from.getUnnormalizedRotation(new Quaternionf()).normalize();
        var end=to.getUnnormalizedRotation(new Quaternionf()).normalize();
        // Keep affine stretch/shear introduced by the different hand/world FOVs.
        var stretch=new Matrix3f().rotation(new Quaternionf(start).conjugate()).mul(new Matrix3f(from));
        var targetStretch=new Matrix3f().rotation(new Quaternionf(end).conjugate()).mul(new Matrix3f(to));
        var linear=new Matrix3f().rotation(start.slerp(end,t)).mul(stretch.lerp(targetStretch,t));
        return new Matrix4f().set3x3(linear).setTranslation(position);
    }
    private static float ease(float t){t=java.lang.Math.clamp(t,0,1);return 1-(1-t)*(1-t)*(1-t);}
    public static BoosterWorldView create(Matrix4f projection,Matrix4f view,Quaternionf camera,Vector3f lag,int width,int height,float age,float handSide){
        float flight=ease(age/.32f),distance=.90f;
        float unit=2*distance/(projection.m11()*height),size=.65f+.35f*flight;
        var pose=new Matrix4f(view).translate(lag).rotate(camera)
            .translate(handSide*.28f*(1-flight),-.42f*(1-flight),-distance).scale(size);
        return new BoosterWorldView(pose,new Matrix4f(projection).mul(pose).invert(),unit,width,height);
    }
    public Vector2f cursor(double x,double y){
        var a=new Vector3f((float)(x/width*2-1),(float)(1-y/height*2),-1);var b=new Vector3f(a.x,a.y,1);
        inverse.transformProject(a);inverse.transformProject(b);float dz=b.z-a.z;
        if(java.lang.Math.abs(dz)<.00001f)return new Vector2f(-10000,-10000);
        float t=-a.z/dz;return new Vector2f(width*.5f+(a.x+(b.x-a.x)*t)/unit,height*.5f-(a.y+(b.y-a.y)*t)/unit);
    }
}
