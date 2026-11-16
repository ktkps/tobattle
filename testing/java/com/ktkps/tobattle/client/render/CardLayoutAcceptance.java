package com.ktkps.tobattle.client.render;

import com.google.gson.JsonParser;
import com.ktkps.tobattle.core.*;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.zip.ZipFile;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Uses production panel geometry and vanilla bitmap cells; an offline layout probe, not a game screenshot. */
public final class CardLayoutAcceptance {
    private record Glyph(BufferedImage image,float advance,float scale) {}
    private static final Map<Integer,Glyph> GLYPHS=new HashMap<>();
    private CardLayoutAcceptance() {}

    public static void run(Path project,Path report)throws Exception {
        var rarityPrints=CardRarityEmblemAcceptance.run(project,report);
        loadGlyphs(project);statChecks();numberAlignment();
        var all=new BufferedImage(432*8,600*5,BufferedImage.TYPE_INT_ARGB);
        var sheet=all.createGraphics();int row=0;
        for(var type:CardDefinition.Type.values()){
            int column=0;var pair=new BufferedImage(864,600,BufferedImage.TYPE_INT_ARGB);var pairGraphics=pair.createGraphics();
            for(var print:CardComposition.Layout.values()){
                check(print.titleStyle().getFont().equals(net.minecraft.network.chat.Style.DEFAULT_FONT)&&Boolean.TRUE.equals(print.titleStyle().isBold()),"Card title no longer uses the standard bold font");
                var ordinary=CardComposition.Layout.STANDARD;
                equal(ordinary.titleTop,print.titleTop);equal(ordinary.titleCenter,print.titleCenter);
                equal(ordinary.descriptionTop,print.descriptionTop);equal(ordinary.typeTop,print.typeTop);
                for(var stat:CardComposition.resources(stats(type,false,12))){
                    check(stat.bounds().y()+stat.bounds().height()<print.titleTop,"A resource overlaps the nameplate");
                    check(stat.contains(stat.x(),stat.y()),"Resource hint misses its number");
                    check(!stat.contains(stat.bounds().x()+.25f,stat.bounds().y()+.25f),"Resource hint includes an empty corner");
                }
                check(print.titleTop+22<=print.descriptionTop,"Description overlaps nameplate socket");
                check(print.descriptionBottom<print.typeTop,"Rules overlap type caption");
                check(print.titleTop+print.titleHeight<=print.descriptionTop,"Description overlaps title");
                check(print.descriptionBottom-print.descriptionTop>=32,"Description lost available height");
                check(print.typeTop>print.descriptionBottom||print.typeTop+7<=print.descriptionTop,"Rules overlap type");
                check(print.typeBounds().contains(72,print.typeTop+5),"Inspector does not follow the finish layout");
                for(var rarity:CardComposition.Rarity.values()){
                    var card=probe(type,rarity,print,rarityPrints.get(rarity));
                    sheet.drawImage(card,column++*432,row*600,null);
                    if(rarity==CardComposition.Rarity.RARE)pairGraphics.drawImage(card,print.ordinal()*432,0,null);
                }
            }
            pairGraphics.dispose();ImageIO.write(pair,"png",report.resolve("layout-"+type.name().toLowerCase(Locale.ROOT)+".png").toFile());row++;
        }
        sheet.dispose();ImageIO.write(all,"png",report.resolve("card-layout-tiers.png").toFile());
        System.out.println("PASS card layouts: both finishes share ordinary composition; five types/four tiers, classic resource diamonds, plain type captions, stepped crystal settings and matching inspector regions");
    }
    private static void statChecks(){
        for(var type:CardDefinition.Type.values()){
            var current=stats(type,false,12);
            var badges=CardComposition.resources(current);
            for(var print:CardComposition.Layout.values()){
                var mask=new BufferedImage(144,200,BufferedImage.TYPE_INT_ARGB);
                var graphics=mask.createGraphics();
                try{
                    CardComposition.paintPanels((l,t,r,b,c)->{
                        graphics.setColor(new Color(c,true));graphics.fillRect(l,t,r-l,b-t);
                    },type,current,print);
                }finally{graphics.dispose();}
                for(var badge:badges){
                    int expected=badge.stat()==CardComposition.Stat.ATTACK?0xFF38261B:0xFF17232D;
                    equal(expected,mask.getRGB(badge.x(),badge.y()));
                }
                for(int y=80;y<122;y++)for(int x=4;x<140;x++){
                    int owners=0;for(var badge:badges)if(badge.contains(x+.5,y+.5))owners++;
                    check(owners<=1,"Statistic hover regions overlap");
                }
                for(int y=print.descriptionTop;y<print.descriptionBottom;y++)for(int x=10;x<134;x++)check(mask.getRGB(x,y)>>>24>=240,"Rules field has an exposed gap");
                equal(mask.getRGB(72,print.descriptionBottom+1),mask.getRGB(72,191));
                for(int y=4;y<30;y++)for(int x=4;x<30;x++)equal(0,mask.getRGB(x,y));

            }
        }
        for(var type:new CardDefinition.Type[]{CardDefinition.Type.CREATURE,CardDefinition.Type.ITEM}){
            var plain=new Battle.Stats(type,3,12,12,5,5,false,false,0,false,1,Battle.BuildingSlot.NONE,false,Set.of(),0,0);
            var pair=CardComposition.resources(plain);equal(2,pair.size());
            equal(CardComposition.Stat.ATTACK,pair.getFirst().stat());
            equal(type==CardDefinition.Type.CREATURE?CardComposition.Stat.HEALTH:CardComposition.Stat.DURABILITY,pair.getLast().stat());
            equal(pair.getFirst().y(),pair.getLast().y());check(pair.getFirst().x()<pair.getLast().x(),"Main pair lost ordinary positions");
        }
        equal(1,CardComposition.resources(stats(CardDefinition.Type.STRUCTURE,false,12)).size());
        equal(0,CardComposition.resources(stats(CardDefinition.Type.SPELL,false,12)).size());
        check(CardComposition.resources(stats(CardDefinition.Type.CREATURE,false,12)).stream().anyMatch(b->b.stat()==CardComposition.Stat.ARMOR),"Armour disappeared");
        System.out.println("PASS shared card finish geometry: attack/health, attack/durability, single durability, armour, no spell stats, classic frames, plain cost, finish-independent rarity and disjoint inspector regions");
    }
    private static void numberAlignment(){
        for(float scale:new float[]{.6f,1.1f,1.35f,2f})for(String value:new String[]{"0","1","8","12","100"}){
            var image=new BufferedImage(256,160,BufferedImage.TYPE_INT_ARGB);var graphics=image.createGraphics();
            try{graphics.scale(4,4);draw(graphics,value,32,CardComposition.numberTop(20,scale),scale,false,0xFFFFFFFF);}finally{graphics.dispose();}
            int top=image.getHeight(),bottom=-1;
            for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)if(image.getRGB(x,y)>>>24>0){top=Math.min(top,y);bottom=Math.max(bottom,y);}
            check(bottom>=top&&Math.abs((top+bottom+1)/8f-20)<=.25f,"Digit ink is not vertically centred: "+value+"/"+scale);
        }
        System.out.println("PASS number alignment: actual vanilla digit ink stays centred at four scales for one/two/three digit values");
    }
    private static Battle.Stats stats(CardDefinition.Type type,boolean ranged,int health){
        return new Battle.Stats(type,3,health,12,5,5,false,false,type==CardDefinition.Type.HERO?1:0,false,1,Battle.BuildingSlot.NONE,false,ranged?Set.of(CardDefinition.RANGED_ATTACK_TAG):Set.of(),0,type==CardDefinition.Type.HERO||type==CardDefinition.Type.CREATURE?4:0);
    }

    private static BufferedImage probe(CardDefinition.Type type,CardComposition.Rarity rarity,CardComposition.Layout print,BufferedImage rarityPrint)throws Exception {
        var image=new BufferedImage(432,600,BufferedImage.TYPE_INT_ARGB);var g=image.createGraphics();
        g.scale(3,3);
        try(var background=CardBgGenerator.generate(type,3)) {
            var pixels=new BufferedImage(144,200,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<200;y++)for(int x=0;x<144;x++){
                int c=background.getPixelRGBA(x,y);pixels.setRGB(x,y,(c&0xFF00FF00)|((c&255)<<16)|((c>>>16)&255));
            }
            if(print==CardComposition.Layout.COLLECTIBLE){
                for(int y=0;y<200;y++)for(int x=0;x<144;x++)pixels.setRGB(x,y,CardFoilArtReference.sample(type,3,2,(x+.5f)/144,(y+.5f)/200).color());
            }
            g.drawImage(pixels,0,0,null);
        }
        // A neutral silhouette reserves the production art area without pretending to render an entity.
        g.setColor(new Color(15,25,34,100));g.fillOval(35,28,74,71);
        var stats=new Battle.Stats(type,3,12,12,5,5,false,false,0,false,1,Battle.BuildingSlot.NONE,false,Set.of(),0,0);
        CardComposition.Fill ink=(left,top,right,bottom,color)->{g.setColor(new Color(color,true));g.fillRect(left,top,right-left,bottom-top);};

        String title=switch(type){case HERO->"Хранитель";case CREATURE->"Разоритель";case ITEM->"Учебный клинок";case STRUCTURE->"Алтарь душ";case SPELL->"Малое благословение";};
        String description=switch(type){case HERO->"При жертве: +1 к максимальной энергии.";case CREATURE->"Скорость. Наносит двойной урон строениям.";case ITEM->"Позволяет герою атаковать.";case STRUCTURE->"Когда умирает существо противника, вы получаете копию этой карты в руку.";case SPELL->"Выбранное союзное существо получает +1 к силе.";};
        var titlePlan=wrap(title,print.titleTop,print.titleHeight,print.titleWidth,print.titleScale,true);
        CardComposition.paintPanels(ink,type,stats,print);
        g.setColor(new Color(CardRimRenderer.PRINT_EDGE,true));g.setStroke(new BasicStroke(1.25f));g.drawRoundRect(1,1,141,197,14,14);
        drawWrapped(g,titlePlan,print.titleCenter,true,print.titleColor());
        drawWrapped(g,wrap(description,print.descriptionTop,print.descriptionBottom-print.descriptionTop,print.descriptionWidth,.85f,false),72,false,print.bodyColor());
        String label=switch(type){case HERO->"Герой";case CREATURE->"Существо";case ITEM->"Оружие";case STRUCTURE->"Постройка";case SPELL->"Чары";};
        CardComposition.typeDecoration(ink,Math.min(print.typeWidth,width(label,false)*print.typeScale),print);
        draw(g,label,72,print.typeTextTop(),Math.min(print.typeScale,print.typeWidth/width(label,false)),false,print.typeColor());
        g.drawImage(rarityPrint,0,0,144,200,null);
        draw(g,"3",16,CardComposition.numberTop(16,2f),2f,false,0xFFFFFFFF);
        for(var badge:CardComposition.resources(stats)){
            String value=switch(badge.stat()){case ATTACK->"3";case HEALTH->"12";case DURABILITY->type==CardDefinition.Type.STRUCTURE?"12":"5";case ARMOR->"4";};
            draw(g,value,badge.x(),CardComposition.numberTop(badge.y(),badge.scale()),badge.scale(),false,0xFFFFFFFF);
        }
        g.dispose();return image;
    }

    private record Wrapped(List<String> lines,float scale,float top){}
    private static Wrapped wrap(String text,float top,float height,int width,float maximum,boolean bold){
        float scale=maximum;List<String> lines;
        while(true){
            var list=new ArrayList<String>();String line="";
            for(String word:text.split(" ")){
                String candidate=line.isEmpty()?word:line+" "+word;
                if(!line.isEmpty()&&width(candidate,bold)*scale>width){list.add(line);line=word;}else line=candidate;
            }
            if(!line.isEmpty())list.add(line);lines=list;
            boolean wide=false;for(String textLine:lines)if(width(textLine,bold)*scale>width)wide=true;
            if(lines.size()*10*scale<=height&&!wide||scale<=.6f)break;scale=Math.max(.6f,scale-.025f);
        }
        return new Wrapped(lines,scale,top+(height-lines.size()*10*scale)/2);
    }
    private static void drawWrapped(Graphics2D g,Wrapped plan,float center,boolean bold,int color){
        for(int i=0;i<plan.lines().size();i++)draw(g,plan.lines().get(i),center,plan.top()+i*10*plan.scale(),plan.scale(),bold,color);
    }
    private static float width(String text,boolean bold) {
        float width=0;for(int cp:text.codePoints().toArray())width+=cp==32?4:GLYPHS.get(cp).advance()+(bold?1:0);return width;
    }
    private static void draw(Graphics2D g,String text,float center,float top,float scale,boolean bold,int color) {
        float x=center-width(text,bold)*scale/2;
        for(int cp:text.codePoints().toArray()) {
            if(cp==32){x+=4*scale;continue;}
            var glyph=GLYPHS.get(cp);check(glyph!=null,"Missing probe glyph "+cp);
            for(int py=0;py<glyph.image().getHeight();py++)for(int px=0;px<glyph.image().getWidth();px++) {
                int alpha=glyph.image().getRGB(px,py)>>>24;if(alpha==0)continue;
                g.setColor(new Color((color&0xFFFFFF)|((alpha*(color>>>24)/255)<<24),true));
                float unit=glyph.scale()*scale;
                g.fill(new Rectangle2D.Float(x+px*unit,top+py*unit,unit+(bold?scale:0),unit));
            }
            x+=(glyph.advance()+(bold?1:0))*scale;
        }
    }
    private static void loadGlyphs(Path project)throws Exception {
        GLYPHS.clear();
        try(var zip=new ZipFile(project.resolve("build/moddev/artifacts/neoforge-21.1.228-client-extra-aka-minecraft-resources.jar").toFile())) {
            var json=JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("assets/minecraft/font/include/default.json")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(var entry:json.getAsJsonArray("providers")) {
                var p=entry.getAsJsonObject();if(!p.get("type").getAsString().equals("bitmap"))continue;
                String file=p.get("file").getAsString().replace("minecraft:","assets/minecraft/textures/");
                var source=ImageIO.read(zip.getInputStream(zip.getEntry(file)));var rows=p.getAsJsonArray("chars");
                int columns=rows.get(0).getAsString().codePointCount(0,rows.get(0).getAsString().length());
                int w=source.getWidth()/columns,h=source.getHeight()/rows.size();float scale=(p.has("height")?p.get("height").getAsFloat():8)/h;
                for(int row=0;row<rows.size();row++) {
                    int[] points=rows.get(row).getAsString().codePoints().toArray();
                    for(int column=0;column<points.length;column++) {
                        int cp=points[column];if(cp==0||GLYPHS.containsKey(cp))continue;
                        var cell=source.getSubimage(column*w,row*h,w,h);int max=0;
                        for(int y=0;y<h;y++)for(int x=0;x<w;x++)if((cell.getRGB(x,y)>>>24)>0)max=Math.max(max,x+1);
                        GLYPHS.put(cp,new Glyph(cell,max*scale+1,scale));
                    }
                }
            }
        }
    }
}
