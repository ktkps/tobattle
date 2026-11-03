package com.ktkps.tobattle.client.booster;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;

/** Tear gesture submits one server transaction; the receipt drives all subsequent presentation. */
public final class BoosterScreen extends Screen {
    private boolean dragging,rotating,opened;
    private float yaw,pitch;
    private float progress,targetProgress;
    private long lastFrame;
    private long openedAt;
    private final java.util.UUID token;
    private BoosterReveal reveal;
    private String error="";
    private long requestedAt;
    private int requests,tearSoundStep=-1;
    private final String definition;
    public BoosterScreen(java.util.UUID token,String definition){super(Component.translatable("screen.tobattle.booster"));this.token=token;this.definition=definition;}
    public void result(com.ktkps.tobattle.network.BoosterOpeningNetwork.Reply reply){
        if(!token.equals(reply.token())||reveal!=null)return;
        if(reply.receipt()==null){error=reply.error();return;}
        if(!token.equals(reply.receipt().token())||!definition.equals(reply.receipt().definition()))return;
        error="";openedAt=System.nanoTime();reveal=new BoosterReveal(reply.receipt(),openedAt);
    }
    private void request(long now){requestedAt=now;requests++;net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.ktkps.tobattle.network.BoosterOpeningNetwork.Commit(token));}
    @Override public boolean shouldCloseOnEsc(){return !opened||!error.isEmpty()||reveal!=null&&reveal.ready(System.nanoTime());}
    private float scale(){return Math.min(width*.72f,height*.72f);}
    private org.joml.Quaternionf rotation(){return new org.joml.Quaternionf().rotateY((float)Math.toRadians(yaw)).rotateX((float)Math.toRadians(pitch));}
    private boolean onBody(double x,double y){
        var inverse=new org.joml.Matrix4f().rotation(rotation()).invert();
        var origin=new org.joml.Vector3f((float)(x-width*.5)/scale(),(float)(height*.5-y)/scale(),0);
        inverse.transformPosition(origin);
        var direction=inverse.transformDirection(new org.joml.Vector3f(0,0,1));
        origin.fma(-origin.z/direction.z,direction);
        return Math.abs(origin.x)<.32f&&origin.y>-.42f&&origin.y<BoosterModel.TEAR_Y-.025f;
    }
    private org.joml.Vector3f tearScreen(float u){
        var point=BoosterModel.tearPoint(u);
        point.rotate(rotation());
        return new org.joml.Vector3f(width*.5f+point.x*scale(),height*.5f-point.y*scale(),0);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        long now=System.nanoTime();
        float dt=lastFrame==0?0:Math.min(.05f,(now-lastFrame)/1_000_000_000f);lastFrame=now;
        if(!opened){
            float remaining=targetProgress-progress;
            progress+=Math.min(dt*2.2f,remaining*(1-(float)Math.exp(-dt*18)));
            if(dragging&&progress>0&&((int)(progress*12))>tearSoundStep){tearSoundStep=(int)(progress*12);BoosterReveal.sound(net.minecraft.sounds.SoundEvents.WOOL_BREAK,.9f+progress*.3f,.24f);}
            if(targetProgress>=1&&progress>.999f){progress=1;opened=true;dragging=false;request(now);}
        }
        if(opened&&reveal==null&&error.isEmpty()&&now-requestedAt>2_000_000_000L){if(requests<4)request(now);else error="timeout";}
        g.fillGradient(0,0,width,height,0xFF121725,0xFF03050A);
        wrapper(g,now,true);
        if(reveal!=null)reveal.render(g,font,width,height,mx,my,now);
        wrapper(g,now,false);
        String hint=!error.isEmpty()?"booster.tobattle.error."+error:!opened?"screen.tobattle.booster.pull":reveal==null?"booster.tobattle.waiting":reveal.ready(now)?"booster.tobattle.done":reveal.deck()?"booster.tobattle.deck_received":"booster.tobattle.reveal";
        g.drawCenteredString(font,Component.translatable(hint),width/2,height-24,0xFFC5CBD6);
        super.render(g,mx,my,partial);
    }
    private void wrapper(GuiGraphics g,long now,boolean rear){
        if(reveal!=null&&!reveal.wrapperVisible(now))return;
        g.flush();RenderSystem.enableDepthTest();
        var pose=g.pose();pose.pushPose();
        try{
            float alignment=reveal==null?0:reveal.align(now);
            pose.translate(width*.5,height*.5,160);pose.scale(scale(),-scale(),scale());
            pose.mulPose(new org.joml.Quaternionf().rotateY((float)Math.toRadians(yaw*(1-alignment))).rotateX((float)Math.toRadians(pitch*(1-alignment))));
            RenderSystem.depthMask(true);
            BoosterModel.renderOpening(pose,g.bufferSource(),0xF000F0,OverlayTexture.NO_OVERLAY,progress,reveal==null?0:reveal.topFlight(now),reveal==null?0:(height+scale())/scale()*reveal.slide(now),definition,rear);
            g.flush();
        }finally{pose.popPose();RenderSystem.disableDepthTest();}
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(opened){if(button==0&&reveal!=null&&reveal.click(System.nanoTime()))onClose();return true;}
        var grab=tearScreen(progress);
        if(button==0&&!opened&&Math.abs(y-grab.y)<Math.max(12,scale()*.055)&&Math.abs(x-grab.x)<Math.max(18,scale()*.08)){
            dragging=true;return true;
        }
        if(button==0&&onBody(x,y)){rotating=true;return true;}
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(rotating&&button==0){
            yaw=(float)Math.clamp(yaw+dx/scale()*100,-28,28);
            pitch=(float)Math.clamp(pitch+dy/scale()*75,-18,18);
            return true;
        }
        if(dragging&&button==0){
            var left=tearScreen(0);var right=tearScreen(1);var line=right.sub(left);
            targetProgress=Math.max(targetProgress,(float)Math.clamp(((x-left.x)*line.x+(y-left.y)*line.y)/line.lengthSquared(),0,1));
            if(targetProgress>=.995f)targetProgress=1;
            return true;
        }
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(button==0&&(dragging||rotating)){dragging=false;rotating=false;return true;}
        return super.mouseReleased(x,y,button);
    }
}
