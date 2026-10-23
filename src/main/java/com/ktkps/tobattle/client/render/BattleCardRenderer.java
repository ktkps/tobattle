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
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_WIDTH;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_HEIGHT;

/** Full-card art and translucent presentation; content comes exclusively from the permitted face. */
public final class BattleCardRenderer {
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/card/" + name + ".png");
    }
    private static final ResourceLocation SHADOW = texture("card_shadow"), BACK = texture("card_back"), OVERLAY = texture("card_overlay");
    private BattleCardRenderer() {}
    private static final ArtSurface FACE_SURFACE=new ArtSurface(CARD_WIDTH*3,CARD_HEIGHT*3);
    public static void clear(){try{FACE_SURFACE.clear();}finally{BattleCardArt.clear();}}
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
            int texture=FACE_SURFACE.render(g,CARD_WIDTH,CARD_HEIGHT,local -> {
                if(closedDiscard || visual.flip()<.5f){local.blit(BACK,0,0,0,0,144,200,144,200);local.flush();CardRimRenderer.render(local,rim(visual.shown(),reverseFace));}
                else {
                    var transition=visual.transition();
                    boolean oldFace=transition!=null && transition.kind()==CardStateTransition.Kind.TRANSFORM && transition.progress()<.5f;
                    cardFace(local,font,oldFace?visual.presentationBefore():visual.shown(),participantName,visual.presentationBefore(),transition,
                            visual.height()*CARD_WIDTH/(visual.width()*CARD_HEIGHT),rim(visual.shown(),reverseFace));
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
        cardFace(g,font,card,participantName,null,null,1,0);
    }
    public static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,java.util.UUID viewer){
        cardFace(g,font,card,participantName,null,null,1,rim(card,!card.controller().equals(viewer)));
    }
    private static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,
                                 Battle.CardView previous,CardStateTransition transition,float verticalStretch,int rim) {
        try(var state=GuiRenderScope.state(g)){
        BattleCardArt.prepare();
        Battle.Face face = card == null ? null : card.face();
        Battle.Stats stats = card == null ? null : card.visibleStats();
        net.minecraft.world.entity.LivingEntity participant = stats != null && stats.type() == CardDefinition.Type.HERO
                ? BattleCardArt.participant(card.controller()) : null;
        if (face != null && stats != null && stats.type() == CardDefinition.Type.HERO) face = new Battle.Face(
                participantName != null ? participantName : participant != null ? participant.getDisplayName().getString() : "Участник",
                face.description(), face.cost(), new Battle.Art("", "", "legendary", face.art() == null ? 0 : face.art().seed()),face.keywords());
        face(g, font, face, stats, participant,previous,transition,verticalStretch,rim);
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
        try(var state=GuiRenderScope.state(g)){face(g,font,face,stats,null,null,null,1,0);}
    }
    public static void backThumbnail(GuiGraphics g, int x, int y, int size, float radius) {
        RoundedArtQuad.draw(g, net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),
                x, y, size, size, radius, 0, 0, 1, 1);
    }
    private static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, net.minecraft.world.entity.LivingEntity participant,
                             Battle.CardView previous,CardStateTransition transition,float verticalStretch,int rim) {
        if (face == null) { g.blit(BACK, 0, 0, 0, 0, 144, 200, 144, 200); g.flush();CardRimRenderer.render(g,rim); return; }
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1,1,1,1);
        BattleCardArt.render(g, face.art(), participant); g.flush();
        // The rim and translucent scrim are drawn OVER the artwork, including its rounded edges.
        try(var overlayPose=GuiRenderScope.pose(g)){
            RenderSystem.enableBlend();
            g.pose().translate(0,0,2);
            g.blit(OVERLAY,0,0,0,0,144,200,144,200);
        }
        String frame = face.art() == null ? "common" : face.art().frame();
        float progress=transition!=null && switch(transition.kind()){case STATS,HEAL,DAMAGE -> true;default -> false;}
                ?transition.progress():1;
        var oldStats=previous==null?null:previous.visibleStats();
        cost(g,font,previous==null || previous.face()==null?face.cost():previous.face().cost(),face.cost(),progress,verticalStretch);
        if(stats!=null){
            CardSymbol.type(stats.type()).draw(g,font,125,10,18,0xFFFFFFFF);
            if(stats.type()==CardDefinition.Type.BUILDING)
                fitted(g,font,Integer.toString(stats.level()),125,31,18,0xFFE1E6ED,.8f,true);
        }
        int stars = switch (frame) { case "rare" -> 2; case "mythic" -> 3; case "legendary" -> 4; default -> 1; };
        int rarityColor=switch(frame){case "rare" -> 0xFF9BDCF5;case "mythic" -> 0xFFE0B7FF;case "legendary" -> 0xFFFFDA8B;default -> 0xFFFFFFFF;};
        for (int i = 0; i < stars; i++) {
            CardSymbol.STAR.draw(g,font,72+(i-(stars-1)/2f)*12,9,10,rarityColor);
        }
        boolean hasStats=stats!=null && stats.type()!=CardDefinition.Type.SPELL;
        cardText(g,font,face,hasStats?173:190);
        if (stats != null) {
            if (stats.type() == CardDefinition.Type.CREATURE || stats.type() == CardDefinition.Type.WEAPON)
                stat(g, font, 40, oldStats==null?stats.attack():oldStats.attack(),stats.attack(),progress,
                        stats.rangedAttack()?CardSymbol.RANGED:CardSymbol.WEAPON,0xFFFFD6A0);
            if (stats.type() != CardDefinition.Type.SPELL)
                stat(g,font,stats.type()==CardDefinition.Type.HERO || stats.type()==CardDefinition.Type.BUILDING?72:104,
                        oldStats==null?(stats.type()==CardDefinition.Type.WEAPON?stats.durability():stats.health())
                                :stats.type()==CardDefinition.Type.WEAPON?oldStats.durability():oldStats.health(),
                        stats.type()==CardDefinition.Type.WEAPON?stats.durability():stats.health(),progress,
                        stats.type()==CardDefinition.Type.WEAPON || stats.type()==CardDefinition.Type.BUILDING?CardSymbol.DURABILITY:CardSymbol.HEALTH,
                        stats.type()==CardDefinition.Type.WEAPON || stats.type()==CardDefinition.Type.BUILDING?0xFFC6D9F0:0xFFFFAFAF);
        }
        CardRimRenderer.render(g,rim);
        if(stats!=null && stats.demolition())demolitionCross(g);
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
    private static void cardText(GuiGraphics g,Font font,Battle.Face face,int bottom){
        var title=textBlock(font,Component.literal(face.name()).withStyle(net.minecraft.ChatFormatting.BOLD),1.1f,122,24);
        float available=bottom-108;
        float gap=face.description().isBlank()?0:6;
        var description=textBlock(font,Component.literal(face.description()),1,122,available-title.height()-gap);
        float top=108+Math.max(0,(available-title.height()-gap-description.height())/2);
        textBlock(g,font,title,top,0xFFFFFFFF);
        textBlock(g,font,description,top+title.height()+gap,0xFFF0F1F4);
    }
    private static void textBlock(GuiGraphics g,Font font,TextBlock block,float y,int color){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(72,y,4);g.pose().scale(block.scale(),block.scale(),1);
            for(int i=0;i<block.lines().size();i++){
                var line=block.lines().get(i);
                g.drawString(font,line,-font.width(line)/2,i*(font.lineHeight+1),color,true);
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
    private static void cost(GuiGraphics g,Font font,int before,int after,float progress,float verticalStretch){
        // Board cards and inspection cards can have different displayed proportions. Keep the
        // badge circular in the destination while leaving the card's model geometry untouched.
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(18,18,0);g.pose().scale(1,1/verticalStretch,1);g.pose().translate(-18,-18,0);
            disk(g,18,18,12,0xFFFFFFFF);
            disk(g,18,18,10,0xFF182432);
            float scale=Math.min(1.5f,17f/Math.max(1,Math.max(font.width(Integer.toString(before)),font.width(Integer.toString(after)))));
            float top=18-(font.lineHeight-2)*scale/2;
            changingNumber(g,font,before,after,18,top,17,scale,progress,after<before,false);
        }
    }
    private static void stat(GuiGraphics g,Font font,int center,int previous,int number,float progress,CardSymbol symbol,int tint){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,3);
            g.fill(center-26,176,center+26,194,0x482B3544);
            symbol.draw(g,font,center-15,179,13,tint);
            changingNumber(g,font,previous,number,center+8,179,30,1.35f,progress,number>previous,true);
        }
    }
    /** Rolls only glyphs inside their existing texture area; never constructs interpolated gameplay stats. */
    private static void changingNumber(GuiGraphics g,Font font,int before,int after,float center,float y,int width,float scale,float progress,boolean improvement,boolean shadow) {
        if(before==after || progress>=1){fitted(g,font,Integer.toString(after),center,y,width,0xFFFFF6E7,scale,shadow);return;}
        float p=progress*progress*(3-2*progress);
        float direction=improvement?-1:1;
        try(var clip=GuiRenderScope.clipLocal(g,(int)(center-width/2f)-2,(int)y-2,width+4,(int)(font.lineHeight*scale)+4)){
            if(p<.975f)fitted(g,font,Integer.toString(before),center,y+direction*p*10,width,
                    ((int)((1-p)*255)<<24)|0xFFF6E7,scale,shadow);
            if(p>.025f)fitted(g,font,Integer.toString(after),center,y-direction*(1-p)*10,width,
                    ((int)(p*255)<<24)|(improvement?0x97E2A1:0xFF9B84),scale,shadow);
        }
    }
    private static void fitted(GuiGraphics g, Font font, String value, float center, float y, int width, int color, float maximum, boolean shadow) {
        float scale = Math.min(maximum, width / (float)Math.max(1, font.width(value)));
        try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(center, y, 5); g.pose().scale(scale, scale, 1);
        g.pose().translate(-(font.width(value)-(shadow?0:1))/2f,0,0);
        g.drawString(font, value, 0, 0, color, shadow); }
    }
}
