package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Empty-zone decoration and its server-projected next fatigue value; never a card identity. */
public final class DrawPileRenderer {
    private static final ArtSurface SKULL=new ArtSurface(96,96);
    private static final ItemStack SKULL_ITEM=new ItemStack(Items.SKELETON_SKULL);
    private DrawPileRenderer(){}
    public static void clear(){SKULL.clear();}
    public static void empty(GuiGraphics g,Font font,float x,float y,float width,float height,float angle,int nextDamage){
        BattleCardRenderer.emptyDraw(g,x,y,width,height,angle);
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            int texture;
            try{texture=SKULL.render(g,16,16,art -> art.renderItem(SKULL_ITEM,0,0));}
            finally{Lighting.setupForFlatItems();}
            g.pose().translate(x,y,com.ktkps.tobattle.client.table.BattleUiTheme.PILES+1);
            float size=width*.58f;
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);
            RoundedArtQuad.draw(g,texture,-size/2,-size*.66f,size,size,0,0,1,1,0);
            String text=Integer.toString(nextDamage);
            g.drawString(font,text,-font.width(text)/2,Math.round(size*.4f),0xFFFFB3A3,true);
        }
    }
}
