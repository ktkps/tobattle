package com.ktkps.tobattle.client.inspection;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;

/** One input/camera lifetime for floating booster opening and held-card inspection. */
public final class WorldInteraction {
    public interface Session {
        net.minecraft.world.InteractionHand hand();
        void onClose();
        boolean finished(long now);
        void complete();
        void update(int mouseX,int mouseY,long now);
        void world(net.neoforged.neoforge.client.event.RenderLevelStageEvent event);
        boolean mouseClicked(double x,double y,int button);
        boolean mouseDragged(double x,double y,int button,double dx,double dy);
        boolean mouseReleased(double x,double y,int button);
        boolean mouseScrolled(double x,double y,double horizontal,double vertical);
        boolean keyPressed(int key,int scan,int modifiers);
        default void hud(net.minecraft.client.gui.GuiGraphics g,int x,int y){}
    }
    private static Session active;
    private static float yaw,pitch;
    private static net.minecraft.client.CameraType previousCamera;
    private static double mouseX,mouseY;
    private static boolean held;
    private static long renderFrame;
    private record HandPose(Matrix4f clip,Matrix4f itemTransform,ItemStack stack,net.minecraft.client.multiplayer.ClientLevel level,long frame){}
    private static final java.util.Map<ItemDisplayContext,HandPose> handClips=new java.util.EnumMap<>(ItemDisplayContext.class);
    private static HandPose inspectionHand;
    public static Matrix4f handModel(RenderLevelStageEvent event,InteractionHand hand){
        return handModel(event,hand,null);
    }
    public static Matrix4f handModel(RenderLevelStageEvent event,InteractionHand hand,ItemStack target){
        var mc=Minecraft.getInstance();
        var context=handContext(hand);
        var captured=inspectionHand;
        if(captured!=null&&captured.level==mc.level){
            var projection=event.getProjectionMatrix();
            var model=target==null?new Matrix4f(projection).invert().mul(captured.clip)
                    :retargetHand(projection,captured.clip,captured.itemTransform,itemTransform(target,context));
            if(model.isFinite())return model;
        }
        return handAnchor(event.getModelViewMatrix(),event.getCamera().rotation(),context==ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
    }
    private static ItemDisplayContext handContext(InteractionHand hand){
        boolean right=Minecraft.getInstance().player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT;
        if(hand==InteractionHand.OFF_HAND)right=!right;
        return right?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
    }
    /** Some hand renderers do not emit a first-person item draw. The scene can still enter and exit on that side. */
    public static Matrix4f handAnchor(Matrix4f view,Quaternionfc camera,boolean right){
        return new Matrix4f(view).rotate(camera).translate(right?.30f:-.30f,-.30f,-.65f).scale(.35f);
    }
    /** Change only the item model transform; preserve the captured arm pose and hand FOV exactly. */
    public static org.joml.Matrix4f retargetHand(org.joml.Matrix4f projection,org.joml.Matrix4f clip,org.joml.Matrix4f source,org.joml.Matrix4f target){
        return new org.joml.Matrix4f(projection).invert().mul(clip).mul(new org.joml.Matrix4f(source).invert()).mul(target);
    }
    private static org.joml.Matrix4f itemTransform(net.minecraft.world.item.ItemStack stack,ItemDisplayContext context){
        var mc=Minecraft.getInstance();var pose=new PoseStack();
        mc.getItemRenderer().getModel(stack,mc.level,mc.player,0).getTransforms().getTransform(context).apply(context==ItemDisplayContext.FIRST_PERSON_LEFT_HAND,pose);
        return new org.joml.Matrix4f(pose.last().pose());
    }
    private WorldInteraction(){}
    public static void listen(){
        var bus=net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        bus.addListener(WorldInteraction::tick);bus.addListener(WorldInteraction::world);bus.addListener(WorldInteraction::hud);
        bus.addListener(WorldInteraction::mouse);bus.addListener(WorldInteraction::scroll);bus.addListener(WorldInteraction::screen);
        bus.addListener(WorldInteraction::camera);bus.addListener(WorldInteraction::key);
    }
    public static void start(Session session){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return;
        stop(false);if(mc.screen!=null)mc.setScreen(null);
        yaw=mc.player.getYRot();pitch=mc.player.getXRot();previousCamera=mc.options.getCameraType();
        var captured=handClips.get(handContext(session.hand()));
        if(previousCamera.isFirstPerson()&&captured!=null&&captured.level==mc.level&&renderFrame-captured.frame<=1
                &&ItemStack.isSameItemSameComponents(captured.stack,mc.player.getItemInHand(session.hand()))){
            inspectionHand=captured;
        }
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        active=session;held=false;
        mc.mouseHandler.releaseMouse();mouseX=x();mouseY=y();clearActions();
    }
    public static Session active(){return active;}
    public static void captureHand(ItemDisplayContext context,PoseStack pose,ItemStack stack){
        var mc=Minecraft.getInstance();
        if(active!=null||!context.firstPerson()||mc.player==null||mc.level==null)return;
        var hand=context==handContext(InteractionHand.MAIN_HAND)?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!ItemStack.isSameItemSameComponents(stack,mc.player.getItemInHand(hand)))return;
        var clip=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix())
                .mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.last().pose()).translate(.5f,.5f,.5f);
        if(clip.isFinite())handClips.put(context,new HandPose(clip,itemTransform(stack,context),stack.copy(),mc.level,renderFrame));
    }
    public static void stop(boolean grab){
        if(active==null)return;
        var mc=Minecraft.getInstance();active.complete();active=null;inspectionHand=null;held=false;
        if(previousCamera!=null)mc.options.setCameraType(previousCamera);previousCamera=null;
        if(grab&&mc.screen==null&&mc.player!=null&&mc.isWindowActive())mc.mouseHandler.grabMouse();
    }
    private static double x(){var mc=Minecraft.getInstance();return mc.mouseHandler.xpos()*mc.getWindow().getGuiScaledWidth()/mc.getWindow().getScreenWidth();}
    private static double y(){var mc=Minecraft.getInstance();return mc.mouseHandler.ypos()*mc.getWindow().getGuiScaledHeight()/mc.getWindow().getScreenHeight();}
    private static void clearActions(){
        var o=Minecraft.getInstance().options;
        for(var key:o.keyMappings)if(key!=o.keyUp&&key!=o.keyDown&&key!=o.keyLeft&&key!=o.keyRight&&key!=o.keyJump&&key!=o.keyShift&&key!=o.keySprint){key.setDown(false);while(key.consumeClick()){} }
    }
    private static void key(net.neoforged.neoforge.client.event.InputEvent.Key event){if(active!=null){if(event.getAction()==org.lwjgl.glfw.GLFW.GLFW_PRESS){if(Minecraft.getInstance().options.keyInventory.matches(event.getKey(),event.getScanCode()))active.onClose();else active.keyPressed(event.getKey(),event.getScanCode(),event.getModifiers());}clearActions();}}
    private static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Pre event){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null){handClips.clear();stop(false);return;}
        if(active==null)return;
        if(!mc.player.isAlive()){stop(false);return;}
        clearActions();mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if(mc.mouseHandler.isMouseGrabbed())mc.mouseHandler.releaseMouse();
        if(active.finished(System.nanoTime()))stop(true);
    }
    private static void screen(net.neoforged.neoforge.client.event.ScreenEvent.Opening event){
        if(active==null||event.getNewScreen()==null)return;
        if(event.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen||event.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen){event.setCanceled(true);active.onClose();return;}
        // Disconnects, death and server-owned screens must be able to replace this interaction.
        stop(false);
    }
    private static void mouse(net.neoforged.neoforge.client.event.InputEvent.MouseButton.Pre event){
        if(active==null)return;event.setCanceled(true);
        if(event.getAction()==org.lwjgl.glfw.GLFW.GLFW_PRESS){active.mouseClicked(x(),y(),event.getButton());if(event.getButton()==0)held=true;}
        else if(event.getAction()==org.lwjgl.glfw.GLFW.GLFW_RELEASE){active.mouseReleased(x(),y(),event.getButton());if(event.getButton()==0)held=false;}
        mouseX=x();mouseY=y();
    }
    private static void scroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event){
        if(active!=null){event.setCanceled(true);active.mouseScrolled(x(),y(),event.getScrollDeltaX(),event.getScrollDeltaY());}
    }
    private static void camera(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles event){if(active!=null){event.setYaw(yaw);event.setPitch(pitch);event.setRoll(0);}}
    private static void world(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        renderFrame++;
        handClips.values().removeIf(pose->renderFrame-pose.frame>1);
        if(active==null)return;
        double x=x(),y=y();if(held)active.mouseDragged(x,y,0,x-mouseX,y-mouseY);mouseX=x;mouseY=y;
        active.update((int)x,(int)y,System.nanoTime());active.world(event);
    }
    private static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event){if(active!=null)active.hud(event.getGuiGraphics(),(int)x(),(int)y());}
}
