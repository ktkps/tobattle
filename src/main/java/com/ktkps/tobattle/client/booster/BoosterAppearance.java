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
    public record Print(ResourceLocation color,ResourceLocation mask,ResourceLocation background) {}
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
        var manager=Minecraft.getInstance().getTextureManager();manager.release(print.color());manager.release(print.mask());manager.release(print.background());BoosterFoilRenderer.release(print);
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
        var definition=definitions.get(key);
        var style=definition==null?new BoosterDefinition.Style("#152643","#D9E6F0",key):definition.style();
        var sheet=wrapperBackground(style);
        var backgroundLocation=ResourceLocation.fromNamespaceAndPath("tobattle","generated/booster_background/"+key.replace(':','/'));
        var background=nativeImage(sheet);
        var mask=wrapperMask(style.ornament());
        paintFront(definition,key,sheet.getSubimage(BoosterWrapLayout.FRONT_X,0,288,400),mask.getSubimage(BoosterWrapLayout.FRONT_X,0,288,400));
        var reverse=new BufferedImage(288,400,BufferedImage.TYPE_INT_ARGB);
        var reverseMask=new BufferedImage(288,400,BufferedImage.TYPE_INT_ARGB);
        var rear=reverse.createGraphics();
        try{
            rear.drawImage(sheet,0,0,144,400,BoosterWrapLayout.REAR_LEFT_X,0,640,400,null);
            rear.drawImage(sheet,144,0,288,400,0,0,144,400,null);
        }finally{rear.dispose();}
        var maskGraphics=reverseMask.createGraphics();try{
            maskGraphics.drawImage(mask,0,0,144,400,BoosterWrapLayout.REAR_LEFT_X,0,640,400,null);
            maskGraphics.drawImage(mask,144,0,288,400,0,0,144,400,null);
        }finally{maskGraphics.dispose();}
        paintBack(definition,key,reverse,reverseMask);
        maskGraphics=mask.createGraphics();try{
            maskGraphics.setComposite(AlphaComposite.Src);
            maskGraphics.drawImage(reverseMask,BoosterWrapLayout.REAR_LEFT_X,0,640,400,0,0,144,400,null);
            maskGraphics.drawImage(reverseMask,0,0,144,400,144,0,288,400,null);
        }finally{maskGraphics.dispose();}
        var composite=sheet.createGraphics();
        try{
            composite.drawImage(reverse,BoosterWrapLayout.REAR_LEFT_X,0,640,400,0,0,144,400,null);
            composite.drawImage(reverse,0,0,144,400,144,0,288,400,null);
        }finally{composite.dispose();}
        var manager=Minecraft.getInstance().getTextureManager();
        try{
            manager.register(backgroundLocation,new DynamicTexture(background));
            manager.register(location,new DynamicTexture(nativeImage(sheet)));
            manager.register(maskLocation,new DynamicTexture(nativeImage(mask)));
        }catch(RuntimeException error){manager.release(location);manager.release(maskLocation);manager.release(backgroundLocation);throw error;}
        var result=new Print(location,maskLocation,backgroundLocation);TEXTURES.put(key,result);return result;
    }
    static BufferedImage wrapperBackground(BoosterDefinition.Style style){
        var image=new BufferedImage(BoosterWrapLayout.WIDTH,400,BufferedImage.TYPE_INT_ARGB);
        Color background=Color.decode(style.background()),accent=Color.decode(style.accent());
        try(var generated=CardBgGenerator.generate(style.pattern(),BoosterWrapLayout.WIDTH/2)){
            for(int y=0;y<400;y++)for(int x=0;x<image.getWidth();x++){
                int raw=generated.getPixelRGBA(x/2,y/2);
                image.setRGB(x,y,new Color((background.getRed()*3+(raw&255))/4,(background.getGreen()*3+((raw>>8)&255))/4,(background.getBlue()*3+((raw>>16)&255))/4).getRGB());
            }
        }
        var g=image.createGraphics();try{
            g.setPaint(new RadialGradientPaint(320,199,143,new float[]{0,1},new Color[]{new Color(accent.getRed(),accent.getGreen(),accent.getBlue(),70),new Color(0,0,0,0)}));
            g.fillRect(0,0,640,400);
            g.setPaint(new GradientPaint(0,331,new Color(3,8,18,0),0,377,new Color(3,8,18,205)));
            g.fillRect(0,331,640,69);
        }finally{g.dispose();}
        return image;
    }
    static BufferedImage wrapperMask(BoosterDefinition.Ornament ornament){
        var mask=new BufferedImage(BoosterWrapLayout.WIDTH,BoosterWrapLayout.HEIGHT,BufferedImage.TYPE_INT_ARGB);
        if(ornament!=null)ornament(mask,ornament);
        return mask;
    }
    private static void paintFront(BoosterDefinition definition,String id,BufferedImage image,BufferedImage mask){
        int width=288,height=400;
        var foreground=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        var g=foreground.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            var style=definition==null?new BoosterDefinition.Style("#152643","#D9E6F0",id):definition.style();
            Color accent=Color.decode(style.accent());
            var layout=style.layout();
            var art=com.ktkps.tobattle.client.render.BoosterSubjectArt.capture(style.subject());
            if(art!=null){
                art=trim(art);
                if(style.subject().effect().startsWith("split_")){
                    var secondary=style.subject().secondary()==null?art:com.ktkps.tobattle.client.render.BoosterSubjectArt.capture(new BoosterDefinition.Subject("entity",style.subject().secondary(),style.subject().secondaryPose(),"none"));
                    collage(g,art,secondary==null?art:secondary,mask,accent,layout.artY(),style.subject().effect().equals("split_sepia_holo"));
                }
                else subject(g,art,accent,layout.artY());
            }
            headline(g,"TOBATTLE!",layout.logoY(),43,layout.logoAngle(),accent,267);
            var names=style.editionName();
            String title=names.isEmpty()?(definition==null?id:definition.title(language)):names.getOrDefault(language,names.getOrDefault("en_us",names.values().stream().sorted().findFirst().orElse(id)));
            edition(g,title.toUpperCase(Locale.ROOT),new Color(0xEBC47A),layout.editionY(),layout.editionAngle());
            String contents=contentsLabel(definition,language).getString();
            label(g,contents,326,17,accent,260);
            try(var input=Minecraft.getInstance().getResourceManager().getResourceOrThrow(ResourceLocation.withDefaultNamespace("textures/item/shears.png")).open()){
                tearMark(foreground,javax.imageio.ImageIO.read(input));
            }catch(java.io.IOException error){throw new java.io.UncheckedIOException("Cannot read Minecraft shears sprite",error);}
        }finally{g.dispose();}
        suppressOrnament(mask,foreground);
        var composite=image.createGraphics();try{composite.drawImage(foreground,0,0,null);}finally{composite.dispose();}
    }
    /** Ink on the wrapper itself, centred on the same model point as the grab area. */
    static void tearMark(BufferedImage foreground,BufferedImage shears){
        int x=Math.round(BoosterWrapLayout.FACE_WIDTH*BoosterWrapLayout.TEAR_MARK_U);
        int y=Math.round(BoosterWrapLayout.HEIGHT*(.46f-BoosterModel.TEAR_Y)/.92f);
        var g=foreground.createGraphics();try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(shears,x-8,y-8,16,16,null);
            var dashes=new java.awt.geom.Path2D.Float();
            for(int dash=x+18;dash<BoosterWrapLayout.FACE_WIDTH-10;dash+=10){dashes.moveTo(dash,y);dashes.lineTo(dash+5,y);}
            for(int pass=0;pass<2;pass++){
                g.setColor(new Color(pass==0?0xB0101822:0xCFEFE7CF,true));
                g.setStroke(new BasicStroke(pass==0?3:1,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.draw(dashes);
            }
        }finally{g.dispose();}
    }
    /** Reverse print uses the wrapper palette and public product metadata. */
    private static void paintBack(BoosterDefinition definition,String id,BufferedImage image,BufferedImage mask){
        long brightness=0;
        for(int y=0;y<400;y++)for(int x=0;x<288;x++){
            int raw=image.getRGB(x,y);
            brightness+=((raw>>16)&255)*299+((raw>>8)&255)*587+(raw&255)*114;
        }
        Color ink=brightness/(288L*400*1000)<140?new Color(245,245,238):new Color(20,25,27);
        var print=new BufferedImage(288,400,BufferedImage.TYPE_INT_ARGB);
        var g=print.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            // The back is read with the pack turned sideways, as on a physical wrapper.
            var panel=(Graphics2D)g.create();
            try{
                panel.translate(0,400);panel.rotate(-Math.PI/2);
                boolean deck=definition!=null&&definition.deck()!=null;
                panel.setColor(ink);panel.setFont(new Font(Font.SANS_SERIF,Font.BOLD,18));
                panel.drawString("TOBATTLE!",26,42);
                panel.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,8));
                String category=Component.translatable("booster.tobattle.back.cards_type").getString().toUpperCase(Locale.ROOT);
                panel.drawString(category,374-panel.getFontMetrics().stringWidth(category),40);
                panel.setFont(new Font(Font.SANS_SERIF,Font.BOLD,13));
                String title=definition==null?Component.translatable("item.tobattle.booster").getString():definition.title(language);
                fitted(panel,title.toUpperCase(Locale.ROOT),26,63,348,2);
                panel.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,9));
                String description=definition==null?"":definition.description(language);
                if(description.isEmpty())description=Component.translatable(definition!=null&&definition.deck()!=null?"booster.tobattle.back.deck_description":"booster.tobattle.back.pack_description").getString();
                fitted(panel,description,26,88,348,4);
                // The folded fin occupies y=137..154 in this reading orientation.
                // Both halves have their own print hierarchy, with no text on the fold.
                panel.setFont(new Font(Font.SANS_SERIF,Font.BOLD,8));
                panel.drawString(Component.translatable("booster.tobattle.back.contents").getString(),26,175);
                panel.setFont(new Font(Font.SANS_SERIF,Font.BOLD,12));
                String kind=deck?Component.translatable("booster.tobattle.deck").getString():contentsLabel(definition,language).getString();
                fitted(panel,kind,26,191,208,1);
                panel.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,8));
                if(definition!=null&&definition.cards()!=null){
                    StringBuilder guarantees=new StringBuilder();
                    for(var guarantee:definition.guarantees()){
                        String rarity=Component.translatable("booster.tobattle.back.rarity."+guarantee.rarity()).getString();
                        if(!guarantees.isEmpty())guarantees.append(" · ");
                        guarantees.append(guarantee.count()).append(" × ").append(rarity);
                    }
                    if(!guarantees.isEmpty()){
                        fitted(panel,Component.translatable("booster.tobattle.back.guarantee_line",guarantees.toString()).getString(),26,205,208,2);
                    }
                }else if(deck){
                    fitted(panel,Component.translatable("booster.tobattle.back.fixed").getString(),26,205,208,2);
                }
                if(definition!=null&&definition.holographicChance()>0){
                    String percent=java.math.BigDecimal.valueOf(definition.holographicChance()).movePointRight(2).stripTrailingZeros().toPlainString();
                    fitted(panel,Component.translatable("booster.tobattle.back.foil",percent).getString(),26,226,208,2);
                }
                panel.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,7));
                fitted(panel,Component.translatable(deck?"booster.tobattle.back.deck_notice":"booster.tobattle.back.random_notice").getString(),26,242,208,3);
                panel.setFont(new Font(Font.SANS_SERIF,Font.BOLD,9));
                fitted(panel,Component.translatable("booster.tobattle.back.play_heading").getString(),250,175,124,2);
                panel.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,8));
                fitted(panel,Component.translatable("booster.tobattle.back.play").getString(),250,198,124,3);
                String code=String.format(Locale.ROOT,"%08X",id.hashCode());
                barcode(panel,code,250,228);
                panel.setFont(new Font(Font.MONOSPACED,Font.PLAIN,7));
                panel.drawString("TB / "+code,250,259);
                panel.setFont(new Font(Font.MONOSPACED,Font.PLAIN,7));
                fitted(panel,id+" · "+language.toUpperCase(Locale.ROOT),26,269,348,1);
            }finally{panel.dispose();}

        }finally{g.dispose();}
        // A thin contrasting keyline follows only the glyphs, never covering the wrapper.
        int outline=ink.getRed()>128?0xc0000000:0xc0ffffff;
        for(int y=1;y<399;y++)for(int x=1;x<287;x++){
            if((print.getRGB(x,y)>>>24)==0&&((print.getRGB(x-1,y)>>>24)!=0||(print.getRGB(x+1,y)>>>24)!=0||(print.getRGB(x,y-1)>>>24)!=0||(print.getRGB(x,y+1)>>>24)!=0)){
                int base=image.getRGB(x,y),a=(outline>>>24),inv=255-a;
                int r=(((outline>>16)&255)*a+((base>>16)&255)*inv)/255;
                int green=(((outline>>8)&255)*a+((base>>8)&255)*inv)/255;
                int b=((outline&255)*a+(base&255)*inv)/255;
                image.setRGB(x,y,0xff000000|(r<<16)|(green<<8)|b);
                mask.setRGB(x,y,(mask.getRGB(x,y)&0xffff0000)|255);
            }
        }
        suppressOrnament(mask,print);
        var composite=image.createGraphics();try{composite.drawImage(print,0,0,null);}finally{composite.dispose();}
    }
    private static void fitted(Graphics2D g,String text,int x,int y,int width,int maxLines){
        Font original=g.getFont();java.util.List<String> lines;
        int size=original.getSize();
        do{
            g.setFont(original.deriveFont((float)size));
            lines=printLines(g,text,width);
            if(lines.size()<=maxLines||size<=7)break;
            size--;
        }while(true);
        if(lines.size()>maxLines){
            lines=new ArrayList<>(lines.subList(0,maxLines));
            String last=lines.get(maxLines-1);
            while(!last.isEmpty()&&g.getFontMetrics().stringWidth(last+"…")>width)last=last.substring(0,last.length()-1);
            lines.set(maxLines-1,last.stripTrailing()+"…");
        }
        int step=size+2;
        for(String line:lines){g.drawString(line,x,y);y+=step;}
        g.setFont(original);
    }
    /** Internal pack reference in Code 39, not a retail EAN or production batch. */
    private static void barcode(Graphics2D g,String code,int x,int y){
        String[] patterns={"nnnwwnwnn","wnnwnnnnw","nnwwnnnnw","wnwwnnnnn","nnnwwnnnw","wnnwwnnnn","nnwwwnnnn","nnnwnnwnw","wnnwnnwnn","nnwwnnwnn","wnnnnwnnw","nnwnnwnnw","wnwnnwnnn","nnnnwwnnw","wnnnwwnnn","nnwnwwnnn"};
        var bars=(Graphics2D)g.create();
        try{
            bars.translate(x,y);bars.scale(.85,1);
            int cursor=0;String data="*"+code+"*";
            for(char c:data.toCharArray()){
                String pattern=c=='*'?"nwnnwnwnn":patterns[Character.digit(c,16)];
                for(int j=0;j<9;j++){int w=pattern.charAt(j)=='w'?2:1;if((j&1)==0)bars.fillRect(cursor,0,w,21);cursor+=w;}
                cursor++;
            }
        }finally{bars.dispose();}
    }
    private static java.util.List<String> printLines(Graphics2D g,String text,int width){
        var lines=new ArrayList<String>();String remaining=text.trim();
        while(!remaining.isEmpty()){
            int count=remaining.length();while(count>1&&g.getFontMetrics().stringWidth(remaining.substring(0,count))>width)count--;
            if(count<remaining.length()){int space=remaining.lastIndexOf(' ',count);if(space>0)count=space;}
            lines.add(remaining.substring(0,count));remaining=remaining.substring(count).trim();
        }
        return lines;
    }
    /** Fixed contents use the localized booster title; random contents retain their card count. */
    public static Component contentsLabel(BoosterDefinition definition,String language){
        if(definition!=null&&definition.deck()!=null)return Component.literal(definition.title(language));
        return Component.translatable("booster.tobattle.cards",definition==null?"?":definition.cards());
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
            g.setClip(0,20,mask.getWidth(),360);g.rotate(Math.toRadians(ornament.angle()),320,200);
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,10));g.setColor(new Color(0,255,0));
            String text=ornament.localized(language);int step=g.getFontMetrics().stringWidth(text)+16,row=0;
            for(int y=-400;y<800;y+=20,row++)for(int x=-500+(row%2)*step/2;x<mask.getWidth()+500;x+=step)g.drawString(text,x,y);
        }finally{g.dispose();}
    }
    static void suppressOrnament(BufferedImage mask,BufferedImage foreground){
        for(int y=0;y<mask.getHeight();y++)for(int x=0;x<mask.getWidth();x++){
            int ink=foreground.getRGB(x,y)>>>24;if(ink==0)continue;
            int raw=mask.getRGB(x,y),green=((raw>>8)&255)*(255-ink)/255;
            // Green is the background ornament; red belongs to independent art foil.
            mask.setRGB(x,y,(raw&0xffff0000)|(green<<8)|Math.max(raw&255,ink));
        }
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
