package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.client.cards.CardFanScene;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Tear gesture submits one server transaction; the receipt drives all subsequent presentation. */
public final class BoosterInteraction implements com.ktkps.tobattle.client.inspection.WorldInteraction.Session {
    private String heldDeckIdentity;
    private final Minecraft minecraft=Minecraft.getInstance();
    private int width,height;
    private final long started=System.nanoTime();
    private long closingAt;
    private org.joml.Matrix4f returningFrom,lastWrapper;
    private org.joml.Matrix4f guideInverse;
    private BoosterTearGuide.Mark guide;
    private com.ktkps.tobattle.client.inspection.WorldCardInspector inspector;
    private boolean closeRequested;
    private final net.minecraft.world.InteractionHand hand;
    private net.minecraft.world.phys.Vec3 anchor;
    private long worldFrame;
    private BoosterWorldView worldView;
    private org.joml.Vector2f point(double x,double y){
        return worldView==null?new org.joml.Vector2f((float)x,(float)y):worldView.cursor(x,y);
    }
    public net.minecraft.world.InteractionHand hand(){return hand;}
    public boolean entering(){return (System.nanoTime()-started)<320_000_000L||closingAt!=0;}
    public void onClose(){
        if(inspector!=null&&closingAt==0&&reveal!=null&&reveal.scene().ready(System.nanoTime())){inspector.close(System.nanoTime());return;}
        closeRequested=true;if(closingAt==0&&(!opened||reveal!=null||!error.isEmpty())){
        dragging=rotating=false;inspection.freeze();closingAt=System.nanoTime();
        if(inspector!=null)inspector.freeze();
        if(reveal!=null){if(inspector!=null)inspector.close(closingAt);reveal.collect(closingAt+(inspector==null?0:220_000_000L));}
        if(!opened&&lastWrapper!=null)returningFrom=new org.joml.Matrix4f(lastWrapper);
    }}
    public boolean finished(long now){return closingAt!=0&&(reveal!=null?reveal.collected(now):now-closingAt>=380_000_000L);}
    public void complete(){
        if(heldDeckIdentity!=null)return;
        var connection=minecraft.getConnection();
        if(opened&&connection!=null&&connection.getConnection().isConnected())net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.ktkps.tobattle.network.BoosterOpeningNetwork.Finish(token));
    }
    private boolean dragging,rotating,opened;
    private final BoosterInspection inspection=new BoosterInspection();
    private float progress,targetProgress;
    private long lastFrame;

    private final java.util.UUID token;
    private BoosterReveal reveal;
    private String error="";
    private long requestedAt;
    private int requests,tearSoundStep=-1;
    private final String definition;
    public BoosterInteraction(java.util.UUID token,String definition,net.minecraft.world.InteractionHand hand){this.token=token;this.definition=definition;this.hand=hand;}
    public static BoosterInteraction inspectDeck(com.ktkps.tobattle.booster.BoosterOpening.Receipt receipt,net.minecraft.world.InteractionHand hand,String identity){
        var interaction=new BoosterInteraction(receipt.token(),receipt.definition(),hand);interaction.heldDeckIdentity=identity;interaction.opened=true;interaction.progress=1;interaction.reveal=new BoosterReveal(receipt,System.nanoTime(),true);return interaction;
    }
    public void result(com.ktkps.tobattle.network.BoosterOpeningNetwork.Reply reply){
        if(!token.equals(reply.token())||reveal!=null)return;
        if(reply.receipt()==null){error=reply.error();minecraft.gui.setOverlayMessage(net.minecraft.network.chat.Component.translatable("booster.tobattle.error."+error),false);if(closeRequested)onClose();return;}
        if(!token.equals(reply.receipt().token())||!definition.equals(reply.receipt().definition()))return;
        error="";reveal=new BoosterReveal(reply.receipt(),System.nanoTime());
        if(closeRequested)onClose();
    }
    private void request(long now){requestedAt=now;requests++;net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.ktkps.tobattle.network.BoosterOpeningNetwork.Commit(token));}
    private float scale(){return Math.min(width*.82f,height*.82f);}
    private org.joml.Quaternionf wrapperRotation(long now){
        return inspection.rotation().slerp(new org.joml.Quaternionf(),reveal==null?0:reveal.align(now));
    }
    private org.joml.Vector2f tearScreen(float u){return inspection.tear(u,progress,width,height,scale());}

    public void update(int mx,int my,long now){
        width=minecraft.getWindow().getGuiScaledWidth();height=minecraft.getWindow().getGuiScaledHeight();
        if(entering()){mx=my=-10000;}
        
        float dt=lastFrame==0?0:Math.min(.05f,(now-lastFrame)/1_000_000_000f);lastFrame=now;
        if(!opened&&!dragging)inspection.update(dt);
        if(!opened){
            float remaining=targetProgress-progress;
            progress+=Math.min(dt*2.2f,remaining*(1-(float)Math.exp(-dt*18)));
            if(dragging&&progress>0&&((int)(progress*12))>tearSoundStep){tearSoundStep=(int)(progress*12);BoosterReveal.sound(net.minecraft.sounds.SoundEvents.WOOL_BREAK,.9f+progress*.3f,.24f);}
            if(targetProgress>=1&&progress>.999f){progress=1;opened=true;dragging=false;inspection.freeze();request(now);}
        }
        if(opened&&reveal==null&&error.isEmpty()&&now-requestedAt>2_000_000_000L){if(requests<4)request(now);else{error="timeout";if(closeRequested)onClose();}}
        if(reveal!=null&&closingAt==0){
            reveal.scene().interactive(inspector==null);
            var point=point(mx,my);reveal.update(width,height,(int)point.x,(int)point.y,now);
        }
        if(reveal!=null&&closingAt!=0)reveal.updateCollection(width,height,now);
        if(inspector!=null){inspector.update(mx,my,now);if(inspector.finished(now))inspector=null;}
    }
    public void world(net.neoforged.neoforge.client.event.RenderLevelStageEvent event){
        if(width<=0||height<=0||minecraft.level==null)return;
        long now=System.nanoTime();var camera=event.getCamera();var position=camera.getPosition();
        float dt=worldFrame==0?0:Math.min(.1f,(now-worldFrame)/1e9f);worldFrame=now;
        if(anchor==null)anchor=position;anchor=anchor.lerp(position,1-Math.exp(-dt*22));
        var lag=anchor.subtract(position);if(lag.length()>.08)lag=lag.normalize().scale(.08);
        float handSide=hand==net.minecraft.world.InteractionHand.MAIN_HAND?1:-1;
        if(minecraft.options.mainHand().get()==net.minecraft.world.entity.HumanoidArm.LEFT)handSide=-handSide;
        worldView=BoosterWorldView.create(event.getProjectionMatrix(),event.getModelViewMatrix(),camera.rotation(),new org.joml.Vector3f((float)lag.x,(float)lag.y,(float)lag.z),width,height,1,handSide);
        float unit=worldView.unit();if(reveal!=null)reveal.scene().resolveDepths(unit);var pose=new com.mojang.blaze3d.vertex.PoseStack();pose.mulPose(worldView.pose());
        java.util.function.ToIntFunction<org.joml.Vector3f> lightAt=local->{
            var world=worldView.pose().transformPosition(new org.joml.Vector3f(local)).rotate(camera.rotation());
            return net.minecraft.client.renderer.LevelRenderer.getLightColor(minecraft.level,net.minecraft.core.BlockPos.containing(world.x+position.x,world.y+position.y,world.z+position.z));
        };
        pose.last().normal().set(BoosterWorldView.worldNormal(camera.rotation(),pose.last().normal()));
        guide=null;guideInverse=null;
        var buffers=minecraft.renderBuffers().bufferSource();
        try(var state=com.ktkps.tobattle.client.render.GuiRenderScope.state(new GuiGraphics(minecraft,buffers))){
            minecraft.gameRenderer.lightTexture().turnOnLightLayer();
            if(minecraft.level.effects().constantAmbientLight())com.mojang.blaze3d.platform.Lighting.setupNetherLevel();else com.mojang.blaze3d.platform.Lighting.setupLevel();
            var worldLight0=new org.joml.Vector3f(com.mojang.blaze3d.systems.RenderSystem.shaderLightDirections[0]);
            var worldLight1=new org.joml.Vector3f(com.mojang.blaze3d.systems.RenderSystem.shaderLightDirections[1]);
            if(heldDeckIdentity==null&&(reveal==null||reveal.wrapperVisible(now))){
                pose.pushPose();
                var model=new org.joml.Matrix4f(worldView.pose()).scale(scale()*unit).rotate(wrapperRotation(now));
                float returnProgress=closingAt==0?0:ease((now-closingAt)/380_000_000f);
                if(!opened){
                    var held=com.ktkps.tobattle.client.inspection.WorldInteraction.handModel(event.getProjectionMatrix(),hand);
                    if(held!=null)model=closingAt!=0?BoosterWorldView.blend(returningFrom==null?model:returningFrom,held,returnProgress):BoosterWorldView.blend(held,model,ease((now-started)/320_000_000f));
                }
                lastWrapper=new org.joml.Matrix4f(model);pose.setIdentity();pose.mulPose(model);
                // Foil reflections use view-space normals; rotate its light directions into that same space.
                var inverseCamera=new org.joml.Quaternionf(camera.rotation()).conjugate();
                com.mojang.blaze3d.systems.RenderSystem.setShaderLights(new org.joml.Vector3f(worldLight0).rotate(inverseCamera),new org.joml.Vector3f(worldLight1).rotate(inverseCamera));
                var wrapperWorld=model.transformPosition(new org.joml.Vector3f()).rotate(camera.rotation());
                int light=net.minecraft.client.renderer.LevelRenderer.getLightColor(minecraft.level,net.minecraft.core.BlockPos.containing(wrapperWorld.x+position.x,wrapperWorld.y+position.y,wrapperWorld.z+position.z));
                if(reveal==null){
                    BoosterPixelRenderer.render(pose,buffers,false,false,()->BoosterModel.render(pose,buffers,light,OverlayTexture.NO_OVERLAY,progress*(1-returnProgress),0,definition));
                    if(!entering()&&inspection.tearVisible(width,height,scale(),progress)){
                        guide=BoosterTearGuide.mark(Math.max(progress,BoosterWrapLayout.TEAR_MARK_U),progress,(now-started)/1e9f,dragging);
                        guideInverse=new org.joml.Matrix4f(event.getProjectionMatrix()).mul(model).invert();
                        BoosterTearGuide.render(pose,buffers,guide);
                    }
                }
                else BoosterPixelRenderer.render(pose,buffers,true,false,()->{for(boolean rear:new boolean[]{true,false})BoosterModel.renderOpening(pose,buffers,light,OverlayTexture.NO_OVERLAY,progress,reveal.stripFlight(now),2*reveal.wrapperDrop(now),definition,rear);});
                buffers.endBatch();pose.popPose();
            }
            com.mojang.blaze3d.systems.RenderSystem.setShaderLights(worldLight0,worldLight1);
            if(reveal!=null){
                var destination=new net.minecraft.world.item.ItemStack(reveal.scene().cards().size()>1?com.ktkps.tobattle.collection.CollectionItems.DECK.get():com.ktkps.tobattle.collection.CollectionItems.CARD.get());
                var held=com.ktkps.tobattle.client.inspection.WorldInteraction.handModel(event.getProjectionMatrix(),hand,destination);
                reveal.world(pose,buffers,unit,width,height,lightAt,now,inspector==null?null:inspector.copy(),held,camera.rotation());
                if(inspector!=null){
                    var card=reveal.scene().cards().stream().filter(c->c.id().equals(inspector.copy())).findFirst().orElseThrow();
                    var source=BoosterReveal.cardModel(worldView.pose(),card,unit,width,height,reveal.scene().depth(card));
                    inspector.render(event,worldView,source,now,reveal.frontDepth(unit,width,height,inspector.copy()));
                }
            }
        }
    }
    public boolean mouseClicked(double x,double y,int button){
        if(!opened&&button==1){onClose();return true;}
        if(entering())return true;
        if(opened){
            long now=System.nanoTime();
            if(inspector!=null){
                if(button==0&&inspector.contains(x,y))inspector.grab(now);
                else if(button==0||button==1)inspector.close(now);
                return true;
            }
            if(button==1){
                if(reveal!=null&&reveal.scene().ready(now))onClose();
                return true;
            }
            if(button==0&&reveal!=null){
                var point=point(x,y);var card=reveal.scene().cardAt(point.x,point.y);
                var result=reveal.click(point.x,point.y,now);
                if(result==CardFanScene.Click.INSPECT&&card!=null){
                    reveal.scene().interactive(false);
                    inspector=new com.ktkps.tobattle.client.inspection.WorldCardInspector(card.id(),card.face(),card.stats(),now);
                }else if(card==null&&reveal.scene().ready(now))onClose();
            }return true;
        }
        if(button==0&&guide!=null&&guideInverse!=null&&BoosterTearGuide.hit(guide,guideInverse,width,height,x,y)){
            inspection.freeze();dragging=true;return true;
        }
        var point=point(x,y);x=point.x;y=point.y;
        if(button==0&&inspection.onBody(x,y,width,height,scale())){inspection.grab(System.nanoTime());rotating=true;return true;}
        return true;
    }
    private static float ease(float t){t=Math.clamp(t,0,1);return 1-(1-t)*(1-t)*(1-t);}

    public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(closingAt!=0)return true;
        if(inspector!=null){inspector.drag(dx,dy,height,System.nanoTime());return true;}
        var point=point(x,y);x=point.x;y=point.y;
        if(rotating&&button==0){
            inspection.drag(dx,dy,scale(),System.nanoTime());
            return true;
        }
        if(dragging&&button==0){
            var left=tearScreen(0);var right=tearScreen(1);var line=right.sub(left);
            if(line.lengthSquared()<1)return true;
            targetProgress=Math.max(targetProgress,(float)Math.clamp(((x-left.x)*line.x+(y-left.y)*line.y)/line.lengthSquared(),0,1));
            if(targetProgress>=.995f)targetProgress=1;
            return true;
        }
        return true;
    }
    public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(reveal!=null&&inspector==null&&closingAt==0&&vertical!=0)return reveal.browse(vertical>0?-1:1,System.nanoTime());
        return true;
    }
    public boolean keyPressed(int key,int scan,int modifiers){
        if(entering())return true;
        if(reveal!=null&&inspector==null&&(key==org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT||key==org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT))return reveal.browse(key==org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT?-1:1,System.nanoTime());
        return true;
    }
    public boolean mouseReleased(double x,double y,int button){
        if(inspector!=null&&button==0)inspector.release(System.nanoTime());
        if(button==0&&(dragging||rotating)){inspection.release(System.nanoTime());dragging=false;rotating=false;return true;}
        return true;
    }
    public void hud(GuiGraphics g,int x,int y){
        if(heldDeckIdentity!=null&&minecraft.player!=null&&(!com.ktkps.tobattle.collection.CardItems.deck(minecraft.player.getItemInHand(hand))||!heldDeckIdentity.equals(com.ktkps.tobattle.collection.CardItems.identity(minecraft.player.getItemInHand(hand)))))onClose();
        if(inspector!=null&&closingAt==0)inspector.hud(g,x,y);
    }
}
