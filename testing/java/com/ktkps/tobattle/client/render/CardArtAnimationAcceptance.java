package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import org.joml.Matrix4f;
import java.util.HashSet;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Motion timing, bounded capture work and viewport rejection, without starting Minecraft. */
public final class CardArtAnimationAcceptance {
    private CardArtAnimationAcceptance() {}

    public static void run() {
        var clock=new CardArtAnimation.Clock(0);
        equal(1.0,clock.seconds(1_000_000_000L));
        clock.setEnabled(false,2_000_000_000L);
        equal(2.0,clock.seconds(90_000_000_000L));
        clock.setEnabled(true,90_000_000_000L);
        equal(2.0,clock.seconds(90_000_000_000L));
        equal(3.0,clock.seconds(91_000_000_000L));
        var ordinary=new Battle.Art("minecraft:apple","","common",91);
        var holo=ordinary.withFinish("holographic",37);
        var creature=new Battle.Art("","minecraft:zombie","common",91,"holographic",37);
        check(!CardArtAnimation.applies(ordinary)&&CardArtAnimation.applies(holo),"Motion changes ordinary cards");
        check(!CardArtAnimation.hasPortrait(holo)&&CardArtAnimation.hasPortrait(creature),"Items enter the model animation cache");
        equal(new CardArtAnimation.ItemMotion(0,0,0),CardArtAnimation.item(holo,CardDefinition.Type.STRUCTURE,1));
        equal(new CardArtAnimation.ItemMotion(0,0,0),CardArtAnimation.item(creature,CardDefinition.Type.CREATURE,1));
        equal(new CardArtAnimation.ItemMotion(0,0,0),CardArtAnimation.item(ordinary,CardDefinition.Type.SPELL,1));
        var phases=new HashSet<Integer>();
        for(int seed=0;seed<32;seed++) {
            var art=creature.withFinish("holographic",seed);
            phases.add(CardArtAnimation.phaseSlot(art));
            var captures=new HashSet<Long>();
            for(int frame=0;frame<120;frame++) {
                double time=3+frame/120.0;
                var sample=CardArtAnimation.frameAt(art,time,CardArtAnimation.PORTRAIT_FPS);
                captures.add(sample.stamp());
                check(sample.seconds()<=time+.000001&&time-sample.seconds()<=.050001,"Portrait uses a future or stale pose");
                equal(sample,CardArtAnimation.frameAt(art,time,CardArtAnimation.PORTRAIT_FPS));
                var pose=CardArtAnimation.pose(art,time,.6f,1.8f);
                check(pose.breath()>=.9779f&&pose.breath()<=1.0221f,"Breathing changes the composition too much");
                check(Math.abs(pose.look())<=18.201&&Math.abs(pose.nod())<=4.001,"Portrait motion exceeds its pose allowance");
                check(pose.partial()>=0&&pose.partial()<1,"Invalid native animation partial tick");
            }
            check(captures.size()>=19&&captures.size()<=21,"120 requests caused "+captures.size()+" captures per second");
        }
        check(phases.size()==8,"Copy phases are not distributed across refresh intervals");
        for(var type:new CardDefinition.Type[]{CardDefinition.Type.ITEM,CardDefinition.Type.SPELL}) {
            var first=CardArtAnimation.item(holo,type,0);
            double travelled=0;
            for(int n=1;n<=60;n++) {
                var next=CardArtAnimation.item(holo,type,n/60.0);
                travelled+=Math.hypot(next.x()-first.x(),next.y()-first.y());
                check(Math.abs(next.roll())<=Math.toRadians(4.001),"Item spins instead of swaying");
                first=next;
            }
            check(travelled>.45,"Item movement is imperceptible during the first second");
        }
        check(CardArtAnimation.tempo(4,4)<CardArtAnimation.tempo(.3f,.4f),"Massive models move as fast as small ones");
        int dwell=0,turning=0;
        for(double time=0;time<30;time+=.1){
            var a=CardArtAnimation.pose(creature,time,.6f,1.8f);
            var b=CardArtAnimation.pose(creature,time+.001,.6f,1.8f);
            double speed=Math.abs(b.look()-a.look())/.001;
            check(speed<40,"Gaze jumps between targets");
            if(speed<1.6)dwell++;if(speed>4)turning++;
        }
        check(dwell>50&&turning>50,"Gaze has no distinct turns and dwell periods");
        for(var type:new CardDefinition.Type[]{CardDefinition.Type.CREATURE,CardDefinition.Type.HERO})
            for(float[] size:new float[][]{{.6f,2.9f},{1.95f,2.2f},{4,4},{.3f,.4f}})
                for(int n=0;n<120;n++){
                    var pose=CardArtAnimation.pose(creature,n*.25,size[0],size[1]);
                    var stage=CardArtStage.collectible(type).portrait();
                    var frame=CardArtStage.frame(stage,136,188,.5f,size[0],size[1],225+stage.yawOffset()+pose.turn(),stage.roll()+pose.lean(),pose.breath());
                    check(frame.top()>=0,"Stronger breathing clips the upper portrait");
                    check(frame.spanX()*frame.scale()<=136,"Body turn clips the side of its portrait");
                }
        for(var type:new CardDefinition.Type[]{CardDefinition.Type.ITEM,CardDefinition.Type.SPELL})for(boolean square:new boolean[]{false,true}){
            var stage=CardArtStage.collectible(type);var placement=stage.item(square);var pivot=stage.pivot(type,square);
            double maxY=square?144:200,factor=square?.6:1;
            for(int n=0;n<120;n++){
                var motion=CardArtAnimation.item(holo,type,n*.25);
                double base=Math.toRadians(placement.rotation()+2.1*placement.seededRotation()/.15f);
                if(placement.seededRotation()==0)base=Math.toRadians(placement.rotation());
                for(int x:new int[]{-1,1})for(int y:new int[]{-1,1}){
                    double px=placement.anchorX()*144+(x*Math.cos(base)-y*Math.sin(base))*placement.size()/2;
                    double py=placement.anchorY()*maxY+(x*Math.sin(base)+y*Math.cos(base))*placement.size()/2;
                    double dx=px-pivot.x*144,dy=py-pivot.y*200,r=motion.roll()*factor;
                    double tx=pivot.x*144+dx*Math.cos(r)-dy*Math.sin(r)+motion.x()*factor;
                    double ty=pivot.y*200+dx*Math.sin(r)+dy*Math.cos(r)+motion.y()*factor;
                    check(tx>=0&&tx<=144&&ty>=0&&ty<=maxY,"Sway cuts off a sprite at the print boundary");
                }
            }
        }
        // Angle reduction must preserve continuous sin/cos, including very long sessions.
        for(double time:new double[]{0,100,1e6,1e9}) {
            var a=CardArtAnimation.flow(holo,time);var b=CardArtAnimation.flow(holo,time+.001);
            check(Math.abs(Math.sin(a.first())-Math.sin(b.first()))<.001,"Flow jumps at its loop boundary");
        }
        var viewport=new Matrix4f().setOrtho(0,960,540,0,-4096,4096);
        check(BattleCardRenderer.inViewport(new Matrix4f(viewport).translate(100,100,0)),"Visible card culled");
        check(BattleCardRenderer.inViewport(new Matrix4f(viewport).translate(-120,100,0)),"Partially visible card culled");
        check(BattleCardRenderer.inViewport(new Matrix4f(viewport).translate(970,10,0).rotateZ(1)),"Rotated visible corner culled");
        check(!BattleCardRenderer.inViewport(new Matrix4f(viewport).translate(1200,100,0)),"Offscreen card reaches its material pass");
        check(!BattleCardRenderer.inViewport(new Matrix4f(viewport).translate(100,-400,0)),"Offscreen card reaches portrait capture");
        System.out.println("PASS collectible motion: pause/resume, 20 Hz capture ceiling, eight copy phases, first-second motion, stable structures and viewport culling");
    }
}
