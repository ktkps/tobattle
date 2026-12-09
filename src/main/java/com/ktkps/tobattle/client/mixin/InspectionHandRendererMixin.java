package com.ktkps.tobattle.client.mixin;

import com.ktkps.tobattle.client.inspection.WorldInteraction;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class InspectionHandRendererMixin {
    // Gate the pass before hand-renderer replacements or RenderHandEvent listeners draw into it.
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lnet/minecraft/client/Camera;FLorg/joml/Matrix4f;)V"))
    private void tobattle$renderHands(GameRenderer renderer, Camera camera, float partial, Matrix4f matrix,
                                      Operation<Void> original) {
        if (WorldInteraction.active() == null) original.call(renderer, camera, partial, matrix);
    }
}
