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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Quaternionf;
import java.util.List;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_WIDTH;
import static com.ktkps.tobattle.client.table.BattleUiTheme.CARD_HEIGHT;

/** Legacy card materials and proportions; content comes exclusively from the permitted face. */
public final class BattleCardRenderer {
    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/card/" + name + ".png");
    }
    private static final ResourceLocation SHADOW = texture("card_shadow"), BACK = texture("card_back"), NEUTRAL = texture("card_mask_neutral"), ACCENT = texture("card_mask_accent");
    private BattleCardRenderer() {}
    private static final ArtSurface FACE_SURFACE=new ArtSurface(CARD_WIDTH*3,CARD_HEIGHT*3);
    private static final ItemStack BOW_ICON=new ItemStack(Items.BOW);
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
            RenderSystem.depthMask(false);
            RenderSystem.setShaderColor(1,1,1,1-visual.dissolve());
            if(visual.burn()>0)CardBurnRenderer.shadow(g,net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(SHADOW).getId(),visual.id(),visual.burn());
            else {g.blit(SHADOW,-4,-3,0,0,156,212,156,212);g.flush();}
            BattleCardArt.prepare();
            RenderSystem.setShaderColor(1,1,1,1);
            boolean closedDiscard=visual.shown().zone()==Battle.Zone.DISCARD && !visual.inFlight();
            int texture=FACE_SURFACE.render(g,CARD_WIDTH,CARD_HEIGHT,local -> {
                if(closedDiscard || visual.flip()<.5f){local.blit(BACK,0,0,0,0,144,200,144,200);local.flush();}
                else {
                    var transition=visual.transition();
                    boolean oldFace=transition!=null && transition.kind()==CardStateTransition.Kind.TRANSFORM && transition.progress()<.5f;
                    cardFace(local,font,oldFace?visual.presentationBefore():visual.shown(),participantName,visual.presentationBefore(),transition);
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
    private static void demolitionCross(GuiGraphics g){
        for(int y=12;y<188;y++){
            int x=12+(y-12)*120/176;
            g.fill(x-4,y,x+5,y+1,0x88ED3333);
            g.fill(144-x-4,y,144-x+5,y+1,0x88ED3333);
        }
        g.flush();
    }
    /** A permitted historical snapshot, rendered without creating another live card object. */
    public static void cardFace(GuiGraphics g, Font font, Battle.CardView card, String participantName) {
        cardFace(g,font,card,participantName,null,null);
    }
    private static void cardFace(GuiGraphics g,Font font,Battle.CardView card,String participantName,
                                 Battle.CardView previous,CardStateTransition transition) {
        try(var state=GuiRenderScope.state(g)){
        BattleCardArt.prepare();
        Battle.Face face = card == null ? null : card.face();
        Battle.Stats stats = card == null ? null : card.visibleStats();
        net.minecraft.world.entity.LivingEntity participant = stats != null && stats.type() == CardDefinition.Type.HERO
                ? BattleCardArt.participant(card.controller()) : null;
        if (face != null && stats != null && stats.type() == CardDefinition.Type.HERO) face = new Battle.Face(
                participantName != null ? participantName : participant != null ? participant.getDisplayName().getString() : "Участник",
                face.description(), face.cost(), new Battle.Art("", "", "legendary", face.art() == null ? 0 : face.art().seed()));
        face(g, font, face, stats, participant,previous,transition);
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
        try(var state=GuiRenderScope.state(g)){face(g,font,face,stats,null,null,null);}
    }
    public static void backThumbnail(GuiGraphics g, int x, int y, int size, float radius) {
        RoundedArtQuad.draw(g, net.minecraft.client.Minecraft.getInstance().getTextureManager().getTexture(BACK).getId(),
                x, y, size, size, radius, 0, 0, 1, 1);
    }
    private static void face(GuiGraphics g, Font font, Battle.Face face, Battle.Stats stats, net.minecraft.world.entity.LivingEntity participant,
                             Battle.CardView previous,CardStateTransition transition) {
        if (face == null) { g.blit(BACK, 0, 0, 0, 0, 144, 200, 144, 200); g.flush(); return; }
        g.blit(NEUTRAL, 0, 0, 0, 0, 144, 200, 144, 200); g.flush();
        BattleCardArt.render(g, face.art(), participant); g.flush();
        String frame = face.art() == null ? "common" : face.art().frame();
        int color = switch (frame) { case "rare" -> -12814104; case "mythic" -> -5945119; case "legendary" -> -873442; default -> -6906193; };
        RenderSystem.setShaderColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        g.blit(ACCENT, 0, 0, 0, 0, 144, 200, 144, 200); g.flush(); RenderSystem.setShaderColor(1, 1, 1, 1);
        // The original texture already supplies the cost circle, title ribbon and description area.
        float progress=transition!=null && switch(transition.kind()){case STATS,HEAL,DAMAGE -> true;default -> false;}
                ?transition.progress():1;
        var oldStats=previous==null?null:previous.visibleStats();
        changingNumber(g,font,previous==null || previous.face()==null?face.cost():previous.face().cost(),face.cost(),
                12.5f,6.9f,16,1.35f,progress,face.cost()<(previous==null || previous.face()==null?face.cost():previous.face().cost()));
        int stars = switch (frame) { case "rare" -> 2; case "mythic" -> 3; case "legendary" -> 4; default -> 1; };
        float titleScale = Math.min(1, (126 - stars * 6) / (float)Math.max(1, font.width(face.name())));
        try(var guiPose1=GuiRenderScope.pose(g)){ g.pose().translate(9, 99 + (13 - 9 * titleScale) / 2 + .5f, 2); g.pose().scale(titleScale, titleScale, 1);
        g.drawString(font, face.name(), 0, 0, 0xFFFFFFFF, true); }
        for (int i = 0; i < stars; i++) {
            int x = 136 - stars * 6 + i * 6;
            g.fill(x + 2, 103, x + 3, 108, 0xFFFFFFFF); g.fill(x, 105, x + 5, 106, 0xFFFFFFFF);
        }
        String type = stats == null ? "" : switch (stats.type()) { case CREATURE -> "СУЩЕСТВО"; case HERO -> "ГЕРОЙ"; case WEAPON -> "ОРУЖИЕ"; case SPELL -> "ЧАРЫ"; case BUILDING -> "ПОСТРОЙКА · "+stats.level(); };
        fitted(g, font, "• " + type + " •", 72, 118, 120, 0xFF1B8020, .82f, false);
        float textScale = 1.3f;
        List<FormattedCharSequence> lines;
        do { lines = font.split(Component.literal(face.description()), (int)(126 / textScale));
            if (lines.size() * 9.5f * textScale <= 66 || textScale <= .65f) break;
            textScale -= .03f;
        } while (true);
        int count = Math.min(lines.size(), (int)(66 / (9.5f * textScale)));
        float top = 128 + Math.max(0, (66 - count * 9.5f * textScale) / 2);
        try(var guiPose2=GuiRenderScope.pose(g)){ g.pose().translate(72, top, 2); g.pose().scale(textScale, textScale, 1);
        for (int i = 0; i < count; i++) g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, (int)(i * 9.5f), 0xFF222019, false);
        }
        if (stats != null) {
            if (stats.type() == CardDefinition.Type.CREATURE || stats.type() == CardDefinition.Type.WEAPON)
                stat(g, font, 23, oldStats==null?stats.attack():oldStats.attack(),stats.attack(),progress,
                        stats.rangedAttack()?0xFF245D7B:0xFF493820,stats.rangedAttack()?0xFF73C8EB:0xFFB18C45,stats.rangedAttack());
            if (stats.type() != CardDefinition.Type.SPELL)
                stat(g,font,stats.type()==CardDefinition.Type.HERO || stats.type()==CardDefinition.Type.BUILDING?72:121,
                        oldStats==null?(stats.type()==CardDefinition.Type.WEAPON?stats.durability():stats.health())
                                :stats.type()==CardDefinition.Type.WEAPON?oldStats.durability():oldStats.health(),
                        stats.type()==CardDefinition.Type.WEAPON?stats.durability():stats.health(),progress,0xFF4A2531,0xFFA35B70,false);
        }
        if(stats!=null && stats.demolition())demolitionCross(g);
        g.flush();
    }
    private static void stat(GuiGraphics g, Font font, int center, int previous,int number,float progress,int fill,int border,boolean bow) {
        String text = Integer.toString(number); int w = bow?42:Math.max(30, Math.min(36, font.width(text) + 6)), x = center - w / 2;
        try(var guiPose3=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, 3);
        g.fill(x + 2, 73, x + w - 2, 95, border); g.fill(x, 75, x + w, 93, border);
        g.fill(x + 2, 75, x + w - 2, 93, fill);
        if(bow){
            try(var state=GuiRenderScope.state(g);var iconPose=GuiRenderScope.pose(g)){
                g.pose().translate(x+3,78,1);g.pose().scale(.75f,.75f,1);g.renderItem(BOW_ICON,0,0);
            }
        }
        changingNumber(g,font,previous,number,center+(bow?7:0),77,w-(bow?20:4),1.5f,progress,number>previous);
        }
    }
    /** Rolls only glyphs inside their existing texture area; never constructs interpolated gameplay stats. */
    private static void changingNumber(GuiGraphics g,Font font,int before,int after,float center,float y,int width,float scale,float progress,boolean improvement) {
        if(before==after || progress>=1){fitted(g,font,Integer.toString(after),center,y,width,0xFFFFF6E7,scale,true);return;}
        float p=progress*progress*(3-2*progress);
        float direction=improvement?-1:1;
        try(var clip=GuiRenderScope.clipLocal(g,(int)(center-width/2f)-2,(int)y-2,width+4,(int)(font.lineHeight*scale)+4)){
            if(p<.975f)fitted(g,font,Integer.toString(before),center,y+direction*p*10,width,
                    ((int)((1-p)*255)<<24)|0xFFF6E7,scale,true);
            if(p>.025f)fitted(g,font,Integer.toString(after),center,y-direction*(1-p)*10,width,
                    ((int)(p*255)<<24)|(improvement?0x97E2A1:0xFF9B84),scale,true);
        }
    }
    private static void fitted(GuiGraphics g, Font font, String value, float center, float y, int width, int color, float maximum, boolean shadow) {
        float scale = Math.min(maximum, width / (float)Math.max(1, font.width(value)));
        try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(center, y, 2); g.pose().scale(scale, scale, 1);
        g.drawString(font, value, -font.width(value) / 2, 0, color, shadow); }
    }
}
