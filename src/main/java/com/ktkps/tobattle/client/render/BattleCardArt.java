package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Owns disposable visual assets. Only the server's allowlisted face selects an item or entity. */
public final class BattleCardArt {
    private static final com.mojang.authlib.GameProfile AUTHORED_PLAYER = new com.mojang.authlib.GameProfile(new UUID(0,0),"Steve");
    static final PlayerSkin AUTHORED_PLAYER_SKIN = new PlayerSkin(
            ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png"),
            null,null,null,PlayerSkin.Model.WIDE,false);
    private record BackgroundKey(CardDefinition.Type type,int variant){}
    private static final Map<BackgroundKey, ResourceLocation> BACKGROUNDS = new LinkedHashMap<>();
    private static final ArtSurface SUBJECT = new ArtSurface(432,600,false);
    record SubjectKey(String item,String entity,Battle.EntityVisual visual,UUID participant,float itemRotation,CardDefinition.Type type,boolean square,String appearance,CardArtStage stage,int motionSlot,int resolution){}
    private record EntityKey(String entity,Battle.EntityVisual visual){}
    private static final class SubjectImage {
        final ArtSurface surface;
        final PortraitRefreshBudget.Ticket ticket=new PortraitRefreshBudget.Ticket();
        final int bytes;
        SubjectImage(int resolution){surface=new ArtSurface(144*resolution,200*resolution,false);bytes=144*200*resolution*resolution*4;}
        int texture;
        long stamp=Long.MIN_VALUE;
    }
    private static final Map<SubjectKey,SubjectImage> SUBJECTS=new LinkedHashMap<>(64,.75f,true);
    private static final PortraitRefreshBudget BUDGET=new PortraitRefreshBudget();
    private static int subjectBytes;
    public static void beginFrame(){BUDGET.beginFrame();}
    private static final Map<EntityKey, LivingEntity> ENTITIES = new LinkedHashMap<>();
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private static final Map<UUID, LivingEntity> PARTICIPANTS = new LinkedHashMap<>();
    private BattleCardArt() {}
    public static void prepare() {var current=Minecraft.getInstance().level;if(level!=current){clear();level=current;}}
    public static LivingEntity participant(UUID id) {
        prepare();
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (var entity : mc.level.entitiesForRendering()) if (entity.getUUID().equals(id) && entity instanceof LivingEntity living) return living;
        var info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
        if (info == null) return null;
        if(!PARTICIPANTS.containsKey(id) && PARTICIPANTS.size()>=64)PARTICIPANTS.remove(PARTICIPANTS.keySet().iterator().next());
        return PARTICIPANTS.computeIfAbsent(id, ignored -> new net.minecraft.client.player.RemotePlayer(mc.level, info.getProfile()));
    }
    static String appearance(Battle.Art art){
        if(art==null||art.participant()==null)return "";
        var entity=participant(art.participant());if(entity==null)return "";
        var token=new StringBuilder(entity instanceof net.minecraft.client.player.AbstractClientPlayer player?player.getSkin().texture().toString():entity.getType().toString());
        for(var stack:entity.getArmorSlots())token.append('/').append(stack.getItem()).append(':').append(stack.getComponents().hashCode());
        token.append('/').append(entity.getMainHandItem().getItem()).append('/').append(entity.getOffhandItem().getItem());return token.toString();
    }
    public static void render(GuiGraphics graphics, Battle.Art art,CardDefinition.Type type) {
        prepare();
        var background=background(type,art==null?0:art.seed());
        RoundedArtQuad.draw(graphics,Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                0,0,144,200,8,0,0,1,1);
        CardComposition.backdrop(graphics,type);
        if(art!=null){
            int texture=subjectTexture(graphics,art,false,type);
            try(var state=GuiRenderScope.state(graphics)){
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RoundedArtQuad.draw(graphics,texture,0,0,144,200,8,0,1,1,0);
            }
        }
    }
    /** One premultiplied subject cache: static items, or phase-staggered 20 Hz native portraits. */
    static SubjectKey subjectKey(Battle.Art art,CardDefinition.Type type,boolean square,String appearance,int resolution){
        return new SubjectKey(art.item(),art.entity(),art.entityVisual(),art.participant(),CardArtStage.itemRotation(art,type,square),type,square,
                appearance,CardArtStage.select(art,type),CardArtAnimation.hasPortrait(art)?CardArtAnimation.phaseSlot(art):-1,resolution);
    }
    public static int subjectTexture(GuiGraphics graphics,Battle.Art art,boolean square,CardDefinition.Type type){
        prepare();
        if(art==null)return SUBJECT.render(graphics,144,200,local->{});
        boolean animated=CardArtAnimation.hasPortrait(art);
        var frame=animated?CardArtAnimation.frame(art,CardArtAnimation.PORTRAIT_FPS):null;
        var key=subjectKey(art,type,square,appearance(art),CardCaptureResolution.scale(graphics));
        var image=SUBJECTS.get(key);
        if(image!=null){
            if(!animated)return image.texture;
            boolean due=image.stamp!=frame.stamp();
            if(!BUDGET.request(image.ticket,due,false)){if(due)CardRenderMetrics.deferred();return image.texture;}
        }
        boolean created=image==null;
        if(created){
            int required=144*200*key.resolution()*key.resolution()*4;
            while(!SUBJECTS.isEmpty()&&(SUBJECTS.size()>=128||subjectBytes+required>48*1024*1024)){
                var iterator=SUBJECTS.entrySet().iterator();var first=iterator.next();var evicted=first.getValue();
                evicted.surface.clear();subjectBytes-=evicted.bytes;BUDGET.forget(evicted.ticket);iterator.remove();
            }
            image=new SubjectImage(key.resolution());if(animated)BUDGET.request(image.ticket,true,true);
        }
        double motionTime=animated?frame.seconds():Double.NaN;
        long started=System.nanoTime();
        try{
            image.texture=image.surface.render(graphics,144,200,
                    local->{try(var pose=PortraitPose.use(art.entityVisual().armPose())){
                        subject(local,art,0,0,144,square?144:200,8,type,motionTime);
                    }});
            if(animated)image.stamp=frame.stamp();
            if(created){SUBJECTS.put(key,image);subjectBytes+=image.bytes;}
            return image.texture;
        }catch(RuntimeException failure){if(created){image.surface.clear();BUDGET.forget(image.ticket);}throw failure;}
        finally{if(animated)BUDGET.complete(System.nanoTime()-started);}
    }

