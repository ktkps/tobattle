package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.client.booster.BoosterOpeningScene;
import com.ktkps.tobattle.client.render.CardBgGenerator;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.*;
import javax.imageio.metadata.IIOMetadataNode;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Production sky geometry and spring poses; diagnostic faces make turns/identity easy to inspect. */
public final class BoosterOpeningVisualAcceptance {
    private static final int W=960,H=540;
    private static void checkSky(com.ktkps.tobattle.client.render.StarfieldBackdrop sky){
        var collection=new com.ktkps.tobattle.client.render.StarfieldBackdrop(0);
        check(collection.entering(1_800_000_000L)&&!collection.entering(2_000_000_000L),"Collection lost its slow entrance");
        check(collection.contentOpacity(1_000_000_000L)==0,"Collection objects appear before the camera rises");
        check(collection.contentOpacity(1_400_000_000L)>.4f&&collection.contentOpacity(1_400_000_000L)<.6f,"Collection fade timing changed");
        check(collection.progress(1_000_000_000L)<1&&collection.progress(1_500_000_000L)==1,"Collection camera timing changed");
        check(sky.opacity(0)==0&&sky.opacity(2_000_000_000L)==1,"Sky must fade from world to opaque night");
        check(sky.pitch(0,20)==20&&sky.pitch(2_000_000_000L,20)==-78,"Entrance does not raise the camera");
        check(sky.contentOpacity(1_000_000_000L)==0,"Objects appear before the camera approaches the sky");
        check(sky.contentOpacity(1_400_000_000L)>.4f&&sky.contentOpacity(1_400_000_000L)<.6f,"Object fade has no midpoint");
        check(sky.contentOpacity(1_800_000_000L)==1,"Objects never finish appearing");
        check(sky.contentTransform(W,H,2_000_000_000L).equals(new org.joml.Matrix4f(),.0001f),"Entrance changes settled layout");
        check(sky.entering(0)&&!sky.entering(2_000_000_000L),"Entrance input gate never settles");
        float previousScale=0,previousAlpha=0;
        for(long time=0;time<=2_000_000_000L;time+=20_000_000L){
            var center=sky.contentTransform(W,H,time).transformPosition(new Vector3f(W*.5f,H*.5f,0));
            check(Math.abs(center.x-W*.5f)<.001f&&Math.abs(center.y-H*.5f)<.001f,"Objects slide instead of approaching from depth");
            float scale=sky.contentTransform(W,H,time).m00(),alpha=sky.contentOpacity(time);
            check(scale>=previousScale&&scale>=.90f&&scale<=1,"Depth approach reverses or overshoots");previousScale=scale;
            check(alpha>=previousAlpha,"Object fade reverses");previousAlpha=alpha;
        }
        float previous=0;
        for(long time=0;time<=2_000_000_000L;time+=20_000_000L){
            float opacity=sky.opacity(time);check(opacity>=previous,"Sky fade reverses");previous=opacity;
        }
        for(int[] size:new int[][]{{320,240},{960,540},{1920,1080}}){
            var first=sky.geometry(size[0],size[1],2_000_000_000L);var paused=sky.geometry(size[0],size[1],2_000_000_000L);
            var later=sky.geometry(size[0],size[1],12_000_000_000L);
            check(first.size()>30,"Not enough visible vanilla-style stars");
            for(int i=0;i<first.size();i++){
                check(java.util.Arrays.equals(first.get(i).xy(),paused.get(i).xy()),"Stars move without advancing time");
                for(float value:first.get(i).xy())check(Float.isFinite(value),"Invalid star projection");
            }
            check(!java.util.Arrays.equals(first.getFirst().xy(),later.getFirst().xy()),"Settled sky does not rotate");
        }
    }
    private static BufferedImage background(com.ktkps.tobattle.client.render.StarfieldBackdrop sky,long now){
        var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);var g=image.createGraphics();
        // Neutral world stand-in: the actual game world remains visible beneath the entrance fade.
        g.setColor(new Color(0x29323D));g.fillRect(0,0,W,H);
        int alpha=(int)(sky.opacity(now)*255);
        g.setPaint(new GradientPaint(0,0,new Color((alpha<<24)|0x080C17,true),0,H,new Color((alpha<<24)|0x020308,true)));g.fillRect(0,0,W,H);
        for(var quad:sky.geometry(W,H,now)){
            var path=new java.awt.geom.Path2D.Float();path.moveTo(quad.xy()[0],quad.xy()[1]);
            for(int i=1;i<4;i++)path.lineTo(quad.xy()[i*2],quad.xy()[i*2+1]);path.closePath();g.setColor(new Color(quad.color(),true));g.fill(path);
        }
        g.dispose();return image;
    }
    public static void main(String[] args)throws Exception{
        Path project=Path.of(args[0]),report=Path.of(args[1]);Files.createDirectories(report);
        check(glfwInit(),"Cannot initialize GLFW");glfwDefaultWindowHints();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Booster spring scene check",0,0);check(window!=0,"Cannot create hidden window");
        try{
            glfwMakeContextCurrent(window);GL.createCapabilities();
            var sky=new com.ktkps.tobattle.client.render.StarfieldBackdrop(0);
            checkSky(sky);
            ImageIO.write(background(sky,2_000_000_000L),"png",report.resolve("star-background.png").toFile());
            var content=com.ktkps.tobattle.content.MinecraftBattleContent.load(new PackResources(project.resolve("testing/fixtures")));
            BoosterSceneAcceptance.run(content);
            deckPreview(content,project,report);
            var receipt=BoosterAcceptance.receipt(content,5,false);
            String[] rarities={"common","rare","mythic","legendary","rare"};
            var previewCards=new java.util.ArrayList<com.ktkps.tobattle.booster.BoosterOpening.Card>();
            for(int i=0;i<5;i++){
                var card=receipt.cards().get(i);var face=card.face();var art=face.art();
                var previewArt=new com.ktkps.tobattle.core.Battle.Art(art.item(),art.entity(),rarities[i],art.seed(),art.finish(),art.foilSeed(),art.participant(),art.entityVisual());
                previewCards.add(new com.ktkps.tobattle.booster.BoosterOpening.Card(card.copy(),new com.ktkps.tobattle.core.Battle.Face(face.name(),face.description(),face.cost(),previewArt),card.stats()));
            }
            var scene=new BoosterOpeningScene(new com.ktkps.tobattle.booster.BoosterOpening.Receipt(receipt.token(),receipt.definition(),receipt.deck(),receipt.name(),previewCards,receipt.delivered()),0);
            var back=ImageIO.read(project.resolve("src/main/resources/assets/tobattle/textures/gui/card/card_back.png").toFile());
            var faces=new BufferedImage[5];for(int i=0;i<5;i++)faces[i]=face(i);
            var sheet=new BufferedImage(W*2,H*3,BufferedImage.TYPE_INT_RGB);var summary=sheet.createGraphics();
            int[] clicks={54,72,90,108,126},snapshots={34,113,144,150,158,168};int shot=0;
            var writer=ImageIO.getImageWritersByFormatName("gif").next();
            try(var out=ImageIO.createImageOutputStream(report.resolve("booster-springs.gif").toFile())){
                writer.setOutput(out);writer.prepareWriteSequence(null);
                for(int frame=0;frame<180;frame++){
                    long now=frame*40_000_000L;int hover=frame<30?-1:frame<55?0:frame<75?1:frame<91?2:frame<107?3:4;
                    var selected=hover<0?null:scene.cards().get(hover).pose();
                    double mx=selected==null?-100:selected.x()+selected.width()*.22*Math.sin(frame*.11),my=selected==null?-100:selected.y()-selected.height()*.18;
                    scene.update(W,H,mx,my,now);for(int i=0;i<5;i++)if(frame==clicks[i]){var p=scene.cards().get(i).pose();check(scene.click(p.x(),p.y(),now)==BoosterOpeningScene.Click.TURN,"Preview card did not turn");}
                    scene.takeEvents();
                    if(frame==145){scene.collect(now);scene.update(W,H,-100,-100,now);}
                    var picture=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);var base=picture.createGraphics();
                    base.setPaint(new GradientPaint(0,0,new Color(0x8099AE),0,H,new Color(0x52624A)));base.fillRect(0,0,W,H);base.dispose();
                    var layer=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);var g=layer.createGraphics();
                    var projection=new org.joml.Matrix4f().setPerspective((float)Math.toRadians(70),W/(float)H,.05f,100);
                    var plane=com.ktkps.tobattle.client.booster.BoosterWorldView.create(projection,new org.joml.Matrix4f(),new Quaternionf(),new Vector3f((float)Math.sin(frame*.12)*.025f,0,0),W,H,frame/25f,1);
                    var p0=project(plane,projection,0,0);var px=project(plane,projection,W,0);var py=project(plane,projection,0,H);
                    g.transform(new AffineTransform((px.x-p0.x)/W,(px.y-p0.y)/W,(py.x-p0.x)/H,(py.y-p0.y)/H,p0.x,p0.y));
                    for(var card:scene.visible())if(card.dealt()&&scene.faceUp(card,now)){
                        for(var quad:com.ktkps.tobattle.client.booster.BoosterRevealAccent.geometry(card.pose(),card.received().face().art().frame(),scene.revealAge(card,now),card.id().getLeastSignificantBits())){
                            var path=new java.awt.geom.Path2D.Float();path.moveTo(quad.xy()[0],quad.xy()[1]);for(int i=1;i<4;i++)path.lineTo(quad.xy()[i*2],quad.xy()[i*2+1]);path.closePath();g.setColor(new Color(quad.color(),true));g.fill(path);
                        }
                    }
                    for(var card:scene.visible())if(card.dealt()&&card.index()!=scene.hovered())drawCard(g,card.pose(),scene.faceUp(card,now)?faces[card.index()]:back);
                    if(scene.hovered()>=0){var card=scene.cards().get(scene.hovered());drawCard(g,card.pose(),scene.faceUp(card,now)?faces[card.index()]:back);}
                    g.dispose();
                    var composite=picture.createGraphics();composite.drawImage(layer,0,0,null);composite.dispose();
                    if(shot<snapshots.length&&frame==snapshots[shot]){summary.drawImage(picture,shot%2*W,shot/2*H,null);ImageIO.write(picture,"png",report.resolve("spring-stage-"+shot+".png").toFile());shot++;}
                    var gifFrame=new BufferedImage(640,360,BufferedImage.TYPE_INT_RGB);var export=gifFrame.createGraphics();export.drawImage(picture,0,0,640,360,null);export.dispose();
                    var metadata=writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(gifFrame),writer.getDefaultWriteParam());String format=metadata.getNativeMetadataFormatName();var root=(IIOMetadataNode)metadata.getAsTree(format);var control=(IIOMetadataNode)root.getElementsByTagName("GraphicControlExtension").item(0);control.setAttribute("delayTime","4");control.setAttribute("disposalMethod","none");
                    if(frame==0){var ext=new IIOMetadataNode("ApplicationExtensions");var loop=new IIOMetadataNode("ApplicationExtension");loop.setAttribute("applicationID","NETSCAPE");loop.setAttribute("authenticationCode","2.0");loop.setUserObject(new byte[]{1,0,0});ext.appendChild(loop);root.appendChild(ext);}metadata.setFromTree(format,root);writer.writeToSequence(new IIOImage(gifFrame,null,metadata),writer.getDefaultWriteParam());
                }
                writer.endWriteSequence();
            }finally{writer.dispose();summary.dispose();}
            ImageIO.write(sheet,"png",report.resolve("spring-scene-stages.png").toFile());
            check(scene.ready(7_200_000_000L)&&scene.collected(7_200_000_000L),"Preview never finishes collection");check(glGetError()==GL_NO_ERROR,"OpenGL error in new scene");
            System.out.println("PASS world opening: cursor ray projection, floating spring poses, five flips; collection-only slow star entrance");

        }finally{glfwDestroyWindow(window);glfwTerminate();}
    }
    private static void deckPreview(com.ktkps.tobattle.core.BattleContent content,Path project,Path report)throws Exception{
        var scene=new BoosterOpeningScene(BoosterAcceptance.receipt(content,20,true),0);
        var sheet=new BufferedImage(W*2,H*2,BufferedImage.TYPE_INT_RGB);var g=sheet.createGraphics();int stage=0;
        double time=0;
        for(int focus:new int[]{0,1,9,19}){
            BoosterSceneAcceptance.advance(scene,W,H,-100,-100,time,time+2,60);time+=2;
            scene.browse(focus-scene.focus(),(long)(time*1e9));BoosterSceneAcceptance.advance(scene,W,H,-100,-100,time,time+1,60);time+=1;
            var view=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);var paint=view.createGraphics();paint.setColor(new Color(0x34443E));paint.fillRect(0,0,W,H);
            var visible=new java.util.ArrayList<>(scene.drawable());visible.sort(java.util.Comparator.comparingDouble(scene::depth));
            for(var card:visible)drawCard(paint,card.pose(),face(card.index()));
            paint.setColor(Color.WHITE);paint.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,14));paint.drawString("DECK LAYOUT CHECK · "+(focus+1)+" / 20",20,26);paint.dispose();
            g.drawImage(view,stage%2*W,stage/2*H,null);stage++;
        }
        g.dispose();ImageIO.write(sheet,"png",report.resolve("deck-browse-stages.png").toFile());
    }
    private static org.joml.Vector2f project(com.ktkps.tobattle.client.booster.BoosterWorldView plane,org.joml.Matrix4f projection,float x,float y){
        var point=new Vector3f((x-W*.5f)*plane.unit(),(H*.5f-y)*plane.unit(),0);
        new org.joml.Matrix4f(projection).mul(plane.pose()).transformProject(point);
        return new org.joml.Vector2f((point.x+1)*W*.5f,(1-point.y)*H*.5f);
    }
    private static void drawCard(Graphics2D g,BoosterOpeningScene.Pose p,BufferedImage image){
        var q=new Quaternionf().rotateZ((float)Math.toRadians(p.angle())).rotateX((float)Math.toRadians(p.tiltX())).rotateY((float)Math.toRadians(p.tiltY()));var x=new Vector3f(1,0,0).rotate(q);var y=new Vector3f(0,1,0).rotate(q);
        var transform=new AffineTransform(x.x*p.printWidth()/image.getWidth(),x.y*p.printWidth()/image.getWidth(),y.x*p.height()/image.getHeight(),y.y*p.height()/image.getHeight(),p.x(),p.y());transform.translate(-image.getWidth()*.5,-image.getHeight()*.5);g.drawImage(image,transform,null);
    }
    private static BufferedImage face(int index){
        var image=new BufferedImage(144,200,BufferedImage.TYPE_INT_ARGB);var g=image.createGraphics();
        try(var bg=CardBgGenerator.generate("spring-preview-"+index)){for(int y=0;y<200;y++)for(int x=0;x<144;x++){int c=bg.getPixelRGBA(x,y);image.setRGB(x,y,(c&0xff00ff00)|((c&255)<<16)|((c>>>16)&255));}}
        g.setColor(new Color(0xDCE3E1));g.setStroke(new BasicStroke(3));g.drawRoundRect(2,2,139,195,10,10);g.setColor(new Color(0x15202F));g.fillRect(7,130,130,63);g.setColor(new Color(0xE9E5DA));g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,14));g.drawString("CARD "+(index+1),39,148);g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,9));g.drawString("motion reference plate",21,170);g.drawString("ToBattle",52,185);g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,64));g.drawString(""+(index+1),53,93);g.dispose();return image;
    }
}

