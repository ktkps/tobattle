package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.client.animation.CardStateTransition;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.client.ClientCardTexts;
import com.ktkps.tobattle.core.CardDefinition;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Quaternionf;
import java.util.List;


import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_WIDTH;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_HEIGHT;

/** Full-card art and translucent presentation; content comes exclusively from the permitted face. */
public final class BattleCardRenderer {
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/card/" + name + ".png");
    }
    private static final ResourceLocation SHADOW = texture("card_shadow"), BACK = texture("card_back");
    private BattleCardRenderer() {}
    record FaceKey(boolean back,Battle.Art art,PaperKey paper,String appearance){}
    record PaperKey(CardDefinition.Type type,boolean attack,boolean armor,boolean weapon,boolean ranged,boolean demolition,CardComposition.Layout layout,int rim,int resolution){}
    private static final java.util.Map<PaperKey,FaceImage> PAPERS=new java.util.LinkedHashMap<>(128,.75f,true);
    private record FaceImage(ArtSurface surface,int texture,int bytes){}
    private static int faceBytes,paperBytes;
    private static final java.util.Map<FaceKey,FaceImage> FACES=new java.util.LinkedHashMap<>(64,.75f,true);
    public static void clear(){
        try{CardTextRenderer.clear();CardTextLayout.clear();for(var image:FACES.values())image.surface().clear();FACES.clear();for(var image:PAPERS.values())image.surface().clear();PAPERS.clear();faceBytes=paperBytes=0;}
        finally{try{CardFoilRenderer.clear();}finally{BattleCardArt.clear();}}
    }
    public static void render(GuiGraphics g,Font font,BattleFrame.Card visual,boolean highlight,boolean selected,float layer,String participantName,boolean enemy,boolean reversed,float brightness){
        if(visual.width()<=.01f || visual.height()<=.01f)return;
        try(var state=CardRenderPass.begin(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            // Project the shadow onto the table independently of the airborne card face.
            if(visual.elevation()>0){
                try(var shadowPose=GuiRenderScope.pose(g)){
                    g.pose().translate(visual.x()+visual.elevation()*.4f,visual.y()+visual.elevation()*1.4f,layer);
                    g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(visual.angle()+(enemy?180:0))));
                    g.pose().scale(visual.width()/CARD_WIDTH,visual.height()/CARD_HEIGHT,1);
                    RenderSystem.setShaderColor(1,1,1,.65f*(1-visual.dissolve()));
                    RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),-80,-106,160,216,0,0,0,1,1);
                }
                RenderSystem.setShaderColor(1,1,1,1);
            }
            g.pose().translate(visual.x(),visual.y(),layer);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(visual.angle()+(enemy?180:0))));
            g.pose().scale(visual.width()/CARD_WIDTH,visual.height()/CARD_HEIGHT,1);g.pose().translate(-72,-100,0);
            if(highlight || selected){
                int color=selected?0xFFFFCC66:0xFF77DDC6;g.renderOutline(-3,-3,150,206,color);g.renderOutline(-4,-4,152,208,color);
            }
            if(visual.awaitingChoice())g.renderOutline(-1,-1,146,202,0xBBE6BE75);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1-visual.dissolve());
            if(visual.burn()>0)CardBurnRenderer.shadow(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),visual.id(),visual.burn());
            else if(visual.elevation()<=0)RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),-4,-3,156,212,0,0,0,1,1);
            BattleCardArt.prepare();
            RenderSystem.setShaderColor(1,1,1,1);
            boolean closedDiscard=visual.shown().zone()==Battle.Zone.DISCARD && !visual.inFlight();
            var foilLight=CardFoilRenderer.light(g);
            var transition=visual.transition();
            boolean oldFace=transition!=null&&transition.kind()==CardStateTransition.Kind.TRANSFORM&&transition.progress()<.5f;
            var shown=closedDiscard||visual.flip()<.5f?null:oldFace?visual.presentationBefore():visual.shown();
            paint(g,font,shown==null?null:shown.face(),shown==null?null:shown.visibleStats(),visual.presentationBefore(),transition,
                    visual.faceStretch(),rim(visual.shown(),enemy),foilLight,(enemy?2:0)|(reversed?4:0),visual.id(),visual.burn(),1-visual.dissolve(),brightness);
        }
    }
    /** Rendering-only viewport rejection, independent of board bounds and legal placement. */
    static boolean inViewport(org.joml.Matrix4f clip){
        boolean left=true,right=true,top=true,bottom=true;
        for(float x:new float[]{-8,152})for(float y:new float[]{-8,208}){
            var p=new org.joml.Vector4f(x,y,0,1).mul(clip);
            if(p.w<=0)return true; // Conservative for a plane intersecting the camera.
            left&=p.x < -p.w;right&=p.x > p.w;top&=p.y < -p.w;bottom&=p.y > p.w;
        }
        return !(left||right||top||bottom);
    }
    private static int rim(Battle.CardView card,boolean enemy){
        return card!=null && card.zone()==Battle.Zone.PLAY_AREA
                ?enemy?com.ktkps.tobattle.client.table.BattleUiTheme.ENEMY_COLOR:com.ktkps.tobattle.client.table.BattleUiTheme.ALLY_COLOR:0;
    }
    private static void demolitionCross(GuiGraphics g){
        try(var state=CardRenderPass.begin(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);g.pose().translate(0,0,64);
            for(int y=12;y<188;y++){
                int x=12+(y-12)*120/176;
                g.fill(x-4,y,x+5,y+1,0x88ED3333);
                g.fill(144-x-4,y,144-x+5,y+1,0x88ED3333);
            }
            g.flush();
        }
    }
    /** A permitted historical snapshot, rendered without creating another live card object. */
    public static void cardFace(GuiGraphics g, Font font, Battle.CardView card, String participantName) {
        cardFace(g,font,card,participantName,null,null,1,0,CardFoilRenderer.light(g));
    }
    public static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,java.util.UUID viewer){
        cardFace(g,font,card,participantName,viewer,CardFoilRenderer.light(g));
    }
    public static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,java.util.UUID viewer,CardFoilRenderer.Light light){
        cardFace(g,font,card,participantName,null,null,1,rim(card,!card.controller().equals(viewer)),light);
    }
    private static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,
                                 Battle.CardView previous,CardStateTransition transition,float verticalStretch,int rim,CardFoilRenderer.Light light) {
        try(var state=CardRenderPass.begin(g)){
        BattleCardArt.prepare();
        Battle.Face face = card == null ? null : card.face();
        Battle.Stats stats = card == null ? null : card.visibleStats();
        paint(g,font,face,stats,previous,transition,verticalStretch,rim,light,0,0,0,1,1);
        }
    }
    /** Empty draw is a zone decoration, not a second card identity. */
    public static void emptyDraw(GuiGraphics g,float x,float y,float width,float height,float angle){
        try(var state=CardRenderPass.begin(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.depthMask(false);RenderSystem.setShaderColor(1,1,1,.18f);
            g.pose().translate(x,y,com.ktkps.tobattle.client.table.BattleUiTheme.PILES);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(angle)));
            g.pose().scale(width/144,height/200,1);g.pose().translate(-72,-100,0);
            g.blit(BACK,0,0,0,0,144,200,144,200);
        }
    }
    public static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats) {
        face(g,font,face,stats,CardFoilRenderer.light(g));
    }
    public static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, CardFoilRenderer.Light light) {
        try(var state=CardRenderPass.begin(g)){paint(g,font,face,stats,null,null,1,0,light,0,0,0,1,1);}
    }
    /** A collection print uses the common material and destination glyph pass without fabricating battle state. */
    public static void print(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, float x, float y,
                             float width, float height, float angle, float layer, boolean faceUp, boolean shadow) {
        try(var state=CardRenderPass.begin(g);var pose=GuiRenderScope.pose(g)) {
            g.pose().translate(x,y,layer); g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(angle)));
            g.pose().scale(width/144,height/200,1); g.pose().translate(-72,-100,0);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,1);
            if(shadow) RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),-4,-3,156,212,0,0,0,1,1);
            var light=CardFoilRenderer.light(g);BattleCardArt.prepare();
            paint(g,font,faceUp?face:null,stats,null,null,1,0,light,0,0,0,1,1);
        }
    }
    /** The same composition path is used by table, hand, opening, collection and inspection. */
    private static void paint(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,Battle.CardView previous,
                              CardStateTransition transition,float stretch,int rim,CardFoilRenderer.Light light,int sideOffset,
                              long seed,float burn,float opacity,float brightness){
        if(opacity<=0||burn>=1||!inViewport(new org.joml.Matrix4f(RenderSystem.getProjectionMatrix())
                .mul(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose())))return;
        long started=System.nanoTime();
        try{
            if(burn<=0)CardStockRenderer.edge(g,opacity,brightness);
            var stockTilt=CardStockRenderer.tilt(g);
            try(var planar=GuiRenderScope.pose(g)){
                // All printing, including native-resolution glyphs and badges, belongs to one sheet.
                // Preserve its projected X/Y basis; logical draw-layer Z must not lift ink off the card.
                g.pose().last().pose().m02(0).m12(0).m20(0).m21(0).m22(1);
                paintPrint(g,font,face,stats,previous,transition,stretch,rim,light,sideOffset,seed,burn,opacity,brightness);
                long effectsStarted=System.nanoTime();
                CardStockRenderer.varnish(g,stockTilt,seed,burn,opacity,brightness);
                CardRenderMetrics.effects(System.nanoTime()-effectsStarted);
            }
        }finally{CardRenderMetrics.card(System.nanoTime()-started);}
    }
    private static void paintPrint(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,Battle.CardView previous,
                                   CardStateTransition transition,float stretch,int rim,CardFoilRenderer.Light light,int sideOffset,
                                   long seed,float burn,float opacity,float brightness){
        var copy=face==null?null:CardTextLayout.layout(font,face,stats);
        boolean collector=face!=null&&CardFoilRenderer.applies(face.art());
        long stage=System.nanoTime();
        if(collector){
            int subject=BattleCardArt.subjectTexture(g,face.art(),null,false,CardComposition.type(stats));
            CardFoilRenderer.render(g,face.art(),light,CardComposition.type(stats),subject,0,0,144,200,8,1,seed,burn,opacity,brightness);
        }
        CardRenderMetrics.art(System.nanoTime()-stage);stage=System.nanoTime();
        int texture=collector?paperTexture(g,face,stats,rim):faceTexture(g,face,stats,rim);
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
        RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShaderColor(opacity*brightness,opacity*brightness,opacity*brightness,opacity);
        if(burn>0)CardBurnRenderer.face(g,texture,seed,burn);
        else RoundedArtQuad.draw(g,texture,0,0,144,200,0,0,1,1,0);
        RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
        CardRenderMetrics.print(System.nanoTime()-stage);
        if(face==null||burn>=1||opacity<=0)return;
        float progress=transition!=null&&switch(transition.kind()){case STATS,HEAL,DAMAGE->true;default->false;}?transition.progress():1;
        var old=previous==null?null:previous.visibleStats();
        int oldCost=previous==null||previous.face()==null?face.displayCost():previous.face().displayCost();
        stage=System.nanoTime();
        try(var text=CardTextRenderer.begin(g,font,seed,burn,opacity,brightness)){
            inscriptions(g,font,text,face,stats,copy);
            numbers(g,font,text,face,stats,old,oldCost,progress,stretch,true,sideOffset);
        }
        CardRenderMetrics.text(System.nanoTime()-stage);stage=System.nanoTime();
        CardMarkers.render(g,font,face,stats,opacity*(1-burn));
        CardFoilRenderer.overlay(g,face.art(),light,seed,burn,opacity,brightness);
        CardRarityEmblem.render(g,CardComposition.rarity(face.art()),light,CardFoilRenderer.applies(face.art()),seed,CardArtAnimation.seconds(),burn,opacity,brightness);
        CardRenderMetrics.effects(System.nanoTime()-stage);
    }
    static PaperKey paperKey(Battle.Stats stats,CardComposition.Layout layout,int rim,int resolution){
        return new PaperKey(CardComposition.type(stats),stats!=null&&stats.attack()>0,stats!=null&&stats.armor()>0,
                stats!=null&&stats.weapon()!=0,stats!=null&&stats.rangedAttack(),stats!=null&&stats.demolition(),layout,rim,resolution);
    }
    /** Text, numbers, copy identity and crystal rarity are destination layers, never part of the cached material. */
    static FaceKey faceKey(Battle.Face face,Battle.Stats stats,int rim,int resolution,String appearance){
        if(face==null)return new FaceKey(true,null,paperKey(null,CardComposition.Layout.STANDARD,rim,resolution),"");
        var art=face.art();
        if(art!=null)art=new Battle.Art(art.item(),art.entity(),"common",art.seed(),art.finish(),
                com.ktkps.tobattle.core.CardFinish.fromId(art.finish()).holographic()?art.foilSeed():0,art.participant(),art.entityVisual());
        return new FaceKey(false,art,paperKey(stats,CardComposition.layout(art),rim,resolution),appearance);
    }
    private static int faceTexture(GuiGraphics g,Battle.Face face,Battle.Stats stats,int rim){
        int resolution=CardCaptureResolution.scale(g);
        var key=faceKey(face,stats,rim,resolution,face==null?"":BattleCardArt.appearance(face.art()));
        var image=FACES.get(key);if(image!=null){CardRenderMetrics.hit();return image.texture();}
        CardRenderMetrics.miss();
        int bytes=144*200*resolution*resolution*4;
        while(!FACES.isEmpty()&&(FACES.size()>=64||faceBytes+bytes>32*1024*1024)){
            var iterator=FACES.entrySet().iterator();var oldest=iterator.next();oldest.getValue().surface().clear();faceBytes-=oldest.getValue().bytes();iterator.remove();
        }
        var surface=new ArtSurface(144*resolution,200*resolution,false);
        try{int texture=surface.render(g,144,200,local->material(local,face,stats,rim));FACES.put(key,new FaceImage(surface,texture,bytes));faceBytes+=bytes;return texture;}
        catch(RuntimeException failure){surface.clear();throw failure;}
    }
    private static int paperTexture(GuiGraphics g,Battle.Face face,Battle.Stats stats,int rim){
        int resolution=CardCaptureResolution.scale(g);
        var key=paperKey(stats,CardComposition.layout(face.art()),rim,resolution);
        var cached=PAPERS.get(key);if(cached!=null){CardRenderMetrics.hit();return cached.texture();}
        CardRenderMetrics.miss();
        int bytes=144*200*resolution*resolution*4;
        while(!PAPERS.isEmpty()&&(PAPERS.size()>=128||paperBytes+bytes>24*1024*1024)){
            var oldest=PAPERS.entrySet().iterator();var entry=oldest.next();entry.getValue().surface().clear();paperBytes-=entry.getValue().bytes();oldest.remove();
        }
        var surface=new ArtSurface(144*resolution,200*resolution,false);
        try{
            int texture=surface.render(g,144,200,local->{
                CardComposition.panels(local,key.type(),stats,key.layout());
                CardRimRenderer.frame(local,key.layout());CardRimRenderer.render(local,rim);
                if(stats!=null&&stats.demolition())demolitionCross(local);local.flush();
            });
            PAPERS.put(key,new FaceImage(surface,texture,bytes));paperBytes+=bytes;return texture;
        }catch(RuntimeException failure){surface.clear();throw failure;}
    }
    public static void backThumbnail(GuiGraphics g, int x, int y, int size, float radius) {
        RoundedArtQuad.draw(g, net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),
                x, y, size, size, radius, 0, 0, 1, 1);
    }
    /** Cached materials contain no glyphs. Text is emitted only by the destination pass above. */
    private static void material(GuiGraphics g,Battle.Face face,Battle.Stats stats,int rim){
        if(face==null){RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),0,0,144,200,8,0,0,1,1);g.flush();CardRimRenderer.render(g,rim);return;}
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
        var type=CardComposition.type(stats);
        BattleCardArt.render(g,face.art(),null,type);
        g.flush();CardComposition.panels(g,type,stats,CardComposition.layout(face.art()));
        CardRimRenderer.frame(g,CardComposition.layout(face.art()));CardRimRenderer.render(g,rim);
        if(stats!=null&&stats.demolition())demolitionCross(g);g.flush();
    }
    private static void inscriptions(GuiGraphics g,Font font,CardTextRenderer.Pass text,Battle.Face face,Battle.Stats stats,CardTextLayout.Copy copy){
        var type=CardComposition.type(stats);var print=CardComposition.layout(face.art());
        String label=ClientCardTexts.type(face,type);
        CardComposition.typeDecoration(text::fill,Math.min(print.typeWidth,font.width(label)*print.typeScale),print);
        fitted(g,font,text,label,72,print.typeTextTop(),print.typeWidth,print.typeColor(),print.typeScale,false);
        cardText(g,font,text,face,copy,false);
    }
    private static void cardText(GuiGraphics g,Font font,CardTextRenderer.Pass text,Battle.Face face,CardTextLayout.Copy copy,boolean shadow){
        var title=copy.title();var print=CardComposition.layout(face.art());
        textBlock(g,font,text,title,print.titleCenter,copy.titleTop(),print.titleColor(),shadow);
        textBlock(g,font,text,copy.description(),72,copy.descriptionTop(),print.bodyColor(),shadow);
    }
    private static void textBlock(GuiGraphics g,Font font,CardTextRenderer.Pass text,CardTextLayout.Block block,float center,float y,int color,boolean shadow){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(center,y,4);g.pose().scale(block.scale(),block.scale(),1);
            for(int i=0;i<block.lines().size();i++){
                var line=block.lines().get(i);
                text.draw(line,-font.width(line)/2f,i*(font.lineHeight+1),color,shadow);
            }
        }
    }
    /** Numbers are a shared color pass above both ordinary and foil printing. */
    private static void numbers(GuiGraphics g,Font font,CardTextRenderer.Pass text,Battle.Face face,Battle.Stats stats,Battle.Stats old,int oldCost,float progress,float stretch,boolean shadow,int sideOffset){
        var printed=face.printed();
        if(CardComposition.showCost(face,stats))try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(CardComposition.COST_X,CardComposition.COST_Y,4);g.pose().scale(1,1/stretch,1);g.pose().translate(-CardComposition.COST_X,-CardComposition.COST_Y,0);
            int costWidth=24;
            float scale=Math.min(2f,costWidth/(float)Math.max(1,Math.max(font.width(Integer.toString(oldCost)),font.width(Integer.toString(face.displayCost())))));
            changingNumber(g,font,text,oldCost,face.displayCost(),CardComposition.COST_X,CardComposition.COST_Y,costWidth,scale,progress,
                    CardNumberVisual.color(oldCost,printed.cost(),true),CardNumberVisual.color(face.displayCost(),printed.cost(),true),true,false);
        }
        for(var badge:CardComposition.resources(stats)){
            int before,after,beforeColor,afterColor;
            switch(badge.stat()){
                case ATTACK->{
                    before=old==null?stats.attack():old.attack();after=stats.attack();
                    beforeColor=CardNumberVisual.color(before,printed.attack(),false);afterColor=CardNumberVisual.color(after,printed.attack(),false);
                }
                case ARMOR->{before=old==null?stats.armor():old.armor();after=stats.armor();beforeColor=afterColor=0xFFE1E8EE;}
                case HEALTH->{
                    before=old==null?stats.health():old.health();after=stats.health();
                    beforeColor=CardNumberVisual.healthColor(before,old==null?stats.maximumHealth():old.maximumHealth(),printed.health());
                    afterColor=CardNumberVisual.healthColor(after,stats.maximumHealth(),printed.health());
                }
                case DURABILITY->{
                    boolean building=stats.type()==CardDefinition.Type.STRUCTURE;
                    after=building?stats.health():stats.durability();before=old==null?after:building?old.health():old.durability();
                    int maximum=building?stats.maximumHealth():stats.maximumDurability(),reference=building?printed.health():printed.durability();
                    int oldMaximum=old==null?maximum:building?old.maximumHealth():old.maximumDurability();
                    beforeColor=CardNumberVisual.healthColor(before,oldMaximum,reference);afterColor=CardNumberVisual.healthColor(after,maximum,reference);
                }
                default->throw new IllegalStateException("Unknown displayed statistic");
            }
            boolean topAligned=badge.stat()==CardComposition.Stat.ARMOR;
            float y=topAligned?CardComposition.ARMOR_TOP+2:badge.y();
            changingNumber(g,font,text,before,after,badge.x(),y,badge.numberWidth(),badge.scale(),progress,beforeColor,afterColor,shadow,topAligned);
        }
    }

    private static void changingNumber(GuiGraphics g,Font font,CardTextRenderer.Pass text,int before,int after,float center,float y,int width,float scale,float progress,int beforeColor,int afterColor,boolean shadow,boolean topAligned){
        var frame=CardNumberVisual.frame(before,after,progress);
        float actual=Math.min(scale*frame.scale(),width/(float)Math.max(1,font.width(Integer.toString(frame.value()))));
        float top=topAligned?y:CardComposition.numberTop(y,actual);
        fitted(g,font,text,Integer.toString(frame.value()),center,top,width,frame.after()?afterColor:beforeColor,actual,shadow);
    }
    private static void fitted(GuiGraphics g, Font font, CardTextRenderer.Pass text, String value, float center, float y, int width, int color, float maximum, boolean shadow) {
        float scale = Math.min(maximum, width / (float)Math.max(1, font.width(value)));
        try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(center, y, 5); g.pose().scale(scale, scale, 1);
        g.pose().translate(-(font.width(value)-(shadow?0:1))/2f,0,0);
        text.draw(value,0,0,color,shadow); }
    }
}
