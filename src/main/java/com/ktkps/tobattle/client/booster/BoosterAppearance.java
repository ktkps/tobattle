package com.ktkps.tobattle.client.booster;

import com.ktkps.tobattle.booster.BoosterDefinition;
import com.ktkps.tobattle.client.render.CardBgGenerator;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;

/** Cached wrapper print. Public metadata comes from the server's loaded datapacks. */
public final class BoosterAppearance{
    private static Map<String,BoosterDefinition> definitions=Map.of();
    public record Print(ResourceLocation color,ResourceLocation mask) {}
    private static final int MAX_TEXTURES=32;
    private static final String UNKNOWN="tobattle:unknown_booster";
    private static final Map<String,Print> TEXTURES=new LinkedHashMap<>(32,.75f,true);
    private static String language="";
    private static net.minecraft.client.multiplayer.ClientLevel level;
    private BoosterAppearance(){}
    public static void receive(Map<String,BoosterDefinition> catalog){
        var replacement=Map.copyOf(catalog);if(definitions.equals(replacement))return;
        releaseTextures();definitions=replacement;
    }
    public static void clear(){releaseTextures();definitions=Map.of();level=null;language="";}
    public static Map<String,BoosterDefinition> definitions(){return definitions;}
    public static String title(String id,String language){var definition=definitions.get(id);return definition==null?id:definition.title(language);}
    public static void releaseTextures(){
        if(!TEXTURES.isEmpty())Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
        TEXTURES.values().forEach(BoosterAppearance::dispose);TEXTURES.clear();
        BoosterFoilRenderer.clearLayers();com.ktkps.tobattle.client.render.BoosterSubjectArt.clear();
    }
    private static void dispose(Print print){
        var manager=Minecraft.getInstance().getTextureManager();manager.release(print.color());manager.release(print.mask());BoosterFoilRenderer.release(print);
    }
    public static Print texture(String id){
        String current=Minecraft.getInstance().getLanguageManager().getSelected();
        if(!language.equals(current)||level!=Minecraft.getInstance().level){releaseTextures();language=current;level=Minecraft.getInstance().level;}
        String key=definitions.containsKey(id)?id:UNKNOWN;
        var cached=TEXTURES.get(key);if(cached!=null)return cached;
        if(TEXTURES.size()>=MAX_TEXTURES){
            Minecraft.getInstance().renderBuffers().bufferSource().endBatch();
            var oldest=TEXTURES.entrySet().iterator();var old=oldest.next();dispose(old.getValue());oldest.remove();
        }
        var location=ResourceLocation.fromNamespaceAndPath("tobattle","generated/booster/"+key.replace(':','/'));
        var maskLocation=ResourceLocation.fromNamespaceAndPath("tobattle","generated/booster_mask/"+key.replace(':','/'));
        var mask=new BufferedImage(288,400,BufferedImage.TYPE_INT_ARGB);
        var print=paint(definitions.get(key),key,mask);
        var manager=Minecraft.getInstance().getTextureManager();
        try{
            manager.register(location,new DynamicTexture(print));
            manager.register(maskLocation,new DynamicTexture(nativeImage(mask)));
        }catch(RuntimeException error){manager.release(location);manager.release(maskLocation);throw error;}
        var result=new Print(location,maskLocation);TEXTURES.put(key,result);return result;
    }
    private static NativeImage paint(BoosterDefinition definition,String id,BufferedImage mask){
        int width=288,height=400;
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);var g=image.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            g.setColor(new Color(220,223,227));g.fillRect(0,0,width,height);
            var style=definition==null?new BoosterDefinition.Style("#152643","#D9E6F0",id):definition.style();
            Color background=Color.decode(style.background()),accent=Color.decode(style.accent());
            try(var generated=CardBgGenerator.generate(style.pattern())){
                for(int y=20;y<380;y++)for(int x=0;x<width;x++){
                    int raw=generated.getPixelRGBA(x/2,y/2),r=raw&255,gr=(raw>>8)&255,b=(raw>>16)&255;
                    image.setRGB(x,y,new Color((background.getRed()*3+r)/4,(background.getGreen()*3+gr)/4,(background.getBlue()*3+b)/4).getRGB());
                }
            }
            g.setColor(new Color(accent.getRed(),accent.getGreen(),accent.getBlue(),45));
            for(int x=-height;x<width;x+=28)g.drawLine(x,379,x+290,20);
            // Broad light behind the printed subject, with a dark lower field for the edition.
            g.setPaint(new RadialGradientPaint(144,199,143,new float[]{0,1},new Color[]{new Color(accent.getRed(),accent.getGreen(),accent.getBlue(),70),new Color(0,0,0,0)}));
            g.fillRect(0,25,width,290);
            var layout=style.layout();
            if(style.ornament()!=null)ornament(mask,style.ornament());
            var art=com.ktkps.tobattle.client.render.BoosterSubjectArt.capture(style.subject());
            if(art!=null){
                art=trim(art);
                hideOrnament(mask,art,layout.artY());
                if(style.subject().effect().startsWith("split_")){
                    var secondary=style.subject().secondary()==null?art:com.ktkps.tobattle.client.render.BoosterSubjectArt.capture(new BoosterDefinition.Subject("entity",style.subject().secondary(),style.subject().secondaryPose(),"none"));
                    collage(g,art,secondary==null?art:secondary,mask,accent,layout.artY(),style.subject().effect().equals("split_sepia_holo"));
                }
                else subject(g,art,accent,layout.artY());
            }
            g.setPaint(new GradientPaint(0,331,new Color(3,8,18,0),0,377,new Color(3,8,18,205)));
            g.fillRect(0,331,width,49);
            headline(g,"TOBATTLE!",layout.logoY(),43,layout.logoAngle(),accent,267);
            var names=style.editionName();
            String title=names.isEmpty()?(definition==null?id:definition.title(language)):names.getOrDefault(language,names.getOrDefault("en_us",names.values().stream().sorted().findFirst().orElse(id)));
            edition(g,title.toUpperCase(Locale.ROOT),new Color(0xEBC47A),layout.editionY(),layout.editionAngle());
            String contents=contentsLabel(definition,language).getString();
            label(g,contents,326,17,accent,260);
            tearGuide(g,mask,width,height);
        }finally{g.dispose();}
        return nativeImage(image);
    }
    /** Fixed contents use the localized booster title; random contents retain their card count. */
    public static Component contentsLabel(BoosterDefinition definition,String language){
        if(definition!=null&&definition.deck()!=null)return Component.literal(definition.title(language));
        return Component.translatable("booster.tobattle.cards",definition==null?"?":definition.cards());
    }
    /** Common print registration follows the actual model split for every datapack style. */
    private static void tearGuide(Graphics2D g,BufferedImage mask,int width,int height){
        int y=Math.round(height*(.46f-BoosterModel.TEAR_Y)/.92f);
        g.setColor(new Color(10,17,26,210));g.fillRect(0,y-2,width,5);
        g.setColor(new Color(239,229,194));
        for(int x=18;x<width-12;x+=12)g.fillRect(x,y-1,7,2);
        // Entry notch and a small directional arrow are legible without text/localization.
        g.fillPolygon(new int[]{2,11,2},new int[]{y-5,y,y+5},3);
        g.fillRect(width-20,y-1,11,2);
        g.fillPolygon(new int[]{width-12,width-5,width-12},new int[]{y-4,y,y+4},3);
        var mg=mask.createGraphics();
        try{mg.setComposite(AlphaComposite.Clear);mg.fillRect(0,y-6,width,13);}finally{mg.dispose();}
    }
    private static NativeImage nativeImage(BufferedImage image){
        var result=new NativeImage(image.getWidth(),image.getHeight(),false);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
            int argb=image.getRGB(x,y);result.setPixelRGBA(x,y,(argb&0xFF00FF00)|((argb>>16)&255)|((argb&255)<<16));
        }
        return result;
    }
    private static void ornament(BufferedImage mask,BoosterDefinition.Ornament ornament){
        var g=mask.createGraphics();
        try{
            g.setClip(0,20,288,360);g.rotate(Math.toRadians(ornament.angle()),144,200);
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,10));g.setColor(new Color(0,255,0));
            String text=ornament.localized(language);int step=g.getFontMetrics().stringWidth(text)+16,row=0;
            for(int y=-180;y<580;y+=20,row++)for(int x=-250+(row%2)*step/2;x<550;x+=step)g.drawString(text,x,y);
        }finally{g.dispose();}
    }
    private static void hideOrnament(BufferedImage mask,BufferedImage art,int centerY){
        float scale=Math.min(270f/art.getWidth(),232f/art.getHeight());int w=Math.round(art.getWidth()*scale),h=Math.round(art.getHeight()*scale);
        var g=mask.createGraphics();g.setComposite(AlphaComposite.DstOut);
        for(int[] offset:new int[][]{{0,0},{-2,0},{2,0},{0,-2},{0,2},{6,7}})g.drawImage(art,(288-w)/2+offset[0],centerY-h/2+offset[1],w,h,null);
        g.dispose();
    }
    private static BufferedImage trim(BufferedImage image){
        int left=image.getWidth(),top=image.getHeight(),right=-1,bottom=-1;
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)if((image.getRGB(x,y)>>>24)>8){left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);}
        return right<left?image:image.getSubimage(left,top,right-left+1,bottom-top+1);
    }
    private static void headline(Graphics2D g,String text,int centerY,int size,float angle,Color color,int maxWidth){
        var original=g.getTransform();g.rotate(Math.toRadians(angle),144,centerY);
        g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,size));
        while(g.getFontMetrics().stringWidth(text)>maxWidth&&size>9)g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,--size));
        var outline=g.getFont().createGlyphVector(g.getFontRenderContext(),text).getOutline();
        var bounds=outline.getBounds2D();
        var shape=java.awt.geom.AffineTransform.getTranslateInstance(144-bounds.getCenterX(),centerY-bounds.getCenterY()).createTransformedShape(outline);
        var shadow=java.awt.geom.AffineTransform.getTranslateInstance(4,5).createTransformedShape(shape);
        g.setColor(new Color(2,5,15));g.fill(shadow);g.setStroke(new BasicStroke(size>30?5:3,BasicStroke.CAP_SQUARE,BasicStroke.JOIN_MITER));g.draw(shape);
        g.setPaint(new GradientPaint(0,centerY-15,Color.WHITE,0,centerY+18,color));g.fill(shape);g.setTransform(original);
    }
    private static void edition(Graphics2D g,String title,Color accent,int centerY,float angle){
        int split=-1,best=Integer.MAX_VALUE;
        for(int i=0;i<title.length();i++)if(title.charAt(i)==' '){int difference=Math.abs(i-(title.length()-i-1));if(difference<best){best=difference;split=i;}}
        if(split<0)headline(g,title,centerY,25,angle,accent,250);
        else{headline(g,title.substring(0,split),centerY-12,25,angle,accent,250);headline(g,title.substring(split+1),centerY+12,25,angle,accent,250);}
    }
    private static void collage(Graphics2D g,BufferedImage art,BufferedImage alternate,BufferedImage mask,Color accent,int centerY,boolean sepia){
        art=faceCanvas(art);alternate=faceCanvas(alternate);
        var combined=new BufferedImage(art.getWidth()+4,art.getHeight()+14,BufferedImage.TYPE_INT_ARGB);
        var coating=new BufferedImage(combined.getWidth(),combined.getHeight(),BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<art.getHeight();y++)for(int x=0;x<art.getWidth();x++){
            boolean right=x>=art.getWidth()/2;int argb=(right?alternate:art).getRGB(x,y),a=argb>>>24;
            int r=(argb>>16)&255,gr=(argb>>8)&255,b=argb&255;
            if(right&&sepia){int sr=(int)(r*.393+gr*.769+b*.189),sg=(int)(r*.349+gr*.686+b*.168),sb=(int)(r*.272+gr*.534+b*.131);argb=(a<<24)|(Math.min(255,sr)<<16)|(Math.min(255,sg)<<8)|Math.min(255,sb);}
            int tx=x+(right?4:0),ty=y+(right?14:0);combined.setRGB(tx,ty,argb);
            if(right)coating.setRGB(tx,ty,(a<<24)|0xFFFFFF);
        }
        subject(g,combined,accent,centerY);
        float scale=Math.min(270f/combined.getWidth(),232f/combined.getHeight());int dw=Math.round(combined.getWidth()*scale),dh=Math.round(combined.getHeight()*scale);
        var mg=mask.createGraphics();mg.drawImage(coating,(288-dw)/2,centerY-dh/2,dw,dh,null);mg.dispose();
        g.setColor(accent);g.fillRect(143,centerY-dh/2+4,2,dh-8);
    }
    private static BufferedImage faceCanvas(BufferedImage source){
        int left=source.getWidth(),top=source.getHeight(),right=-1,bottom=-1;
        for(int y=0;y<source.getHeight();y++)for(int x=0;x<source.getWidth();x++)if((source.getRGB(x,y)>>>24)>16){left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);}
        var result=new BufferedImage(192,192,BufferedImage.TYPE_INT_ARGB);
        if(right<left)return result;
        var g=result.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(source,0,0,192,192,left,top,right+1,bottom+1,null);g.dispose();return result;
    }
    private static void subject(Graphics2D g,BufferedImage art,Color accent,int centerY){
        int w=art.getWidth(),h=art.getHeight();
        var outline=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var shadow=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int a=art.getRGB(x,y)>>>24;
            outline.setRGB(x,y,(a<<24)|(accent.getRGB()&0xFFFFFF));
            shadow.setRGB(x,y,((a*180/255)<<24)|0x02050C);
        }
        float scale=Math.min(270f/w,232f/h);int dw=Math.round(w*scale),dh=Math.round(h*scale),x=(288-dw)/2,y=centerY-dh/2;
        g.setClip(0,20,288,360);
        g.drawImage(shadow,x+6,y+7,dw,dh,null);
        for(int[] shift:new int[][]{{-2,0},{2,0},{0,-2},{0,2}})g.drawImage(outline,x+shift[0],y+shift[1],dw,dh,null);
        g.drawImage(art,x,y,dw,dh,null);g.setClip(null);
    }
    private static void label(Graphics2D g,String text,int y,int size,Color color,int maxWidth){
        Font font=new Font(Font.MONOSPACED,Font.BOLD,size);g.setFont(font);
        while(g.getFontMetrics().stringWidth(text)>maxWidth&&size>7)g.setFont(new Font(Font.MONOSPACED,Font.BOLD,--size));
        int x=(288-g.getFontMetrics().stringWidth(text))/2,baseline=y+g.getFontMetrics().getAscent();
        g.setColor(new Color(0,0,0,140));g.drawString(text,x+1,baseline+1);g.setColor(color);g.drawString(text,x,baseline);
    }
}
