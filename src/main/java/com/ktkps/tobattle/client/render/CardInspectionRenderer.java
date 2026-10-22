package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Read-only inspection surface and owned blur resources. No commands, live model or animation state. */
public final class CardInspectionRenderer {
    private static final ArtSurface FACE=new ArtSurface(1152,1600);
    private static PostChain blur;
    private static int targetWidth,targetHeight;
    private static boolean blurFailed;
    private CardInspectionRenderer() {}
    public static void clear(){try{if(blur!=null)blur.close();}finally{blur=null;blurFailed=false;FACE.clear();}}
    private static void blur(GuiGraphics g,float partialTick){
        var mc=Minecraft.getInstance();var target=mc.getMainRenderTarget();
        try(var state=GuiRenderScope.state(g)){
            try{
                if(blur==null && !blurFailed){
                    blur=new PostChain(mc.getTextureManager(),mc.getResourceManager(),target,
                            ResourceLocation.withDefaultNamespace("shaders/post/blur.json"));
                    targetWidth=targetHeight=0;
                }
                if(blur!=null){
                    if(targetWidth!=target.width || targetHeight!=target.height){
                        targetWidth=target.width;targetHeight=target.height;blur.resize(targetWidth,targetHeight);
                    }
                    RenderSystem.disableDepthTest();RenderSystem.depthMask(true);
                    blur.setUniform("Radius",5);blur.process(partialTick);
                }
            }catch(IOException | RuntimeException failure){
                if(blur!=null)blur.close();blur=null;blurFailed=true;
                com.mojang.logging.LogUtils.getLogger().warn("Cannot render ToBattle inspection blur",failure);
            }finally{target.bindWrite(true);}
        }
    }
    private record Block(List<FormattedCharSequence> title,List<FormattedCharSequence> text,int height) {}
    public static void render(GuiGraphics g,Font font,Battle.CardView card,String name,int width,int height,float scroll,float partialTick){
        if(card==null || card.face()==null)return;
        blur(g,partialTick);
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().translate(0,0,1950);
            g.fill(0,0,width,height,0x75080C12);
            boolean hasKeywords=!card.face().keywords().isEmpty();
            float reserve=hasKeywords?Math.min(180,width*.24f)+24:18;
            float cw=Math.min((height-24)*144f/200,Math.max(48,width-2*reserve));
            float ch=cw*200/144,left=(width-cw)/2,top=(height-ch)/2;
            int texture=FACE.render(g,144,200,local -> BattleCardRenderer.cardFace(local,font,card,name));
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RoundedArtQuad.draw(g,texture,left,top,cw,ch,0,0,1,1,0);
            RenderSystem.defaultBlendFunc();
            if(!hasKeywords)return;
            int x=(int)(left+cw+16),panelWidth=Math.max(32,Math.min(220,width-x-12));
            int available=Math.max(30,height-24),total=0;
            List<Block> blocks=new ArrayList<>();
            for(var keyword:card.face().keywords()){
                var title=font.split(Component.literal(keyword.title()),Math.max(16,panelWidth-20));
                var text=font.split(Component.literal(keyword.description()),Math.max(16,panelWidth-20));
                int blockHeight=20+(title.size()+text.size())*font.lineHeight+5;
                blocks.add(new Block(title,text,blockHeight));total+=blockHeight+8;
            }
            total-=8;
            float y=Math.max(12,(height-Math.min(total,available))/2f)-Math.max(0,total-available)*scroll;
            try(var clip=GuiRenderScope.clipLocal(g,x,12,panelWidth,height-24)){
                for(var block:blocks){
                    int py=(int)y;
                    g.fill(x+3,py,x+panelWidth-3,py+block.height(),0xF0151C26);
                    g.fill(x,py+3,x+panelWidth,py+block.height()-3,0xF0151C26);
                    g.fill(x+8,py+9,x+10,py+block.height()-9,0xFF9E8455);
                    int ty=py+10;
                    for(var line:block.title()){g.drawString(font,line,x+15,ty,0xFFFFDC9A,false);ty+=font.lineHeight;}
                    ty+=5;
                    for(var line:block.text()){g.drawString(font,line,x+15,ty,0xFFE4E3DD,false);ty+=font.lineHeight;}
                    y+=block.height()+8;
                }
            }
            if(total>available){
                int thumb=Math.max(12,available*available/total);
                int y0=12+(int)((available-thumb)*scroll);
                g.fill(x+panelWidth-2,12,x+panelWidth,height-12,0x554A5260);
                g.fill(x+panelWidth-2,y0,x+panelWidth,y0+thumb,0xFFD0B982);
            }
        }
    }
}
