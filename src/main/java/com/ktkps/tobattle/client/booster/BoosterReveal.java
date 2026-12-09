package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.client.cards.CardFanScene;

import com.ktkps.tobattle.booster.BoosterOpening;
import net.minecraft.client.Minecraft;


import net.minecraft.client.resources.sounds.SimpleSoundInstance;

import net.minecraft.sounds.SoundEvents;
import org.joml.Quaternionf;

/** Rendering and audio for the receipt's persistent spring bodies. No second layout or flip state. */
public final class BoosterReveal {
    private final CardFanScene scene;
    private final boolean inspection;
    private org.joml.Matrix4f lastPile,closingFrom;
    private boolean closingAsPile;
    private final BoosterOpening.Receipt receipt;
    public BoosterReveal(BoosterOpening.Receipt receipt,long now){this(receipt,now,false);}
    public BoosterReveal(BoosterOpening.Receipt receipt,long now,boolean inspection){this.inspection=inspection;this.receipt=receipt;scene=createScene(receipt,now);}
    public static CardFanScene createScene(BoosterOpening.Receipt receipt,long now){return new CardFanScene(receipt.cards().stream().map(c->new CardFanScene.Print(c.copy().id(),c.face(),c.stats())).toList(),receipt.deck(),now);}
    CardFanScene scene(){return scene;}
    public float align(long now){return ease((float)(scene.seconds(now)/.14));}
    public float stripFlight(long now){return ease((float)(scene.seconds(now)/.28));}
    public float wrapperDrop(long now){return ease((float)(scene.seconds(now)/.30));}
    public boolean wrapperVisible(long now){return scene.seconds(now)<.30;}
    private static float ease(float value){float t=Math.clamp(value,0,1);return t*t*(3-2*t);}
    public boolean ready(long now){return scene.ready(now);}
    public boolean deck(){return receipt.deck();}
    public void update(int width,int height,int mx,int my,long now){
        scene.update(width,height,mx,my,now);
        for(var event:scene.takeEvents())switch(event.kind()){
            case OPEN -> {if(inspection)sound(SoundEvents.BOOK_PAGE_TURN,1,.3f);else{sound(SoundEvents.WOOL_BREAK,.85f,.65f);sound(SoundEvents.ARMOR_EQUIP_LEATHER.value(),.8f,.4f);}}
            case DEAL -> sound(SoundEvents.BOOK_PAGE_TURN,.92f+(event.index()%8)*.035f,.34f);
            case BROWSE -> sound(SoundEvents.BOOK_PAGE_TURN,1.05f,.28f);
            case HOVER -> sound(SoundEvents.ARMOR_EQUIP_LEATHER.value(),1.35f,.13f);
            case TURN_START -> {sound(SoundEvents.BOOK_PAGE_TURN,1.18f,.48f);sound(SoundEvents.UI_BUTTON_CLICK.value(),1.25f,.16f);}
            case TURN -> {
                var card=scene.cards().get(event.index());
                int rarity=rarity(card.face().art().frame());
                switch(rarity){
                    case 1 -> {sound(SoundEvents.EXPERIENCE_ORB_PICKUP,1.2f,.55f);sound(SoundEvents.AMETHYST_BLOCK_CHIME,1.5f,.42f);}
                    case 2 -> {sound(SoundEvents.PLAYER_LEVELUP,1.12f,.65f);delayed(SoundEvents.AMETHYST_BLOCK_CHIME,1.25f,.55f,3);}
                    case 3 -> {sound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,1.2f,.65f);sound(SoundEvents.TOTEM_USE,1.35f,.30f);delayed(SoundEvents.AMETHYST_BLOCK_CHIME,.9f,.65f,4);}
                    default -> sound(SoundEvents.ITEM_PICKUP,1.1f,.25f);
                }
            }
        }
    }
    public static org.joml.Matrix4f cardModel(org.joml.Matrix4f root,CardFanScene.Card card,float unit,int width,int height,float depth){
        var p=card.pose();float size=p.width()*unit/.60f;
        return new org.joml.Matrix4f(root).translate((p.x()-width*.5f)*unit,(height*.5f-p.y())*unit,depth)
            .rotate(new Quaternionf().rotateZ((float)Math.toRadians(-p.angle())).rotateX((float)Math.toRadians(-p.tiltX())).rotateY((float)Math.toRadians(p.tiltY())))
            .scale(size*p.printWidth()/p.width(),size,size);
    }
    public float frontDepth(float unit,int width,int height,java.util.UUID excluded){
        float front=0;
        for(var card:scene.drawable())if(card.dealt()&&!card.id().equals(excluded)){
            var model=cardModel(new org.joml.Matrix4f(),card,unit,width,height,scene.depth(card));
            for(int i=0;i<8;i++){
                var corner=new org.joml.Vector3f((i&1)==0?-.30f:.30f,(i&2)==0?-.60f*100/144:.60f*100/144,(i&4)==0?-.002f:.002f);
                front=Math.max(front,model.transformPosition(corner).z);
            }
        }
        return front;
    }
    public void world(com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,float unit,int width,int height,java.util.function.ToIntFunction<org.joml.Vector3f> lightAt,long now,java.util.UUID inspected,org.joml.Matrix4f held,org.joml.Quaternionf camera){
        if(held!=null&&closingAsPile){
            renderPile(pose,buffers,BoosterWorldView.blend(closingFrom==null?held:closingFrom,held,ease(scene.collectionAge(now)/.38f)),lightAt,camera);return;
        }
        if(held!=null&&inspection&&!scene.collecting()&&scene.seconds(now)<.23){
            var first=scene.cards().getFirst();var target=cardModel(pose.last().pose(),first,unit,width,height,scene.depth(first));
            renderPile(pose,buffers,BoosterWorldView.blend(held,target,ease((float)(scene.seconds(now)/.23))),lightAt,camera);return;
        }
        if(held!=null&&scene.collecting()&&scene.collectionAge(now)>=.32f){
            var model=collectionModel(pose.last().pose(),held,unit,height,scene.cards().size(),scene.collectionAge(now));
            renderPile(pose,buffers,model,lightAt,camera);return;
        }
        if(!scene.collecting())for(var card:scene.visible())if(card.dealt()&&scene.faceUp(card,now))BoosterRevealAccent.world(pose,BoosterRevealAccent.geometry(card.pose(),card.face().art().frame(),scene.revealAge(card,now),card.id().getLeastSignificantBits()),unit,width,height);
        for(var card:scene.drawable())if(card.dealt()&&!card.id().equals(inspected)){
            var p=card.pose();pose.pushPose();
            try{
                float x=(p.x()-width*.5f)*unit,y=(height*.5f-p.y())*unit,z=scene.depth(card);
                int light=lightAt.applyAsInt(new org.joml.Vector3f(x,y,z));
                pose.mulPose(cardModel(new org.joml.Matrix4f(),card,unit,width,height,z));pose.translate(-.5,-.5,-.5);
                com.ktkps.tobattle.client.render.CollectionItemRenderer.renderCard(scene.faceUp(card,now)?card.face():null,card.stats(),"",1,pose,buffers,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            }finally{pose.popPose();}
        }
        buffers.endBatch();
    }
    /** Gather in place, then return the complete physical stack to the captured first-person pose. */
    public static org.joml.Matrix4f collectionModel(org.joml.Matrix4f root,org.joml.Matrix4f held,float unit,int height,int count,float age){
        float size=Math.min(120,height*.21f)*unit/.60f;
        float depth=com.ktkps.tobattle.client.render.CardStockGeometry.stackDepth(count);
        var gathered=new org.joml.Matrix4f(root).translate(0,0,.06f-depth*size*.5f).scale(size);
        return BoosterWorldView.blend(gathered,held,ease((age-.32f)/.38f));
    }
    private void renderPile(com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,org.joml.Matrix4f model,java.util.function.ToIntFunction<org.joml.Vector3f> lightAt,org.joml.Quaternionf camera){
        lastPile=new org.joml.Matrix4f(model);
        var local=new org.joml.Matrix4f(pose.last().pose()).invert().transformPosition(model.getTranslation(new org.joml.Vector3f()));int light=lightAt.applyAsInt(local);
        var top=receipt.cards().getLast();String name=receipt.delivered().isEmpty()?"":receipt.delivered().getFirst().name();
        pose.pushPose();try{
            pose.setIdentity();pose.mulPose(model);pose.last().normal().set(BoosterWorldView.worldNormal(camera,pose.last().normal()));pose.translate(-.5,-.5,-.5);
            com.ktkps.tobattle.client.render.CollectionItemRenderer.renderCard(top.face(),top.stats(),name,receipt.cards().size(),pose,buffers,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
        }finally{pose.popPose();}buffers.endBatch();
    }
    public CardFanScene.Click click(double x,double y,long now){return scene.click(x,y,now);}
    public boolean browse(int direction,long now){return scene.browse(direction,now);}
    public void collect(long now){if(scene.collecting())return;closingAsPile=inspection&&scene.cards().stream().noneMatch(CardFanScene.Card::dealt);if(closingAsPile&&lastPile!=null)closingFrom=new org.joml.Matrix4f(lastPile);scene.collect(now);}
    public boolean collected(long now){return closingAsPile?scene.collecting()&&scene.collectionAge(now)>=.38f:scene.collected(now);}
    public void updateCollection(int width,int height,long now){scene.update(width,height,-10000,-10000,now);scene.takeEvents();}
    public static int rarity(String name){return BoosterRevealAccent.rank(name);}
    public static int rarityColor(String name){return BoosterRevealAccent.color(name);}
    private static void delayed(net.minecraft.sounds.SoundEvent event,float pitch,float volume,int ticks){Minecraft.getInstance().getSoundManager().playDelayed(SimpleSoundInstance.forUI(event,pitch,volume),ticks);}
    public static void sound(net.minecraft.sounds.SoundEvent event,float pitch,float volume){Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event,pitch,volume));}
}
