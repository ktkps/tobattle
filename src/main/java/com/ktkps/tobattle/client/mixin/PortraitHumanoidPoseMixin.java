package com.ktkps.tobattle.client.mixin;

import com.ktkps.tobattle.client.render.PortraitPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the explicit portrait pose after native model preparation, before native arm animation. */
@Mixin(HumanoidModel.class)
public abstract class PortraitHumanoidPoseMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"),remap=false)
    private void tobattle$portraitPose(LivingEntity entity,float swing,float amount,float age,float yaw,float pitch,CallbackInfo callback){
        PortraitPose.apply((HumanoidModel<?>)(Object)this,entity.getMainArm());
    }
}
