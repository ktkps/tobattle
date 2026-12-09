package com.ktkps.tobattle.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import java.util.Locale;
import java.util.IdentityHashMap;
import java.util.Map;

/** Scoped model pose for offscreen portraits. Never changes the entity's use/combat state. */
public final class PortraitPose implements AutoCloseable {
    private record Arms(HumanoidModel.ArmPose right,HumanoidModel.ArmPose left){}
    private static final ThreadLocal<PortraitPose> CURRENT=new ThreadLocal<>();
    private final PortraitPose previous;
    private final HumanoidModel.ArmPose pose;
    private final Map<HumanoidModel<?>,Arms> originals=new IdentityHashMap<>();
    private PortraitPose(String pose){
        previous=CURRENT.get();
        this.pose=pose.isEmpty()?null:HumanoidModel.ArmPose.valueOf(pose.toUpperCase(Locale.ROOT));
        CURRENT.set(this);
    }
    public static PortraitPose use(String pose){return new PortraitPose(pose);}
    public static void apply(HumanoidModel<?> model,HumanoidArm mainArm){
        var scope=CURRENT.get();if(scope==null||scope.pose==null)return;
        scope.originals.putIfAbsent(model,new Arms(model.rightArmPose,model.leftArmPose));
        if(mainArm==HumanoidArm.RIGHT)model.rightArmPose=scope.pose;
        else model.leftArmPose=scope.pose;
    }
    @Override public void close(){
        originals.forEach((model,arms)->{model.rightArmPose=arms.right();model.leftArmPose=arms.left();});
        if(previous==null)CURRENT.remove();else CURRENT.set(previous);
    }
}
