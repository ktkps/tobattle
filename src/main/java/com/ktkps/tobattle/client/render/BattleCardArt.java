package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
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
    private static final Map<Long, ResourceLocation> BACKGROUNDS = new LinkedHashMap<>();
    private static final ArtSurface SUBJECT = new ArtSurface(432,600,false);
    private static final Map<String, LivingEntity> ENTITIES = new LinkedHashMap<>();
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
    public static void render(GuiGraphics graphics, Battle.Art art, LivingEntity participant,CardDefinition.Type type) {
        prepare();
        if(LiveCardArtRenderer.applies(art))LiveCardArtRenderer.background(graphics,art,0,0,144,200,8,1);
        else{
            var background=background(art==null?0:art.seed());
            RoundedArtQuad.draw(graphics,Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                    0,0,144,200,8,0,0,1,1);
        }
        CardComposition.backdrop(graphics,type);
        if(art!=null)subject(graphics, art, participant, 0, 0, 144, 200, 8,type);
    }
    /** The same subject draw, captured once with its actual transparency for the foil material. */
    public static int subjectTexture(GuiGraphics graphics,Battle.Art art,LivingEntity participant,boolean square,CardDefinition.Type type){
        prepare();
        return SUBJECT.render(graphics,144,200,local->{
            if(art!=null)subject(local,art,participant,0,0,144,square?144:200,8,type);
        });
    }
    /** History keeps a square crop around the upper artwork and a separately fitted subject. */
    public static void thumbnail(GuiGraphics graphics, Battle.Art art, LivingEntity participant, int x, int y, int size, float radius,CardDefinition.Type type) {
        if (art == null || size<=0) return;
        prepare();
        if(CardFoilRenderer.applies(art)){
            var light=CardFoilRenderer.light(graphics,x,y,size,size);
            int subject=subjectTexture(graphics,art,participant,true,type);
            CardFoilRenderer.render(graphics,art,light,subject,-1,x,y,size,size,radius,144f/200);
        }else{
            if(LiveCardArtRenderer.applies(art))LiveCardArtRenderer.background(graphics,art,x,y,size,size,radius,144f/200);
            else{
                var background=background(art.seed());
                RoundedArtQuad.draw(graphics,Minecraft.getInstance().getTextureManager().getTexture(background).getId(),
                        x,y,size,size,radius,0,0,1,144f/200);
            }
            subject(graphics,art,participant,x,y,size,size,radius,type);
        }
    }
    private static ResourceLocation background(long seed) {
        Minecraft mc = Minecraft.getInstance();
        prepare();
        ResourceLocation background = BACKGROUNDS.get(seed);
        if (background == null) {
            if (BACKGROUNDS.size() >= 256) {
                var entry = BACKGROUNDS.entrySet().iterator().next();
                mc.getTextureManager().release(entry.getValue()); BACKGROUNDS.remove(entry.getKey());
            }
            background = ResourceLocation.fromNamespaceAndPath("tobattle", "generated/card_" + Long.toUnsignedString(seed));
            mc.getTextureManager().register(background, new DynamicTexture(CardBgGenerator.generate(Long.toString(seed))));
            BACKGROUNDS.put(seed, background);
        }
        return background;
    }
    private static void subject(GuiGraphics graphics, Battle.Art art, LivingEntity participant,
                                int x, int y, int w, int h, float radius,CardDefinition.Type type) {
        if(participant==null && art.participant()!=null)participant=participant(art.participant());
        var mc = Minecraft.getInstance();
        boolean portrait = h > w;
        int modelX=portrait?x+7:x,modelY=portrait?y+24:y;
        int modelW=portrait?w-14:w,modelH=portrait?(type==CardDefinition.Type.HERO?104:92):h;
        float liveTime=LiveCardArtRenderer.applies(art)
                ?(float)(LiveCardArtRenderer.seconds()+(art.seed()&0xFFFFL)/65536.0*20.0):Float.NaN;
        if (participant != null) { CreaturePortraitRenderer.render(graphics, participant, modelX, modelY, modelW, modelH,
                portrait?0:radius,.5f,liveTime,type==CardDefinition.Type.HERO); return; }
        if (!art.entity().isEmpty() && mc.level != null) {
            if (!ENTITIES.containsKey(art.entity()) && ENTITIES.size() < 128) {
                var entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(art.entity())).orElse(null);
                var entity = entityType == null ? null : entityType.create(mc.level);
                ENTITIES.put(art.entity(), entity instanceof LivingEntity living ? living : null);
            }
            var entity = ENTITIES.get(art.entity());
            if (entity != null) { CreaturePortraitRenderer.render(graphics, entity, modelX, modelY, modelW, modelH,
                    portrait?0:radius,.5f,liveTime,type==CardDefinition.Type.HERO); return; }
        }
        if (art.item().isEmpty() && art.entity().isEmpty()) return;
        var item = art.item().isEmpty() ? Items.PAPER : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(art.item())).orElse(Items.PAPER);
        float size=(portrait?switch(type){case BUILDING -> 88;case WEAPON -> 100;case SPELL -> 84;default -> 90;}:104)*w/144f;
        float rotation=type==CardDefinition.Type.BUILDING?0:type==CardDefinition.Type.WEAPON?-12:
                CardBgGenerator.getItemRotation(Long.toString(art.seed()),true)*.5f;
        ItemPortraitRenderer.render(graphics,new ItemStack(item),x,y,w,h,size,portrait?.35f:.5f,rotation,radius);
    }
    public static void clear() {
        var manager = Minecraft.getInstance().getTextureManager();
        RuntimeException failure=null;
        for(var texture:BACKGROUNDS.values())try{manager.release(texture);}catch(RuntimeException current){
            if(failure==null)failure=current;else failure.addSuppressed(current);
        }
        BACKGROUNDS.clear();ENTITIES.clear();PARTICIPANTS.clear();level=null;LiveCardArtRenderer.clear();
        try{SUBJECT.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        try{CreaturePortraitRenderer.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        try{ItemPortraitRenderer.clear();}catch(RuntimeException current){if(failure==null)failure=current;else failure.addSuppressed(current);}
        if(failure!=null)throw failure;
    }
}
