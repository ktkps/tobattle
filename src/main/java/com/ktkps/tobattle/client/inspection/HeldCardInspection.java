package com.ktkps.tobattle.client.inspection;

import com.ktkps.tobattle.client.booster.BoosterWorldView;
import com.ktkps.tobattle.client.render.GuiRenderScope;
import com.ktkps.tobattle.collection.CollectionItems;
import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.platform.Lighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.*;
import java.util.UUID;

/** Read-only inspection of a physical inventory copy; it never deposits, consumes or grants cards. */
public final class HeldCardInspection implements WorldInteraction.Session {
    private final InteractionHand hand;
    private final UUID copy;
    private final WorldCardInspector inspector;
    private long closingAt,frame;
    private net.minecraft.world.phys.Vec3 anchor;
    public HeldCardInspection(InteractionHand hand,UUID copy,Battle.Face face,Battle.Stats stats){
        this.hand=hand;this.copy=copy;inspector=new WorldCardInspector(copy,face,stats,System.nanoTime());
    }
    public InteractionHand hand(){return hand;}
    public void onClose(){if(closingAt==0){closingAt=System.nanoTime();inspector.close(closingAt);}}
    public boolean finished(long now){return closingAt!=0&&now-closingAt>=220_000_000L;}
    public void complete(){}
    public void update(int x,int y,long now){
        var mc=Minecraft.getInstance();var pile=com.ktkps.tobattle.collection.CardItems.pile(mc.player.getItemInHand(hand));
        if(pile==null||pile.cards().stream().noneMatch(c->c.id().equals(copy)))onClose();
        inspector.update(x,y,now);
    }
    public void world(RenderLevelStageEvent event){
        var mc=Minecraft.getInstance();long now=System.nanoTime();var camera=event.getCamera();var position=camera.getPosition();
        float dt=frame==0?0:java.lang.Math.min(.1f,(now-frame)/1e9f);frame=now;
        if(anchor==null)anchor=position;anchor=anchor.lerp(position,1-java.lang.Math.exp(-dt*22));
        var lag=anchor.subtract(position);if(lag.length()>.08)lag=lag.normalize().scale(.08);
        var root=BoosterWorldView.create(event.getProjectionMatrix(),event.getModelViewMatrix(),camera.rotation(),new Vector3f((float)lag.x,(float)lag.y,(float)lag.z),mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight(),1,1);
        var source=WorldInteraction.handModel(event.getProjectionMatrix(),hand);if(source==null)return;
        try(var state=GuiRenderScope.state(new GuiGraphics(mc,mc.renderBuffers().bufferSource()))){
            mc.gameRenderer.lightTexture().turnOnLightLayer();
            if(mc.level.effects().constantAmbientLight())Lighting.setupNetherLevel();else Lighting.setupLevel();
            inspector.render(event,root,source,now,0);
        }
    }
    public boolean mouseClicked(double x,double y,int button){
        if(button==0&&inspector.contains(x,y))inspector.grab(System.nanoTime());else if(button==0||button==1)onClose();return true;
    }
    public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(button==0)inspector.drag(dx,dy,Minecraft.getInstance().getWindow().getGuiScaledHeight(),System.nanoTime());return true;}
    public boolean mouseReleased(double x,double y,int button){if(button==0)inspector.release(System.nanoTime());return true;}
    public boolean mouseScrolled(double x,double y,double horizontal,double vertical){return true;}
    public boolean keyPressed(int key,int scan,int modifiers){return true;}
    public void hud(GuiGraphics g,int x,int y){inspector.hud(g,x,y);}
}
