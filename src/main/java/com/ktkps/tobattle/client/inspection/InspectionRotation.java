package com.ktkps.tobattle.client.inspection;
import org.joml.Quaternionf;
import org.joml.Vector2f;
/** Shared physical drag, damping and rotational inertia. */
public final class InspectionRotation {
    private final Quaternionf orientation=new Quaternionf(),target=new Quaternionf();
    private final Vector2f velocity=new Vector2f();
    private boolean dragging;
    private long lastDrag;
    public Quaternionf rotation(){return new Quaternionf(orientation);}
    public void grab(long now){dragging=true;lastDrag=now;velocity.zero();target.set(orientation);}
    public void drag(double dx,double dy,float scale,long now){
        if(!dragging)return;
        float x=(float)dx/scale*(float)Math.PI,y=(float)dy/scale*(float)Math.PI;
        target.premul(new Quaternionf().rotateY(x).rotateX(y)).normalize();
        float dt=Math.clamp((now-lastDrag)/1_000_000_000f,.008f,.1f);lastDrag=now;
        velocity.lerp(new Vector2f(x/dt,y/dt),.45f);
        float speed=velocity.length();if(speed>5)velocity.mul(5/speed);
    }
    public void release(long now){dragging=false;if(now-lastDrag>100_000_000L)velocity.zero();}
    public void freeze(){dragging=false;velocity.zero();target.set(orientation);}
    public void update(float dt){
        dt=Math.clamp(dt,0,.05f);
        if(!dragging){
            float damping=(float)Math.exp(-dt*10),travel=(1-damping)/10;
            target.premul(new Quaternionf().rotateY(velocity.x*travel).rotateX(velocity.y*travel)).normalize();
            velocity.mul(damping);if(velocity.lengthSquared()<.0001f)velocity.zero();
        }
        orientation.slerp(target,1-(float)Math.exp(-dt*28)).normalize();
    }
}
