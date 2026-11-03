package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.ktkps.tobattle.client.animation.CardStateTransition;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Quaternionf;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_WIDTH;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_HEIGHT;

/** Full-card art and translucent presentation; content comes exclusively from the permitted face. */
public final class BattleCardRenderer {
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/card/" + name + ".png");
    }
    private static final ResourceLocation SHADOW = texture("card_shadow"), BACK = texture("card_back"), OVERLAY = texture("card_overlay"),
            FOIL_OVERLAY = texture("card_overlay_foil");
    private BattleCardRenderer() {}
    private static final ArtSurface FACE_SURFACE=new ArtSurface(CARD_WIDTH*3,CARD_HEIGHT*3);
    private static final Pattern STACK_VALUE=Pattern.compile("\\{([+-]?\\d+)\\}");
    private record PrintKey(Font font,Battle.Face face,Battle.Stats stats,float stretch) {}
    private record PrintMask(ArtSurface surface,int texture) {}
    private static final java.util.Map<PrintKey,PrintMask> PRINTS=new java.util.LinkedHashMap<>(16,.75f,true);
    public static void clear(){
        try{FACE_SURFACE.clear();}finally{
            try{
                RuntimeException failure=null;
                for(var mask:PRINTS.values())try{mask.surface().clear();}catch(RuntimeException current){
                    if(failure==null)failure=current;else failure.addSuppressed(current);
                }
                PRINTS.clear();
                if(failure!=null)throw failure;
            }finally{try{CardFoilRenderer.clear();}finally{BattleCardArt.clear();}}
        }
    }
    public static void render(GuiGraphics g,Font font,BattleFrame.Card visual,boolean highlight,boolean selected,float layer,String participantName,boolean reverseFace,float brightness){
        if(visual.width()<=.01f || visual.height()<=.01f)return;
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
            g.pose().translate(visual.x(),visual.y(),layer);
            g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(visual.angle()+(reverseFace?180:0))));
            g.pose().scale(visual.width()/CARD_WIDTH,visual.height()/CARD_HEIGHT,1);g.pose().translate(-72,-100,0);
            if(highlight || selected){
                int color=selected?0xFFFFCC66:0xFF77DDC6;g.renderOutline(-3,-3,150,206,color);g.renderOutline(-4,-4,152,208,color);
            }
            if(visual.awaitingChoice())g.renderOutline(-1,-1,146,202,0xBBE6BE75);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1-visual.dissolve());
            if(visual.burn()>0)CardBurnRenderer.shadow(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),visual.id(),visual.burn());
            else RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),-4,-3,156,212,0,0,0,1,1);
            BattleCardArt.prepare();
            RenderSystem.setShaderColor(1,1,1,1);
            boolean closedDiscard=visual.shown().zone()==Battle.Zone.DISCARD && !visual.inFlight();
            var foilLight=CardFoilRenderer.light(g);
            int texture=FACE_SURFACE.render(g,CARD_WIDTH,CARD_HEIGHT,local -> {
                if(closedDiscard || visual.flip()<.5f){local.blit(BACK,0,0,0,0,144,200,144,200);local.flush();CardRimRenderer.render(local,rim(visual.shown(),reverseFace));}
                else {
                    var transition=visual.transition();
                    boolean oldFace=transition!=null && transition.kind()==CardStateTransition.Kind.TRANSFORM && transition.progress()<.5f;
                    cardFace(local,font,oldFace?visual.presentationBefore():visual.shown(),participantName,visual.presentationBefore(),transition,
                            visual.faceStretch(),rim(visual.shown(),reverseFace),foilLight);
                }
            });
            // Crop a flat face in card-local UVs. Rotation never turns a screen scissor into a false burn mask.
            float edge=Math.clamp(200*(1-visual.burn()),0,200);
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            float alpha=1-visual.dissolve();RenderSystem.setShaderColor(alpha*brightness,alpha*brightness,alpha*brightness,alpha);
            if(visual.burn()>0)CardBurnRenderer.face(g,texture,visual.id(),visual.burn());
            else if(edge>0)RoundedArtQuad.draw(g,texture,0,0,144,edge,0,0,1,1,1-edge/200);
            RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
        }
    }
    private static int rim(Battle.CardView card,boolean enemy){
        return card!=null && card.zone()==Battle.Zone.PLAY_AREA
                ?enemy?com.ktkps.tobattle.client.table.BattleUiTheme.ENEMY_COLOR:com.ktkps.tobattle.client.table.BattleUiTheme.ALLY_COLOR:0;
    }
    private static void demolitionCross(GuiGraphics g){
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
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
        try(var state=GuiRenderScope.state(g)){
        BattleCardArt.prepare();
        Battle.Face face = card == null ? null : card.face();
        Battle.Stats stats = card == null ? null : card.visibleStats();
        face(g, font, face, stats, null,previous,transition,verticalStretch,rim,light);
        }
    }
    /** Empty draw is a zone decoration, not a second card identity. */
    public static void emptyDraw(GuiGraphics g,float x,float y,float width,float height,float angle){
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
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
        try(var state=GuiRenderScope.state(g)){face(g,font,face,stats,null,null,null,1,0,light);}
    }
    /** A collection print uses the same flattened face, artwork and foil path without fabricating battle state. */
    public static void print(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, float x, float y,
                             float width, float height, float angle, float layer, boolean faceUp, boolean shadow) {
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)) {
            g.pose().translate(x,y,layer); g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(angle)));
            g.pose().scale(width/144,height/200,1); g.pose().translate(-72,-100,0);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,1);
            if(shadow) RoundedArtQuad.draw(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),-4,-3,156,212,0,0,0,1,1);
            var light=CardFoilRenderer.light(g);BattleCardArt.prepare();
            int texture=FACE_SURFACE.render(g,144,200,local -> {
                if(faceUp)face(local,font,face,stats,null,null,null,1,0,light);
                else local.blit(BACK,0,0,0,0,144,200,144,200);
            });
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);RoundedArtQuad.draw(g,texture,0,0,144,200,0,0,1,1,0);
        }
    }
    public static void backThumbnail(GuiGraphics g, int x, int y, int size, float radius) {
        RoundedArtQuad.draw(g, net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),
                x, y, size, size, radius, 0, 0, 1, 1);
    }
    private static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, net.minecraft.world.entity.LivingEntity participant,
                             Battle.CardView previous,CardStateTransition transition,float verticalStretch,int rim,CardFoilRenderer.Light light) {
        if (face == null) { g.blit(BACK, 0, 0, 0, 0, 144, 200, 144, 200); g.flush();CardRimRenderer.render(g,rim); return; }
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
        boolean foil=CardFoilRenderer.applies(face.art());
        float progress=transition!=null && switch(transition.kind()){case STATS,HEAL,DAMAGE -> true;default -> false;}
                ?transition.progress():1;
        var oldStats=previous==null?null:previous.visibleStats();
        int oldCost=previous==null || previous.face()==null?face.displayCost():previous.face().displayCost();
        if(foil){
            int subject=BattleCardArt.subjectTexture(g,face.art(),participant,false);
            int print=printTexture(g,font,face,stats,verticalStretch);
            CardFoilRenderer.render(g,face.art(),light,subject,print,0,0,144,200,8,1);
        }else BattleCardArt.render(g,face.art(),participant);
        g.flush();
        // Foil title/symbol printing stays metallic; semantic numbers are drawn above both materials.
        try(var overlayPose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();
            g.pose().translate(0,0,2);
            g.blit(foil?FOIL_OVERLAY:OVERLAY,0,0,0,0,144,200,144,200);
        }
        if(!foil)inscriptions(g,font,face,stats,verticalStretch,false);
        numbers(g,font,face,stats,oldStats,oldCost,progress,verticalStretch,!foil);
        CardRimRenderer.render(g,rim);
        if(stats!=null && stats.demolition())demolitionCross(g);
        g.flush();
    }
    /** Cached static print masks are independent of number animation and the displayed card pose. */
    private static int printTexture(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,float stretch){
        var key=new PrintKey(font,face,stats,stretch);
        var cached=PRINTS.get(key);
        if(cached!=null)return cached.texture();
        if(PRINTS.size()>=16){
            var iterator=PRINTS.entrySet().iterator();var oldest=iterator.next();
            oldest.getValue().surface().clear();iterator.remove();
        }
        var surface=new ArtSurface(432,600,false);
        try{
            int texture=surface.render(g,144,200,local->inscriptions(local,font,face,stats,stretch,true));
            PRINTS.put(key,new PrintMask(surface,texture));return texture;
        }catch(RuntimeException failure){surface.clear();throw failure;}
    }
    /** One layout for both normal card printing and the holographic inscription mask. */
    private static void inscriptions(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,float verticalStretch,boolean foil){
        String frame = face.art() == null ? "common" : face.art().frame();
        cost(g,verticalStretch,foil);
        if(stats!=null){
            CardSymbol.type(stats.type()).draw(g,font,125,10,18,0xFFFFFFFF);
            if(stats.type()==CardDefinition.Type.BUILDING)
                fitted(g,font,Integer.toString(stats.level()),125,31,18,0xFFE1E6ED,.8f,!foil);
        }
        int stars = switch (frame) { case "rare" -> 2; case "mythic" -> 3; case "legendary" -> 4; default -> 1; };
        int rarityColor=switch(frame){case "rare" -> 0xFF9BDCF5;case "mythic" -> 0xFFE0B7FF;case "legendary" -> 0xFFFFDA8B;default -> 0xFFFFFFFF;};
        for (int i = 0; i < stars; i++) {
            CardSymbol.STAR.draw(g,font,72+(i-(stars-1)/2f)*12,9,10,rarityColor);
        }
        boolean hasStats=stats!=null && stats.type()!=CardDefinition.Type.SPELL;
        cardText(g,font,face,stats,hasStats?173:190,!foil);
        if(stats!=null){
            if(stats.type()==CardDefinition.Type.CREATURE || stats.type()==CardDefinition.Type.WEAPON)
                stat(g,font,40,stats.rangedAttack()?CardSymbol.RANGED:CardSymbol.WEAPON,0xFFFFD6A0,foil);
            if(stats.type()!=CardDefinition.Type.SPELL)
                stat(g,font,stats.type()==CardDefinition.Type.HERO || stats.type()==CardDefinition.Type.BUILDING?72:104,
                        stats.type()==CardDefinition.Type.WEAPON || stats.type()==CardDefinition.Type.BUILDING?CardSymbol.DURABILITY:CardSymbol.HEALTH,
                        stats.type()==CardDefinition.Type.WEAPON || stats.type()==CardDefinition.Type.BUILDING?0xFFC6D9F0:0xFFFFAFAF,foil);
        }
        g.flush();
    }
    private record TextBlock(List<FormattedCharSequence> lines,float scale,float height) {}
    private static TextBlock textBlock(Font font,Component text,float maximum,int width,float height){
        if(text.getString().isBlank() || height<=0)return new TextBlock(List.of(),maximum,0);
        float scale=maximum;
        List<FormattedCharSequence> lines;
        while(true){
            lines=font.split(text,Math.max(1,(int)(width/scale)));
            if(lines.size()*(font.lineHeight+1)*scale<=height || scale<=.6f)break;
            scale=Math.max(.6f,scale-.025f);
        }
        int count=Math.min(lines.size(),(int)(height/((font.lineHeight+1)*scale)));
        if(count<lines.size()){
            var clipped=new java.util.ArrayList<>(lines.subList(0,count));
            if(count>0){
                var last=new StringBuilder();
                clipped.get(count-1).accept((index,style,codePoint)->{last.appendCodePoint(codePoint);return true;});
                String tail=font.getSplitter().plainHeadByWidth(last.toString(),
                        Math.max(1,(int)(width/scale)-font.width("…")),text.getStyle());
                clipped.set(count-1,FormattedCharSequence.forward(tail+"…",text.getStyle()));
            }
            lines=clipped;
        }
        return new TextBlock(lines,scale,count*(font.lineHeight+1)*scale);
    }
    private static void cardText(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,int bottom,boolean shadow){
        var title=textBlock(font,Component.literal(face.name()).withStyle(net.minecraft.ChatFormatting.BOLD),1.1f,122,24);
        float available=bottom-108;
        String descriptionText=stackValues(face.description(),
                stats!=null&&stats.type()==CardDefinition.Type.BUILDING?stats.level():1);
        float gap=descriptionText.isBlank()?0:6;
        var description=textBlock(font,Component.literal(descriptionText),1,122,available-title.height()-gap);
        float top=108+Math.max(0,(available-title.height()-gap-description.height())/2);
        textBlock(g,font,title,top,0xFFFFFFFF,shadow);
        textBlock(g,font,description,top+title.height()+gap,0xFFF0F1F4,shadow);
    }
    private static String stackValues(String description,int level){
        Matcher matcher=STACK_VALUE.matcher(description);var result=new StringBuffer();
        while(matcher.find()){
            long value=Long.parseLong(matcher.group(1))*level;
            String replacement=Long.toString(value);
            if(matcher.group(1).startsWith("+")&&value>0)replacement="+"+replacement;
            matcher.appendReplacement(result,Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);return result.toString();
    }
    private static void textBlock(GuiGraphics g,Font font,TextBlock block,float y,int color,boolean shadow){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(72,y,4);g.pose().scale(block.scale(),block.scale(),1);
            for(int i=0;i<block.lines().size();i++){
                var line=block.lines().get(i);
                g.drawString(font,line,-font.width(line)/2,i*(font.lineHeight+1),color,shadow);
            }
        }
    }
    private static void disk(GuiGraphics g,int cx,int cy,int radius,int color){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,3);
            for(int y=-radius;y<radius;y++){
                int half=(int)Math.floor(Math.sqrt(radius*radius-(y+.5f)*(y+.5f))+.5f);
                g.fill(cx-half,cy+y,cx+half,cy+y+1,color);
            }
        }
    }
    private static void cost(GuiGraphics g,float verticalStretch,boolean foil){
        // Board cards and inspection cards can have different displayed proportions. Keep the
        // badge circular in the destination while leaving the card's model geometry untouched.
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(18,18,0);g.pose().scale(1,1/verticalStretch,1);g.pose().translate(-18,-18,0);
            if(foil)disk(g,18,18,12,0xFF808080);
            else{
                disk(g,18,18,12,0xFFFFFFFF);
                disk(g,18,18,10,0xFF182432);
            }
        }
    }
    private static void stat(GuiGraphics g,Font font,int center,CardSymbol symbol,int tint,boolean foil){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,3);
            if(!foil)g.fill(center-26,176,center+26,194,0x482B3544);
            symbol.draw(g,font,center-15,179,13,tint);
        }
    }
    /** Numbers are a shared color pass above both ordinary and foil printing. */
    private static void numbers(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,Battle.Stats old,int oldCost,float progress,float stretch,boolean shadow){
        var printed=face.printed();
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(18,18,4);g.pose().scale(1,1/stretch,1);g.pose().translate(-18,-18,0);
            float scale=Math.min(1.5f,17f/Math.max(1,Math.max(font.width(Integer.toString(oldCost)),font.width(Integer.toString(face.displayCost())))));
            float top=18-(font.lineHeight-2)*scale/2;
            changingNumber(g,font,oldCost,face.displayCost(),18,top,17,scale,progress,
                    CardNumberVisual.color(oldCost,printed.cost(),true),CardNumberVisual.color(face.displayCost(),printed.cost(),true),false);
        }
        if(stats==null)return;
        if(stats.type()==CardDefinition.Type.CREATURE || stats.type()==CardDefinition.Type.WEAPON){
            int before=old==null?stats.attack():old.attack();
            changingNumber(g,font,before,stats.attack(),48,179,30,1.35f,progress,
                    CardNumberVisual.color(before,printed.attack(),false),CardNumberVisual.color(stats.attack(),printed.attack(),false),shadow);
        }
        if(stats.type()!=CardDefinition.Type.SPELL){
            boolean weapon=stats.type()==CardDefinition.Type.WEAPON;
            int value=weapon?stats.durability():stats.health(),before=old==null?value:weapon?old.durability():old.health();
            int beforeColor=weapon?CardNumberVisual.color(before,printed.durability(),false):CardNumberVisual.healthColor(before,old==null?stats.maximumHealth():old.maximumHealth(),printed.health());
            int afterColor=weapon?CardNumberVisual.color(value,printed.durability(),false):CardNumberVisual.healthColor(value,stats.maximumHealth(),printed.health());
            int center=stats.type()==CardDefinition.Type.HERO || stats.type()==CardDefinition.Type.BUILDING?72:104;
            changingNumber(g,font,before,value,center+8,179,30,1.35f,progress,beforeColor,afterColor,shadow);
        }
    }
    private static void changingNumber(GuiGraphics g,Font font,int before,int after,float center,float y,int width,float scale,float progress,int beforeColor,int afterColor,boolean shadow){
        var frame=CardNumberVisual.frame(before,after,progress);
        float actual=scale*frame.scale();float top=y+(font.lineHeight*scale-font.lineHeight*actual)/2;
        fitted(g,font,Integer.toString(frame.value()),center,top,width,frame.after()?afterColor:beforeColor,actual,shadow);
    }
    private static void fitted(GuiGraphics g, Font font, String value, float center, float y, int width, int color, float maximum, boolean shadow) {
        float scale = Math.min(maximum, width / (float)Math.max(1, font.width(value)));
        try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(center, y, 5); g.pose().scale(scale, scale, 1);
        g.pose().translate(-(font.width(value)-(shadow?0:1))/2f,0,0);
        g.drawString(font, value, 0, 0, color, shadow); }
    }
}
