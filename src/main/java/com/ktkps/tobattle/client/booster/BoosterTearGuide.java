package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import org.joml.Vector3f;

/** A quiet breathing grab ring attached to the same physical tear point as the gesture. */
public final class BoosterTearGuide {
    private BoosterTearGuide(){}
    public record Mark(Vector3f center,float radius,int alpha){}
    public static Mark mark(float u,float tear,float seconds,boolean held){
        float breath=held?0:(float)(.5+.5*Math.sin(seconds*Math.PI*2/2.4));
        var center=BoosterModel.tearPoint(u,tear);center.z=Math.max(.040f,center.z+.004f);
        return new Mark(center,held?.022f:.024f+breath*.003f,held?86:38+(int)(breath*24));
    }
    public static boolean hit(Mark mark,org.joml.Matrix4f inverseClip,int width,int height,double mouseX,double mouseY){
        var a=new Vector3f((float)(mouseX/width*2-1),(float)(1-mouseY/height*2),-1);var b=new Vector3f(a.x,a.y,1);
        inverseClip.transformProject(a);inverseClip.transformProject(b);float dz=b.z-a.z;
        if(Math.abs(dz)<.00001f)return false;
        float t=(mark.center.z-a.z)/dz;if(t<0||t>1)return false;
        float x=a.x+(b.x-a.x)*t-mark.center.x,y=a.y+(b.y-a.y)*t-mark.center.y;
        float radius=Math.max(.027f,mark.radius)+.006f;
        return x*x+y*y<=radius*radius;
    }
    static void render(PoseStack pose,MultiBufferSource.BufferSource buffers,Mark mark){
        buffers.endBatch();
        RenderSystem.enableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.enableCull();
        RenderSystem.setShaderColor(1,1,1,1);RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<48;i++){
            double a=i*Math.PI/24,b=(i+1)*Math.PI/24;
            float r=mark.radius,inner=r-.002f;
            vertex(mesh,pose,mark,a,inner,mark.alpha);vertex(mesh,pose,mark,a,r,mark.alpha);
            vertex(mesh,pose,mark,b,r,mark.alpha);vertex(mesh,pose,mark,b,inner,mark.alpha);
            vertex(mesh,pose,mark,0,0,mark.alpha/5);vertex(mesh,pose,mark,a,inner,mark.alpha/5);
            vertex(mesh,pose,mark,b,inner,mark.alpha/5);vertex(mesh,pose,mark,0,0,mark.alpha/5);
        }
        BufferUploader.drawWithShader(mesh.buildOrThrow());RenderSystem.depthMask(true);
    }
    private static void vertex(BufferBuilder mesh,PoseStack pose,Mark mark,double angle,float radius,int alpha){
        mesh.addVertex(pose.last().pose(),mark.center.x+(float)Math.cos(angle)*radius,mark.center.y+(float)Math.sin(angle)*radius,mark.center.z).setColor((alpha<<24)|0xE3D8BD);
    }
}
