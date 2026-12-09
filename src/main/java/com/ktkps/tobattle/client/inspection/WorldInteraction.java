package com.ktkps.tobattle.client.inspection;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemDisplayContext;
import com.mojang.blaze3d.vertex.PoseStack;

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
    private record HandPose(org.joml.Matrix4f clip,org.joml.Matrix4f itemTransform){}
    private static final java.util.Map<ItemDisplayContext,HandPose> handClips=new java.util.EnumMap<>(ItemDisplayContext.class);
    public static org.joml.Matrix4f handModel(org.joml.Matrix4f projection,net.minecraft.world.InteractionHand hand){
        return handModel(projection,hand,null);
    }
    public static org.joml.Matrix4f handModel(org.joml.Matrix4f projection,net.minecraft.world.InteractionHand hand,net.minecraft.world.item.ItemStack target){
        var mc=Minecraft.getInstance();boolean right=mc.player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT;
        if(hand==net.minecraft.world.InteractionHand.OFF_HAND)right=!right;
        var context=right?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.FIRST_PERSON_LEFT_HAND;var captured=handClips.get(context);
        if(captured==null)return null;
        return target==null?new org.joml.Matrix4f(projection).invert().mul(captured.clip):retargetHand(projection,captured.clip,captured.itemTransform,itemTransform(target,context));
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
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        active=session;held=false;
        mc.mouseHandler.releaseMouse();mouseX=x();mouseY=y();clearActions();
    }
    public static Session active(){return active;}
    public static boolean captureHand(ItemDisplayContext context,PoseStack pose,net.minecraft.world.item.ItemStack stack){
        if(!context.firstPerson())return false;
        handClips.put(context,new HandPose(new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix()).mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.last().pose()),itemTransform(stack,context)));
        if(active==null)return false;
        var player=Minecraft.getInstance().player;boolean right=player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT;
        if(active.hand()==net.minecraft.world.InteractionHand.OFF_HAND)right=!right;
        return context==(right?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.FIRST_PERSON_LEFT_HAND);
    }
    public static void stop(boolean grab){
        if(active==null)return;
        var mc=Minecraft.getInstance();active.complete();active=null;held=false;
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
        if(active==null)return;var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!mc.player.isAlive()){stop(false);return;}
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
    private static void world(net.neoforged.neoforge.client.event.RenderLevelStageEvent event){
        if(active==null||event.getStage()!=net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL)return;
        double x=x(),y=y();if(held)active.mouseDragged(x,y,0,x-mouseX,y-mouseY);mouseX=x;mouseY=y;
        active.update((int)x,(int)y,System.nanoTime());active.world(event);
    }
    private static void hud(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event){if(active!=null)active.hud(event.getGuiGraphics(),(int)x(),(int)y());}
}
