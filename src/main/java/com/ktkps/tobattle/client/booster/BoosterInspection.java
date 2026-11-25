package com.ktkps.tobattle.client.booster;

import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Owns only the temporary inspection gesture, its orientation and projected hit areas. */
final class BoosterInspection {
    private final com.ktkps.tobattle.client.inspection.InspectionRotation motion=new com.ktkps.tobattle.client.inspection.InspectionRotation();
    Quaternionf rotation(){return motion.rotation();}
    void grab(long now){motion.grab(now);}
    void drag(double dx,double dy,float scale,long now){motion.drag(dx,dy,scale,now);}
    void release(long now){motion.release(now);}
    void freeze(){motion.freeze();}
    void update(float dt){motion.update(dt);}
    Vector2f project(Vector3f point,int width,int height,float scale){
        point.rotate(rotation());return new Vector2f(width*.5f+point.x*scale,height*.5f-point.y*scale);
    }
    Vector2f tear(float u,float progress,int width,int height,float scale){return project(BoosterModel.tearPoint(u,progress),width,height,scale);}
    boolean tearVisible(int width,int height,float scale,float progress){
        return new Vector3f(0,0,1).rotate(rotation()).z>.4f&&tear(0,progress,width,height,scale).distance(tear(1,progress,width,height,scale))>40;
    }
    boolean onBody(double x,double y,int width,int height,float scale){
        float left=Float.POSITIVE_INFINITY,right=Float.NEGATIVE_INFINITY,top=left,bottom=right;
        for(int i=0;i<8;i++){
            var p=project(new Vector3f((i&1)==0?-.285f:.285f,(i&2)==0?-.46f:.46f,(i&4)==0?-.035f:.035f),width,height,scale);
            left=Math.min(left,p.x);right=Math.max(right,p.x);top=Math.min(top,p.y);bottom=Math.max(bottom,p.y);
        }
        return x>=left-10&&x<=right+10&&y>=top-10&&y<=bottom+10;
    }
}
