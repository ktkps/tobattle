package com.ktkps.tobattle.client.booster;

import org.joml.Quaternionf;
import static com.ktkps.tobattle.acceptance.Checks.*;

public final class BoosterInspectionAcceptance {
    public static void run(){
        var near=new org.joml.Matrix4f().setPerspective(1.2f,16/9f,.05f,100).translate(0,0,-1);
        var far=new org.joml.Matrix4f().setPerspective(1.2f,16/9f,.05f,100).translate(0,0,-2);
        check(Math.abs(BoosterPixelGrid.step(near,1920,1080)/BoosterPixelGrid.step(far,1920,1080)-2)<.001f,"Model pixel density changes with camera distance");
        for(float angle:new float[]{0,.3f,1.57f,3.14f}){
            var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(70),16/9f,.05f,100);
            var model=new org.joml.Matrix4f().translation(.04f,-.03f,-.9f).rotateY(angle).scale(.7f);
            var clip=new org.joml.Matrix4f(projection).mul(model);var grid=BoosterPixelGrid.bounds(clip,1920,1080,2,false);
            check(Math.abs(grid.width()/2-Math.round(grid.width()/2))<.001f&&Math.abs(grid.height()/2-Math.round(grid.height()/2))<.001f,"Crop breaks object pixel cells");
            var p=new org.joml.Vector4f(.05f,.1f,0,1).mul(clip);
            float x=(p.x/p.w+1)*960,y=(p.y/p.w+1)*540;
            var cropped=new org.joml.Vector4f(.05f,.1f,0,1).mul(model).mul(grid.projection(projection,1920,1080));
            check(Math.abs((cropped.x/cropped.w+1)*grid.columns()*.5f-(x-grid.x())/2)<.001f,"Cropped pixel reprojection shifts the wrapper");
            check(Math.abs((cropped.y/cropped.w+1)*grid.rows()*.5f-(y-grid.y())/2)<.001f,"Cropped pixel reprojection shifts vertically");
        }
        // Regression: opening projected to 43271 x 34245 and exceeded the GPU limit.
        var oversized=new BoosterPixelGrid(-21000,-16000,43271,34245,4).visible(1920,1080);
        equal(1920,oversized.columns());equal(1080,oversized.rows());
        var offscreenGrid=new BoosterPixelGrid(5000,5000,100,100,4).visible(1920,1080);
        check(offscreenGrid.width()==0&&offscreenGrid.height()==0,"Off-screen pack allocates a print target");
        for(float distance:new float[]{.001f,.05f,.2f,.9f,2f})for(float angle:new float[]{0,.6f,1.57f}){
            var clip=new org.joml.Matrix4f().setPerspective(1.2f,16/9f,.05f,100).translate(0,0,-distance).rotateY(angle);
            var crop=BoosterPixelGrid.bounds(clip,1920,1080,BoosterPixelGrid.step(clip,1920,1080),true).visible(1920,1080);
            check(Float.isFinite(crop.width())&&crop.width()<=1920&&crop.height()<=1080,"Opening print capture exceeds viewport");
        }
        var motion=new BoosterInspection();
        check(motion.tearVisible(800,600,400,0),"Front tear handle hidden");
        for(float progress:new float[]{0,.3f,.7f}){
            var guide=BoosterTearGuide.mark(Math.max(progress,BoosterWrapLayout.TEAR_MARK_U),progress,.6f,false);
            var physical=BoosterModel.tearPoint(Math.max(progress,BoosterWrapLayout.TEAR_MARK_U),progress);
            check(Math.abs(guide.center().x-physical.x)<.00001&&Math.abs(guide.center().y-physical.y)<.00001,"Breathing ring drifts from the actual tear handle");
            check(guide.center().z>=.040f,"Grab ring can sink into the foil shoulder");
            for(float angle:new float[]{0,.6f,1})for(float fov:new float[]{50,90,110}){
                var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(fov),800/600f,.05f,100);
                var model=new org.joml.Matrix4f().translation(.06f,-.02f,-.9f).rotateY(angle).rotateX(.25f).scale(.8f);
                var clip=new org.joml.Matrix4f(projection).mul(model);var inverse=new org.joml.Matrix4f(clip).invert();
                for(int i=0;i<24;i++){
                    double a=i*Math.PI/12;
                    var edge=new org.joml.Vector3f(guide.center()).add((float)Math.cos(a)*guide.radius(),(float)Math.sin(a)*guide.radius(),0);
                    clip.transformProject(edge);
                    check(BoosterTearGuide.hit(guide,inverse,800,600,(edge.x+1)*400,(1-edge.y)*300),"Part of the visible circle cannot be grabbed");
                }
                var outside=new org.joml.Vector3f(guide.center()).add(guide.radius()*2,0,0);clip.transformProject(outside);
                check(!BoosterTearGuide.hit(guide,inverse,800,600,(outside.x+1)*400,(1-outside.y)*300),"Grab circle captures far outside its border");
            }
        }
        var quiet=BoosterTearGuide.mark(.045f,0,1.8f,false);var bright=BoosterTearGuide.mark(.045f,0,.6f,false);
        check(bright.radius()>quiet.radius()&&bright.alpha()>quiet.alpha()&&bright.alpha()<90,"Grab ring is not a dim breathing accent");
        var print=new java.awt.image.BufferedImage(288,400,java.awt.image.BufferedImage.TYPE_INT_ARGB);BoosterAppearance.tearMark(print,new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_ARGB));
        int lineY=Math.round(400*(.46f-BoosterModel.TEAR_Y)/.92f);
        check((print.getRGB(64,lineY)>>>24)>0&&(print.getRGB(68,lineY)>>>24)==0,"Printed tear line is not dashed");
        motion.grab(0);motion.drag(200,0,400,16_000_000);
        for(int i=0;i<60;i++)motion.update(1/60f);
        check(motion.onBody(400,300,800,600,400),"Pack cannot be grabbed in profile");
        check(!motion.tearVisible(800,600,400,0),"Side-on tear handle remains visible");
        motion.drag(200,0,400,32_000_000);for(int i=0;i<60;i++)motion.update(1/60f);
        check(!motion.tearVisible(800,600,400,0),"Rear tear handle remains visible");
        motion.freeze();var frozen=motion.rotation();for(int i=0;i<60;i++)motion.update(1/60f);
        check(Math.abs(frozen.dot(motion.rotation()))>.99999f,"Tearing does not stop inertia");
        Quaternionf slow=coast(30),fast=coast(120);
        check(Math.abs(slow.dot(fast))>.999f,"Inspection depends on frame rate");
        check(Math.abs(slow.lengthSquared()-1)<.00001f,"Inspection quaternion drifted");
    }
    private static Quaternionf coast(int fps){
        var motion=new BoosterInspection();motion.grab(0);motion.drag(50,20,400,16_000_000);
        motion.release(16_000_000);for(int i=0;i<fps*2;i++)motion.update(1f/fps);
        return motion.rotation();
    }
}
