package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.booster.BoosterDefinition;
import com.mojang.blaze3d.platform.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import java.awt.image.BufferedImage;
import org.lwjgl.opengl.GL11;

/** One-shot subject capture for printed packaging; uses existing card portrait and item art. */
public final class BoosterSubjectArt{
    private static final int SIZE=192;
    private static final ArtSurface SURFACE=new ArtSurface(SIZE,SIZE);
    private static final java.util.Set<BoosterDefinition.Subject> FAILED=new java.util.LinkedHashSet<>();
    private BoosterSubjectArt(){}
    public static void clear(){SURFACE.clear();FAILED.clear();}
    public static BufferedImage capture(BoosterDefinition.Subject subject){
        if(subject==null)return null;
        if(FAILED.contains(subject))return null;
        try{return captureValid(subject);}
        catch(RuntimeException error){
            if(FAILED.size()<256&&FAILED.add(subject))com.mojang.logging.LogUtils.getLogger().warn("Cannot render booster mascot {}; keeping wrapper without artwork",subject.id(),error);
            return null;
        }
    }
    private static BufferedImage captureValid(BoosterDefinition.Subject subject){
        var mc=Minecraft.getInstance();var id=ResourceLocation.parse(subject.id());
        if(subject.type().equals("texture")){
            try(var stream=mc.getResourceManager().getResource(id).orElseThrow().open();var input=javax.imageio.ImageIO.createImageInputStream(stream)){
                var readers=javax.imageio.ImageIO.getImageReaders(input);
                if(!readers.hasNext())throw new IllegalArgumentException("Unsupported mascot image");
                var reader=readers.next();java.awt.image.BufferedImage image;
                try{
                    reader.setInput(input,true,true);
                    int width=reader.getWidth(0),height=reader.getHeight(0);
                    if(width<1||height<1||width>2048||height>2048||(long)width*height>2_097_152)throw new IllegalArgumentException("Mascot image too large");
                    image=reader.read(0);
                }finally{reader.dispose();}
                if(image!=null&&subject.pose().equals("head")){
                    int unit=image.getWidth()/64;
                    if(unit<1||image.getHeight()<16*unit)throw new IllegalArgumentException("Expected a Minecraft skin for head texture");
                    var face=new BufferedImage(8*unit,8*unit,BufferedImage.TYPE_INT_ARGB);var g=face.createGraphics();
                    g.drawImage(image,0,0,8*unit,8*unit,8*unit,8*unit,16*unit,16*unit,null);
                    g.drawImage(image,0,0,8*unit,8*unit,40*unit,8*unit,48*unit,16*unit,null);g.dispose();return face;
                }
                return image;
            }
            catch(java.io.IOException error){throw new java.io.UncheckedIOException(error);}
        }
        LivingEntity entity=null;ItemStack item=ItemStack.EMPTY;
        if(subject.type().equals("entity")){
            if(mc.level==null)return null;
            var type=BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            var created=type==null?null:type.create(mc.level);if(created instanceof LivingEntity living)entity=living;
            if(entity==null)throw new IllegalArgumentException("Unknown living mascot entity: "+id);
        }else{
            var type=BuiltInRegistries.ITEM.getOptional(id).orElseThrow(()->new IllegalArgumentException("Unknown mascot item: "+id));
            item=new ItemStack(type);
        }
        final var portrait=entity;final var sprite=item;
        final var composite=portrait!=null&&subject.pose().equals("floating_head")?new FloatingHeadPortrait(subject,portrait):null;
        net.minecraft.client.model.geom.ModelPart head=null,jaw=null;
        if(portrait!=null&&subject.pose().startsWith("head")){
            var root=mc.getEntityModels().bakeLayer(new net.minecraft.client.model.geom.ModelLayerLocation(id,"main"));
            if(!root.hasChild("head"))throw new IllegalArgumentException("Mascot model has no head: "+id);
            head=root.getChild("head");head.setPos(0,0,0);head.xRot=0;head.yRot=0;head.zRot=0;
            if(portrait instanceof net.minecraft.world.entity.monster.EnderMan&&root.hasChild("hat")){
                jaw=root.getChild("hat");jaw.setPos(0,0,0);jaw.xRot=jaw.yRot=jaw.zRot=0;
                if(subject.pose().equals("head_angry"))head.y=-5;
            }
        }
        final var headModel=head;final var jawModel=jaw;
        float[] bounds={Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY};
        for(var part:new net.minecraft.client.model.geom.ModelPart[]{head,jaw})if(part!=null)part.visit(new com.mojang.blaze3d.vertex.PoseStack(),(pose,path,index,cube)->{
            for(float x:new float[]{cube.minX,cube.maxX})for(float y:new float[]{cube.minY,cube.maxY})for(float z:new float[]{cube.minZ,cube.maxZ}){
                var point=new org.joml.Vector3f(x/16,y/16,z/16).mulPosition(pose.pose());
                bounds[0]=Math.min(bounds[0],point.y);bounds[1]=Math.max(bounds[1],point.y);bounds[2]=Math.min(bounds[2],point.x);bounds[3]=Math.max(bounds[3],point.x);
            }
        });
        final float headCenterY=(bounds[0]+bounds[1])/2;
        final float headScale=Float.isFinite(bounds[0])?SIZE*.84f/Math.max(bounds[1]-bounds[0],bounds[3]-bounds[2]):300;
        var graphics=new GuiGraphics(mc,mc.renderBuffers().bufferSource());
        int texture=SURFACE.render(graphics,SIZE,SIZE,g->{
            if(composite!=null)composite.render(g,SIZE);
            else if(headModel!=null){
                var textureId=mc.getEntityRenderDispatcher().getRenderer(portrait).getTextureLocation(portrait);
                Lighting.setupForEntityInInventory();
                g.pose().pushPose();
                try{
                    g.pose().translate(SIZE/2f,SIZE/2f,0);g.pose().scale(headScale,headScale,-headScale);g.pose().translate(0,-headCenterY,0);
                    headModel.render(g.pose(),g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(textureId)),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                    if(jawModel!=null)jawModel.render(g.pose(),g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(textureId)),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                    if(portrait instanceof net.minecraft.world.entity.monster.EnderMan){
                        var eyes=net.minecraft.client.renderer.RenderType.eyes(ResourceLocation.fromNamespaceAndPath("minecraft","textures/entity/enderman/enderman_eyes.png"));
                        headModel.render(g.pose(),g.bufferSource().getBuffer(eyes),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                        if(jawModel!=null)jawModel.render(g.pose(),g.bufferSource().getBuffer(eyes),15728880,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
                    }
                }finally{g.pose().popPose();Lighting.setupForFlatItems();}
            }else if(portrait!=null)CreaturePortraitRenderer.render(g,portrait,0,0,SIZE,SIZE,0);
            else FlatItemArt.render(g,sprite,SIZE/2,SIZE/2,SIZE-20,-12,true);
        });
        int binding=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try(var pixels=new NativeImage(SIZE,SIZE,false)){
            GlStateManager._bindTexture(texture);pixels.downloadTexture(0,false);
            var image=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){
                int rgba=pixels.getPixelRGBA(x,SIZE-1-y),a=rgba>>>24;
                int r=rgba&255,g=(rgba>>>8)&255,b=(rgba>>>16)&255;
                if(a>0){r=Math.min(255,r*255/a);g=Math.min(255,g*255/a);b=Math.min(255,b*255/a);}
                image.setRGB(x,y,(a<<24)|(r<<16)|(g<<8)|b);
            }
            return image;
        }finally{GlStateManager._bindTexture(binding);}
    }
}
