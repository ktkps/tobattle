package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import java.util.ArrayList;
import java.util.List;

/** Read-only inspection surface and owned blur resources. No commands, live model or animation state. */
public final class CardInspectionRenderer {
    private static final ArtSurface FACE=new ArtSurface(1152,1600);
    private CardInspectionRenderer() {}
    public static void clear(){try{BattleBackdropRenderer.clear();}finally{FACE.clear();}}
    private record Block(List<FormattedCharSequence> title,List<FormattedCharSequence> text,int height) {}
    private static List<Battle.Keyword> details(Battle.Face face,Battle.Stats stats){
        List<Battle.Keyword> result=new ArrayList<>();
        if(stats!=null){
            result.add(switch(stats.type()){
                case SPELL -> new Battle.Keyword("Чары","Карта с эффектом.");
                case BUILDING -> new Battle.Keyword("Постройка","Занимает слот постройки и действует, пока стоит на столе.");
                case HERO -> new Battle.Keyword("Герой","Если его здоровье закончится, бой проигран.");
                case CREATURE -> new Battle.Keyword("Существо","Сражается на столе.");
                case WEAPON -> new Battle.Keyword("Оружие","Даёт герою атаку. Атаки расходуют прочность.");
            });
        }
        boolean ranged=false;
        for(var keyword:face.keywords()){
            if(keyword.title().equalsIgnoreCase("Дальняя атака") || keyword.title().equalsIgnoreCase("Дальний тип атаки")){
                if(!ranged)result.add(new Battle.Keyword("Дальний тип атаки",""));ranged=true;
            }else result.add(keyword);
        }
        if(!ranged && stats!=null && stats.rangedAttack())result.add(new Battle.Keyword("Дальний тип атаки",""));
        return result;
    }
    public static void render(GuiGraphics g,Font font,Battle.CardView card,String name,int width,int height,float scroll,float partialTick,java.util.UUID viewer){
        if(card==null || card.face()==null)return;
        render(g,font,width,height,scroll,partialTick,details(card.face(),card.visibleStats()),
                (local,light)->BattleCardRenderer.cardFace(local,font,card,name,viewer,light));
    }
    public static void render(GuiGraphics g,Font font,Battle.Face face,Battle.Stats stats,int width,int height,float scroll,float partialTick){
        if(face==null)return;
        render(g,font,width,height,scroll,partialTick,details(face,stats),
                (local,light)->BattleCardRenderer.face(local,font,face,stats,light));
    }
    private static void render(GuiGraphics g,Font font,int width,int height,float scroll,float partialTick,
                               List<Battle.Keyword> details,java.util.function.BiConsumer<GuiGraphics,CardFoilRenderer.Light> paint){
        BattleBackdropRenderer.render(g,partialTick,1);
        try(var state=GuiRenderScope.state(g);var pose=GuiRenderScope.pose(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1);
            g.pose().translate(0,0,1950);
            g.fill(0,0,width,height,0x75080C12);
            boolean hasKeywords=!details.isEmpty();
            float reserve=hasKeywords?Math.min(180,width*.24f)+24:18;
            float cw=Math.min((height-24)*144f/200,Math.max(48,width-2*reserve));
            float ch=cw*200/144,left=(width-cw)/2,top=(height-ch)/2;
            var foilLight=CardFoilRenderer.light(g,left,top,cw,ch);
            int texture=FACE.render(g,144,200,local -> paint.accept(local,foilLight));
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RoundedArtQuad.draw(g,texture,left,top,cw,ch,0,0,1,1,0);
            RenderSystem.defaultBlendFunc();
            if(!hasKeywords)return;
            int x=(int)(left+cw+16),panelWidth=Math.max(32,Math.min(220,width-x-12));
            int available=Math.max(30,height-24),total=0;
            List<Block> blocks=new ArrayList<>();
            for(var keyword:details){
                var title=font.split(Component.literal(keyword.title()),Math.max(16,panelWidth-20));
                var text=keyword.description().isBlank()?List.<FormattedCharSequence>of():font.split(Component.literal(keyword.description()),Math.max(16,panelWidth-20));
                int blockHeight=20+(title.size()+text.size())*font.lineHeight+(text.isEmpty()?0:5);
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
                    if(!block.text().isEmpty())ty+=5;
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