    /** History keeps a square crop around the upper artwork and a separately fitted subject. */
    public static void thumbnail(GuiGraphics graphics, Battle.Art art, int x, int y, int size, float radius,CardDefinition.Type type) {
        if (art == null || size<=0) return;
        prepare();
        if(CardFoilRenderer.applies(art)){
            var light=CardFoilRenderer.light(graphics,x,y,size,size);
            int subject=subjectTexture(graphics,art,true,type);
            CardFoilRenderer.render(graphics,art,light,type,subject,x,y,size,size,radius,144f/200,0,0,1,1);
            CardFoilRenderer.thumbnailOverlay(graphics,art,light,x,y,size,radius);
        }else{
            var background=background(type,art.seed());
            RoundedArtQuad.draw(graphics,Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                    x,y,size,size,radius,0,0,1,144f/200);
            int texture=subjectTexture(graphics,art,true,type);
            try(var state=GuiRenderScope.state(graphics)){
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                com.mojang.blaze3d.systems.RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RoundedArtQuad.draw(graphics,texture,x,y,size,size,radius,0,1,1,1-144f/200);
            }
        }
    }

    static ResourceLocation background(CardDefinition.Type type,long seed) {
        Minecraft mc = Minecraft.getInstance();
        prepare();
        var key=new BackgroundKey(type,(int)Math.floorMod(seed,(long)CardBgGenerator.PALETTES.length));
        ResourceLocation background = BACKGROUNDS.get(key);
        if (background == null) {
            if (BACKGROUNDS.size() >= 256) {
                var entry = BACKGROUNDS.entrySet().iterator().next();
                mc.getTextureManager().release(entry.getValue()); BACKGROUNDS.remove(entry.getKey());
            }
            background = ResourceLocation.fromNamespaceAndPath("tobattle", "generated/card_type_" + type.name().toLowerCase(java.util.Locale.ROOT) + "_" + key.variant());
            mc.getTextureManager().register(background, new DynamicTexture(CardBgGenerator.generate(type,key.variant())));
            BACKGROUNDS.put(key, background);
        }
        return background;
    }
    private static void subject(GuiGraphics graphics, Battle.Art art,
                                int x, int y, int w, int h, float radius,CardDefinition.Type type,double motionTime) {
        var participant=art.participant()==null?null:participant(art.participant());
        var mc = Minecraft.getInstance();
        boolean portrait = h > w;
        var stage=CardArtStage.select(art,type);
        var portraitStage=stage.portrait(!portrait);
        var placement=stage.item(!portrait);
        // Each finish owns its art rectangle; collectible subjects clear the upper title.
        var model=CardComposition.modelArea(x,y,w,h,CardComposition.layout(art));
        int modelX=model.x(),modelY=model.y(),modelW=model.width(),modelH=model.height();
        if (participant != null) { CreaturePortraitRenderer.render(graphics, participant, modelX, modelY, modelW, modelH,
                portrait?0:radius,.5f,225,portraitStage,Double.isFinite(motionTime)?CardArtAnimation.pose(art,motionTime,participant.getBbWidth(),participant.getBbHeight()):null); return; }
        if (!art.entity().isEmpty() && mc.level != null) {
            var entityKey=new EntityKey(art.entity(),art.entityVisual());
            if (!ENTITIES.containsKey(entityKey) && ENTITIES.size() < 128) {
                var entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(art.entity())).orElse(null);
                // An authored player model has a fixed skin. Only an explicit participant uses a live skin.
                var entity = entityType == net.minecraft.world.entity.EntityType.PLAYER
                        ? new RemotePlayer(mc.level,AUTHORED_PLAYER){
                            @Override public PlayerSkin getSkin(){return AUTHORED_PLAYER_SKIN;}
                        }
                        : entityType == null ? null : entityType.create(mc.level);
                if(entity instanceof LivingEntity living) {
                    var visual=art.entityVisual();
                    if(living instanceof net.minecraft.world.entity.npc.Villager villager && !visual.profession().isEmpty()) {
                        var profession=BuiltInRegistries.VILLAGER_PROFESSION.getOptional(ResourceLocation.parse(visual.profession())).orElse(null);
                        if(profession!=null)villager.setVillagerData(villager.getVillagerData().setProfession(profession));
                    }
                    visual.equipment().forEach((slot,id)->living.setItemSlot(net.minecraft.world.entity.EquipmentSlot.byName(slot),new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(Items.AIR))));
                    if(visual.saddled() && living instanceof net.minecraft.world.entity.Saddleable saddleable)
                        saddleable.equipSaddle(new ItemStack(Items.SADDLE),null);
                    if(!visual.pose().isEmpty())living.setPose(net.minecraft.world.entity.Pose.valueOf(visual.pose().toUpperCase(java.util.Locale.ROOT)));
                    ENTITIES.put(entityKey,living);
                } else ENTITIES.put(entityKey,null);
            }
            var entity = ENTITIES.get(entityKey);
            if (entity != null) {
                int artworkBottom=y+CardComposition.layout(art).titleTop-2;
                var framing=portrait ? new CardArtStage.CreatureFraming(y+h*placement.anchorY()-modelY,
                        Math.min(modelH,artworkBottom-modelY),placement.size()*w/144f) : null;
                CreaturePortraitRenderer.render(graphics,entity,modelX,modelY,modelW,modelH,portrait?0:radius,.5f,
                        art.entityVisual().yaw(),portraitStage,Double.isFinite(motionTime)
                                ? CardArtAnimation.pose(art,motionTime,entity.getBbWidth(),entity.getBbHeight()) : null,framing);
                return;
            }
        }
        if (art.item().isEmpty() && art.entity().isEmpty()) return;
        var item = art.item().isEmpty() ? Items.PAPER : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(art.item())).orElse(Items.PAPER);
        float rotation=CardArtStage.itemRotation(art,type,!portrait);
        ItemPortraitRenderer.render(graphics,new ItemStack(item),x,y,w,h,placement.size()*w/144f,
                placement.anchorX(),placement.anchorY(),rotation,placement.yaw(),placement.lights(),radius);
    }
    public static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        RuntimeException failure=null;
        for(var texture:BACKGROUNDS.values())try{manager.release(texture);}catch(RuntimeException current){
            if(failure==null)failure=current;else failure.addSuppressed(current);
        }
        BACKGROUNDS.clear();ENTITIES.clear();PARTICIPANTS.clear();level=null;
        for(var image:SUBJECTS.values())try{image.surface.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        SUBJECTS.clear();subjectBytes=0;BUDGET.clear();
        try{SUBJECT.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        try{CreaturePortraitRenderer.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        try{ItemPortraitRenderer.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        if(failure!=null)throw failure;
    }
}
