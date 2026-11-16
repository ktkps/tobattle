package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;

/** Draws permitted target facts. Never selects a target or changes the battle. */
public final class AttackTargetRenderer {
    private static ShaderInstance shader;
    private AttackTargetRenderer() {}
    public static void register(RegisterShadersEvent event){
        shader=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("tobattle","attack_target"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);}
        catch(IOException failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load attack target effect",failure);}
    }
    /** Painted with each card so higher board cards occlude its marker and rim. */
    public static void renderCard(GuiGraphics g,BattleFrame frame,BattleFrame.Card card){
        if(frame.view()==null||!frame.available()||frame.opening()!=null||frame.choice()!=null||frame.result()!=null||card.shown().face()==null||card.flip()<.5f||card.width()<1||card.burn()>0)return;
        try(var state=GuiRenderScope.state(g);var depth=GuiRenderScope.pose(g)){
            g.flush();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);g.pose().translate(0,0,card.layer()+.1f);
            var predicted=frame.incomingDamage().get(card.id());
            var impact=frame.impacts().stream().filter(hit->hit.card()==card.id()).min(java.util.Comparator.comparingDouble(com.ktkps.tobattle.client.animation.DamageImpact::age)).orElse(null);
            float flash=impact==null?0:(float)Math.exp(-impact.age()*7)*(1-Math.clamp(impact.age()/.65f,0,1));
            if(shader!=null&&(predicted!=null||flash>.01f))mark(g,frame,card,predicted!=null?predicted.lethal():impact!=null&&impact.fatal(),flash,predicted==null?Math.min(1,flash*1.8f):.8f);
            marker(g,frame,card);
        }
    }
    private static void marker(GuiGraphics g,BattleFrame frame,BattleFrame.Card card){
        var stats=card.shown().visibleStats();boolean skipped=frame.skippedAttacks().contains(card.id());
        if(stats==null||stats.attack()<=0||card.dissolve()>0||stats.type()!=com.ktkps.tobattle.core.CardDefinition.Type.CREATURE&&stats.type()!=com.ktkps.tobattle.core.CardDefinition.Type.HERO)return;
        if(!skipped&&!frame.attackTargets().containsKey(card.id())&&!stats.attackReady())return;
        if(!card.shown().controller().equals(frame.view().activePlayer()))return;
        if(card.shown().zone()!=com.ktkps.tobattle.core.Battle.Zone.PLAY_AREA&&card.id()!=frame.held())return;
        double angle=Math.toRadians(card.angle());float distance=AttackMarkerGeometry.edgeDistance(card.height());
        try(var local=GuiRenderScope.pose(g)){
            g.pose().translate(card.x()+(float)Math.sin(angle)*distance,card.y()-(float)Math.cos(angle)*distance,0);
            g.pose().mulPose(new org.joml.Quaternionf().rotateZ((float)angle));
            int width=Math.max(2,Math.round(card.width())),left=-width/2;
            if(skipped)g.fill(left,-1,left+width,2,0xFF92999F);
            else{int color=card.shown().controller().equals(frame.viewer())?com.ktkps.tobattle.client.table.BattleUiTheme.ALLY_COLOR:com.ktkps.tobattle.client.table.BattleUiTheme.ENEMY_COLOR;
                for(int x=left;x<left+width;x++){int y=Math.round(AttackMarkerGeometry.y(x+.5f,width));g.fill(x,y,x+1,y+2,color);}}
            g.flush();
        }
    }
    private static void mark(GuiGraphics g,BattleFrame frame,BattleFrame.Card card,boolean lethal,float flash,float opacity){
        var program=shader;RenderSystem.setShader(()->program);
        program.safeGetUniform("Card").set(card.x(),card.y(),card.width()/2,card.height()/2);
        program.safeGetUniform("Angle").set((float)Math.toRadians(card.angle()));
        double angle=Math.toRadians(card.angle());program.safeGetUniform("Normal").set((float)Math.sin(angle),-(float)Math.cos(angle));
        program.safeGetUniform("Mark").set(Math.max(1,card.width()*8/144f),lethal?1:0,flash);
        program.safeGetUniform("EffectTime").set((frame.timeNanos()%62_831_853_072L)/1_000_000_000f);
        program.safeGetUniform("Tint").set(1f,lethal?.12f:1f,lethal?.08f:1f);
        program.safeGetUniform("Opacity").set(opacity*(1-card.dissolve()));
        float margin=(float)Math.hypot(card.width(),card.height())/2+Math.max(8,card.width()*.10f);
        float x0=card.x()-margin,x1=card.x()+margin,y0=card.y()-margin,y1=card.y()+margin;
        var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);var matrix=g.pose().last().pose();
        mesh.addVertex(matrix,x0,y0,0).setUv(x0,y0).setColor(255,255,255,255);
        mesh.addVertex(matrix,x0,y1,0).setUv(x0,y1).setColor(255,255,255,255);
        mesh.addVertex(matrix,x1,y1,0).setUv(x1,y1).setColor(255,255,255,255);
        mesh.addVertex(matrix,x1,y0,0).setUv(x1,y0).setColor(255,255,255,255);
        BufferUploader.drawWithShader(mesh.buildOrThrow());
    }
}
