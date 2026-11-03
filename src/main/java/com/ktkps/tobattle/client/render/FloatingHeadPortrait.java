package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.booster.BoosterDefinition;
import com.mojang.blaze3d.platform.Lighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** A posed print composed from existing entity meshes. Never edits live world entities. */
final class FloatingHeadPortrait {
    private final ModelPart body,head;
    private final ResourceLocation bodyTexture,headTexture;
    private final BoosterDefinition.CompositePose composition;
    FloatingHeadPortrait(BoosterDefinition.Subject subject,LivingEntity bodyEntity){
        composition=subject.composition();
        var mc=Minecraft.getInstance();var bodyId=ResourceLocation.parse(subject.id());var headId=ResourceLocation.parse(subject.secondary());
        body=mc.getEntityModels().bakeLayer(new ModelLayerLocation(bodyId,"main"));
        body.getChild("head").visible=false;
        if(body.hasChild("hat"))body.getChild("hat").visible=false;
        var left=body.getChild("left_arm");var right=body.getChild("right_arm");
        left.xRot=radians(composition.leftArmPitch());right.xRot=radians(composition.rightArmPitch());left.zRot=radians(composition.leftArmRoll());right.zRot=radians(composition.rightArmRoll());
        body.getChild("left_leg").xRot=radians(composition.leftLegPitch());body.getChild("right_leg").xRot=radians(composition.rightLegPitch());
        head=mc.getEntityModels().bakeLayer(new ModelLayerLocation(headId,"main")).getChild("head");
        head.setPos(composition.headX(),composition.headY(),composition.headZ());head.xRot=radians(composition.headPitch());head.yRot=radians(composition.headYaw());head.zRot=radians(composition.headRoll());
        bodyTexture=mc.getEntityRenderDispatcher().getRenderer(bodyEntity).getTextureLocation(bodyEntity);
        var type=BuiltInRegistries.ENTITY_TYPE.getOptional(headId).orElseThrow();
        var entity=type.create(mc.level);
        if(!(entity instanceof LivingEntity living))throw new IllegalArgumentException("Mascot head must be a living entity");
        headTexture=mc.getEntityRenderDispatcher().getRenderer(living).getTextureLocation(living);
    }
    void render(GuiGraphics g,int size){
        Lighting.setupForEntityInInventory();g.pose().pushPose();
        try{
            g.pose().translate(size*.5f,size*.5f,0);g.pose().scale(composition.scale(),composition.scale(),-composition.scale());
            g.pose().mulPose(new org.joml.Quaternionf().rotateX(radians(composition.viewPitch())).rotateY(radians(composition.viewYaw())));
            g.pose().translate(0,-composition.bodyCenterY(),0);
            body.render(g.pose(),g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(bodyTexture)),15728880,OverlayTexture.NO_OVERLAY);
            head.render(g.pose(),g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(headTexture)),15728880,OverlayTexture.NO_OVERLAY);
        }finally{g.pose().popPose();Lighting.setupForFlatItems();}
    }
    private static float radians(float degrees){return (float)Math.toRadians(degrees);}
}
