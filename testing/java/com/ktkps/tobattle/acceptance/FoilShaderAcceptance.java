package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.client.render.CardFoilArtReference;
import com.ktkps.tobattle.client.render.CardInspectionPose;
import com.ktkps.tobattle.client.render.CardStockGeometry;
import com.ktkps.tobattle.client.render.CardTextLayout;
import com.ktkps.tobattle.client.render.CardFoilRenderer;
import com.ktkps.tobattle.core.CardDefinition;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Optional GPU check: compiles and draws the actual shader in a hidden OpenGL context. No game is started. */
public final class FoilShaderAcceptance {
    private static final int W=432,H=600;
    public static void main(String[] args) throws Exception {
        Path project=Path.of(args[0]),report=Path.of(args[1]);Files.createDirectories(report);
        com.ktkps.tobattle.client.render.CardArtStageAcceptance.run();
        com.ktkps.tobattle.client.render.CardArtAnimationAcceptance.run();
        com.ktkps.tobattle.client.render.CardRenderBudgetAcceptance.run(report);
        com.ktkps.tobattle.client.render.StaticCardMaterialAcceptance.run();
        stockCheck();
        check(glfwInit(),"Cannot initialize GLFW");
        glfwDefaultWindowHints();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"ToBattle foil shader check",0,0);
        check(window!=0,"Cannot create hidden OpenGL 3.2 context");
        try {
            glfwMakeContextCurrent(window);GL.createCapabilities();
            com.ktkps.tobattle.client.render.CardRenderStateAcceptance.run();
            com.ktkps.tobattle.client.render.CardGlyphCacheAcceptance.run();
            com.ktkps.tobattle.client.render.CardArtBakeAcceptance.run(project);
            com.ktkps.tobattle.client.render.CardLayoutAcceptance.run(project,report);
            var source=project.resolve("src/main/resources/assets/tobattle/shaders/core");
            int vertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("card_foil.vsh")));
            int fragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(source,"card_foil.fsh"));
            int boosterVertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("booster_foil.vsh")));
            int boosterFragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(source,"booster_foil.fsh"));
            int boosterProgram=glCreateProgram();glAttachShader(boosterProgram,boosterVertex);glAttachShader(boosterProgram,boosterFragment);
            glLinkProgram(boosterProgram);check(glGetProgrami(boosterProgram,GL_LINK_STATUS)!=0,glGetProgramInfoLog(boosterProgram));
            BoosterMaterialAcceptance.run(boosterProgram,report);
            glDeleteProgram(boosterProgram);glDeleteShader(boosterVertex);glDeleteShader(boosterFragment);
            int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
            glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
            glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));
            glUseProgram(program);
            var matrix=MemoryUtil.memAllocFloat(16);
            try {
                new Matrix4f().get(matrix);glUniformMatrix4fv(uniform(program,"ModelViewMat"),false,matrix);
                new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(uniform(program,"ProjMat"),false,matrix);
            } finally {MemoryUtil.memFree(matrix);}
            glUniform1f(uniform(program,"FoilColorSeed"),.5f);

            glUniform3f(uniform(program,"OverlayBounds"),144,200,8);
            glUniform1f(uniform(program,"Opacity"),1);glUniform1f(uniform(program,"Brightness"),1);
            glUniform2f(uniform(program,"Burn"),0,0);
            var base=baseArtwork(CardDefinition.Type.CREATURE);
            var subject=subjectArtwork(project);
            int artwork=upload(subject,true);
            int background=upload(base,false);
            glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,artwork);
            glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,background);
            glUniform1i(uniform(program,"SubjectSampler"),0);
            glUniform1i(uniform(program,"BackgroundSampler"),1);
            glActiveTexture(GL_TEXTURE0);
            glBindVertexArray(glGenVertexArrays());glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());
            glBufferData(GL_ARRAY_BUFFER,new float[]{0,0,0,0,0,1,1,1,1, 0,200,0,0,1,1,1,1,1,
                    144,200,0,1,1,1,1,1,1, 144,0,0,1,0,1,1,1,1},GL_STATIC_DRAW);
            glVertexAttribPointer(0,3,GL_FLOAT,false,36,0);glEnableVertexAttribArray(0);
            glVertexAttribPointer(1,2,GL_FLOAT,false,36,12);glEnableVertexAttribArray(1);
            glVertexAttribPointer(2,4,GL_FLOAT,false,36,20);glEnableVertexAttribArray(2);
            int texture=glGenTextures();glBindTexture(GL_TEXTURE_2D,texture);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,W,H,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
            glBindFramebuffer(GL_FRAMEBUFFER,glGenFramebuffers());
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Incomplete foil target");
            glBindTexture(GL_TEXTURE_2D,artwork);
            glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glDisable(GL_CULL_FACE);
            float[][] poses={{-.50f,0,0},{0,0,.2f},{.50f,0,.6f},{-1,-1,0},{1,1,0}};
            byte[][] samples=new byte[poses.length][];
            for(int i=0;i<poses.length;i++){
                var pose=poses[i];samples[i]=draw(program,pose[0],pose[1],pose[2]);
                materialCheck(basePixels(program,pose[0],pose[1],pose[2]),base,subject,pose[0],pose[1],pose[2]);
            }
            directArtworkCheck(program);
            byte[] center=samples[1];
            check(alpha(center,0,0)==0 && alpha(center,W-1,0)==0 && alpha(center,0,H-1)==0 && alpha(center,W-1,H-1)==0,"Square corner leaks");
            equal(255,alpha(center,W/2,H/2));
            check(difference(samples[0],samples[2])>100_000,"Card movement does not move the local reflection");
            check(difference(center,draw(program,0,0,.2f))==0,"A stationary card changes its material");
            check(glGetUniformLocation(program,"GratingSampler")==-1,"Old directional artwork map remains");
            check(glGetUniformLocation(program,"FoilPattern")==-1,"Rejected ornament selector remains");
            check(glGetUniformLocation(program,"FoilTime")==-1,"Idle animation is still part of the shader");
            check(glGetUniformLocation(program,"BadgeEnabled")==-1,"Old foil badge material remains");
            var still=new Matrix4f().translate(200,100,0);
            var light=CardFoilRenderer.light(still,960,540);
            equal(light,CardFoilRenderer.light(new Matrix4f(still),960,540));
            check(!light.equals(CardFoilRenderer.light(new Matrix4f(still).translate(60,0,0),960,540)),"Translation does not drive reflection");
            check(!light.equals(CardFoilRenderer.light(new Matrix4f(still).rotateZ(.3f),960,540)),"Rotation does not drive reflection");
            check(glGetError()==GL_NO_ERROR,"OpenGL reported an error");
            preview(report,samples);
            layeredBackgrounds(program,report,subject,poses);
            overlayCheck(program,report);
            animationCheck(program,report,subject);
            stockVarnishCheck(source,report);
            auraCheck(project,source,report);
            Files.writeString(report.resolve("results.txt"),"Actual card and booster GLSL compiled and linked. All five coordinated art/foil plates checked at preview poses and a 3x3 position grid with three rotations. Rounded stock, inverse inspector hotspots, normal-driven reflections, rough collector facets, original source print, coating clipping, burn, fade, first-second artwork flow, fixed reflection light and deterministic pause.\nGPU: "+glGetString(GL_RENDERER)+"\nIris/Oculus/Sodium are not loaded by this standalone check.\n");
            System.out.println("PASS collector foil on all five types: rough facets/spectral reflection, original print, stock/tilt, burn/fade and pose response: "+glGetString(GL_RENDERER));
        } finally {glfwDestroyWindow(window);glfwTerminate();}
    }
    private static void directArtworkCheck(int program){
        glUniform1f(uniform(program,"Opacity"),1);glUniform1f(uniform(program,"Brightness"),1);
        byte[] full=basePixels(program,0,0,0);
        glUniform1f(uniform(program,"Opacity"),.4f);glUniform1f(uniform(program,"Brightness"),.6f);
        byte[] faded=basePixels(program,0,0,0);
        for(int n=0;n<full.length;n+=4){
            for(int c=0;c<3;c++)check(Math.abs(Byte.toUnsignedInt(faded[n+c])-Byte.toUnsignedInt(full[n+c])*.24)<2,"Direct artwork brightness/fade is not premultiplied");
            check(Math.abs(Byte.toUnsignedInt(faded[n+3])-Byte.toUnsignedInt(full[n+3])*.4)<2,"Direct artwork alpha differs from card fade");
        }
        glUniform1f(uniform(program,"Opacity"),1);glUniform1f(uniform(program,"Brightness"),1);
        glUniform2f(uniform(program,"Burn"),.55f,.317f);byte[] burned=basePixels(program,0,0,0);
        for(int y=H/2+24;y<H;y++)for(int x=0;x<W;x++)clearPixel(burned,x,y);
        glUniform2f(uniform(program,"Burn"),0,0);
        glUniform1f(uniform(program,"Opacity"),0);byte[] invisible=basePixels(program,0,0,0);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)clearPixel(invisible,x,y);
        glUniform1f(uniform(program,"Opacity"),.4f);
        glClearColor(.2f,.3f,.4f,1);glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glDrawArrays(GL_TRIANGLE_FAN,0,4);glDisable(GL_BLEND);
        var pixel=MemoryUtil.memAllocFloat(4);
        try{
            glReadPixels(W/2,H/2,1,1,GL_RGBA,GL_FLOAT,pixel);int n=((H/2)*W+W/2)*4;
            float[] background={.2f,.3f,.4f};
            for(int c=0;c<3;c++)check(Math.abs(pixel.get(c)-(Byte.toUnsignedInt(full[n+c])/255f*.4f+background[c]*.6f))<.015,"Direct artwork overwrites destination instead of blending");
        }finally{MemoryUtil.memFree(pixel);}
        glUniform1f(uniform(program,"Opacity"),1);
        glUniform3f(uniform(program,"OverlayBounds"),144,144,8);byte[] cropped=basePixels(program,0,0,0);
        for(int y=(int)(H*.73);y<H;y++)for(int x=0;x<W;x++)clearPixel(cropped,x,y);
        glUniform3f(uniform(program,"OverlayBounds"),144,200,8);
        System.out.println("PASS direct collector artwork: premultiplied blend, brightness/fade, burn, hidden face and square crop");
    }
    private static void setAnimation(int program,com.ktkps.tobattle.core.Battle.Art art,CardDefinition.Type type,double time,boolean subject){
        var flow=com.ktkps.tobattle.client.render.CardArtAnimation.flow(art,time);
        var motion=com.ktkps.tobattle.client.render.CardArtAnimation.item(art,type,time);
        var pivot=com.ktkps.tobattle.client.render.CardArtStage.collectible(type).pivot(type,false);
        glUniform1f(uniform(program,"LivingArt"),1);
        glUniform2f(uniform(program,"ArtMotion"),flow.first(),flow.second());
        glUniform3f(uniform(program,"SubjectMotion"),subject?motion.x():0,subject?motion.y():0,subject?motion.roll():0);
        glUniform2f(uniform(program,"SubjectAnchor"),pivot.x,pivot.y);
    }
    private static void animationCheck(int program,Path report,BufferedImage subject)throws Exception{
        glUseProgram(program);glUniform1f(uniform(program,"Opacity"),1);glUniform1f(uniform(program,"Brightness"),1);
        glUniform2f(uniform(program,"Burn"),0,0);
        var art=new com.ktkps.tobattle.core.Battle.Art("minecraft:apple","","common",91,"holographic",37);
        var sheet=new BufferedImage(W*3,(H+24)*5,BufferedImage.TYPE_INT_ARGB);var graphics=sheet.createGraphics();
        graphics.setColor(new Color(19,24,34));graphics.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
        int row=0;
        for(var type:CardDefinition.Type.values()){
            glActiveTexture(GL_TEXTURE1);int background=upload(baseArtwork(type),false);
            byte[][] frames=new byte[3][];
            for(int i=0;i<3;i++){
                setAnimation(program,art,type,i,false);frames[i]=draw(program,0,0,.2f);
                graphics.drawImage(picture(frames[i]),i*W,row*(H+24),null);
                graphics.setColor(Color.WHITE);graphics.drawString(type+" / art time +"+i+"s",i*W+12,row*(H+24)+H+17);
                equal(0,alpha(frames[i],0,0));equal(0,alpha(frames[i],W-1,H-1));
            }
            check(difference(frames[0],frames[1])>80000,"Background motion cannot be seen within one second for "+type);
            for(int y=(int)(H*.8);y<H;y++)for(int x=0;x<W;x++){
                int n=((H-1-y)*W+x)*4;
                for(int c=0;c<4;c++)equal(frames[0][n+c],frames[1][n+c]);
            }
            // Hold the subject still: flowing scenery cannot pulse its coating or alter original ink.
            for(int y=0;y<H;y++)for(int x=0;x<W;x++)if((subject.getRGB(x/3,y/3)>>>24)==255){
                int n=((H-1-y)*W+x)*4;for(int c=0;c<4;c++)equal(frames[0][n+c],frames[1][n+c]);
            }
            setAnimation(program,art,type,1,false);check(difference(frames[1],draw(program,0,0,.2f))==0,"Paused artwork drifts");
            byte[] trim=overlayPixels(program);setAnimation(program,art,type,20,false);
            check(difference(trim,overlayPixels(program))==0,"Time moves the foil light on the card rim");
            setAnimation(program,art,type,0,true);glUniform1f(uniform(program,"LivingArt"),0);byte[] item0=draw(program,0,0,.2f);
            setAnimation(program,art,type,1,true);glUniform1f(uniform(program,"LivingArt"),0);byte[] item1=draw(program,0,0,.2f);
            if(type==CardDefinition.Type.STRUCTURE)check(difference(item0,item1)==0,"Structure floats instead of resting");
            if(type==CardDefinition.Type.ITEM||type==CardDefinition.Type.SPELL)check(difference(item0,item1)>25000,"Item has no visible sway");
            glDeleteTextures(background);row++;
        }
        graphics.dispose();ImageIO.write(sheet,"png",report.resolve("animated-art-seconds.png").toFile());
        glUniform1f(uniform(program,"LivingArt"),0);glUniform3f(uniform(program,"SubjectMotion"),0,0,0);
        System.out.println("PASS living-art GLSL: first-second flow on all five types, fixed foil light/rules/subject, deterministic pause, item sway and stable structures");
    }
    private static void stockVarnishCheck(Path source,Path report)throws Exception{
        int vertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("card_foil.vsh")));
        int fragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(source,"card_stock.fsh"));
        int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
        glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
        glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);
        var matrix=MemoryUtil.memAllocFloat(16);
        try{
            new Matrix4f().get(matrix);glUniformMatrix4fv(uniform(program,"ModelViewMat"),false,matrix);
            new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(uniform(program,"ProjMat"),false,matrix);
        }finally{MemoryUtil.memFree(matrix);}
        glUniform2f(uniform(program,"Burn"),0,0);glUniform1f(uniform(program,"Opacity"),1);glUniform1f(uniform(program,"Brightness"),1);
        glUniform2f(uniform(program,"StockTilt"),0,0);byte[] flat=rawFrame();
        long flatMass=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++)flatMass+=alpha(flat,x,y);
        equal(0L,flatMass);
        glUniform2f(uniform(program,"StockTilt"),.23f,.23f);byte[] tilted=rawFrame();int lit=0,max=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){int a=alpha(tilted,x,y);if(a>0)lit++;max=Math.max(max,a);}
        check(lit>10000&&lit<W*H*.50,"Varnish is absent or an all-over white veil");
        check(max<=12,"Varnish is too opaque: "+max);equal(0,alpha(tilted,0,0));
        glUniform2f(uniform(program,"StockTilt"),-.23f,-.23f);check(difference(tilted,rawFrame())>10000,"Varnish does not follow tilt");
        glUniform2f(uniform(program,"Burn"),.6f,.317f);var burned=rawFrame();
        for(int y=H/2+24;y<H;y++)for(int x=0;x<W;x++)clearPixel(burned,x,y);
        ImageIO.write(picture(tilted),"png",report.resolve("varnish-mask.png").toFile());
        glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
        System.out.println("PASS stock varnish: zero at rest, local reflection below 4.5%, tilt, rounded bounds and burn");
    }
    private static byte[] rawFrame(){
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally{MemoryUtil.memFree(bytes);}
    }
    private static void auraCheck(Path project,Path source,Path report)throws Exception{
        int vertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("booster_aura.vsh")));
        int fragment=compile(GL_FRAGMENT_SHADER,Files.readString(source.resolve("booster_aura.fsh")));
        int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
        glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
        glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);
        var matrix=MemoryUtil.memAllocFloat(16);
        try{
            new Matrix4f().get(matrix);glUniformMatrix4fv(uniform(program,"ModelViewMat"),false,matrix);
            new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(uniform(program,"ProjMat"),false,matrix);
        }finally{MemoryUtil.memFree(matrix);}
        glDisableVertexAttribArray(2);glVertexAttrib4f(2,.40f,.68f,1,1);
        byte[][] frames=new byte[4][];
        for(int i=0;i<4;i++)frames[i]=auraFrame(program,i==3?.3f:.3f+i*.35f,i==3?72.0f:17.0f);
        check(difference(frames[0],auraFrame(program,.3f,17))==0,"Aura is not deterministic");
        check(difference(frames[0],frames[1])>100000,"Aura field does not move");
        check(difference(frames[0],frames[3])>100000,"Cards share identical aura shapes");
        equal(0,alpha(frames[0],0,0));equal(0,alpha(frames[0],W-1,H-1));
        long up=0,down=0;int exterior=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            float px=x*192f/W-96,py=y*260f/H-130;
            if(Math.abs(px)<48&&Math.abs(py)<67)continue;
            int a=alpha(frames[0],x,y);if(a>0)exterior++;
            if(py<0)up+=a;else down+=a;
        }
        check(exterior>1000,"Aura hidden entirely under the card");check(up>0&&down>0,"Aura does not surround the card");
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            float px=x*192f/W-96,py=y*260f/H-130;
            if(Math.abs(px)>66||Math.abs(py)>85)equal(0,alpha(frames[0],x,y));
        }
        var sheet=new BufferedImage(W*4,H,BufferedImage.TYPE_INT_ARGB);var g=sheet.createGraphics();
        g.setColor(new Color(12,16,26));g.fillRect(0,0,sheet.getWidth(),H);
        var back=ImageIO.read(project.resolve("src/main/resources/assets/tobattle/textures/gui/card/card_back.png").toFile());
        for(int i=0;i<4;i++){
            var frame=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                int n=((H-1-y)*W+x)*4;byte[] pixels=frames[i];
                frame.setRGB(x,y,(Byte.toUnsignedInt(pixels[n+3])<<24)|(Byte.toUnsignedInt(pixels[n])<<16)|(Byte.toUnsignedInt(pixels[n+1])<<8)|Byte.toUnsignedInt(pixels[n+2]));
            }
            g.drawImage(frame,i*W,0,null);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(back,i*W+W/4,Math.round(H*(130-200f/3)/260),W/2,Math.round(H*(400f/3)/260),null);
            g.setColor(Color.WHITE);g.drawString(i==3?"Different card seed":"Time +"+(i*.35f),i*W+12,H-12);
        }
        g.dispose();ImageIO.write(sheet,"png",report.resolve("booster-aura-preview.png").toFile());
        glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
        System.out.println("PASS booster aura GLSL: motion, per-copy variation, transparent bounds and compact surrounding envelope");
    }
    private static byte[] auraFrame(int program,float time,float seed){
        glUniform1f(uniform(program,"AuraTime"),time);glUniform1f(uniform(program,"AuraSeed"),seed);glUniform1f(uniform(program,"AuraPower"),1);
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally{MemoryUtil.memFree(bytes);}
    }
    private static int compile(int kind,String source) {
        int shader=glCreateShader(kind);glShaderSource(shader,source);glCompileShader(shader);
        check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;
    }
    private static int uniform(int program,String name){int location=glGetUniformLocation(program,name);check(location>=0,"Missing uniform "+name);return location;}
    /** The source print is independent of the overlaid collector coating. */
    private static byte[] basePixels(int program,float x,float y,float angle){
        glUniform3f(uniform(program,"FoilLight"),x,y,angle);glUniform1f(uniform(program,"OverlayOnly"),0);
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally{MemoryUtil.memFree(bytes);}
    }
    private static byte[] draw(int program,float x,float y,float angle){
        glUniform3f(uniform(program,"FoilLight"),x,y,angle);
        glUniform1f(uniform(program,"OverlayOnly"),0);
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        glUniform1f(uniform(program,"OverlayOnly"),1);
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glDrawArrays(GL_TRIANGLE_FAN,0,4);glDisable(GL_BLEND);
        glUniform1f(uniform(program,"OverlayOnly"),0);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try {glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally {MemoryUtil.memFree(bytes);}
    }
    private static byte[] overlayPixels(int program){
        glUniform1f(uniform(program,"OverlayOnly"),1);glUniform3f(uniform(program,"FoilLight"),0,0,.2f);
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally{MemoryUtil.memFree(bytes);}
    }
    private static void overlayCheck(int program,Path report)throws Exception{
        byte[] overlay=overlayPixels(program);
        equal(0,alpha(overlay,0,0));equal(0,alpha(overlay,W-1,H-1));
        int lower=0,upper=0;long mass=0,totalLight=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int a=alpha(overlay,x,y);mass+=a;
            int n=((H-1-y)*W+x)*4;for(int c=0;c<3;c++)totalLight+=Byte.toUnsignedInt(overlay[n+c]);
            if(a>8){if(y>H*.72)lower++;else if(y<H*.40)upper++;}
        }
        check(lower>80&&upper>80,"Metal trim is missing around art/rules: "+upper+"/"+lower);
        check(difference(overlay,overlayPixels(program))==0,"Standing trim moves");
        long innerEmission=0;
        for(int y=148*3;y<185*3;y++)for(int x=18*3;x<126*3;x++){
            int n=((H-1-y)*W+x)*4;for(int c=0;c<3;c++)innerEmission+=Byte.toUnsignedInt(overlay[n+c]);
        }
        check(innerEmission>10000,"Collector facets do not reach the lettering area");
        glUniform3f(uniform(program,"OverlayBounds"),144,144,8);var cropped=overlayPixels(program);
        for(int y=432;y<H;y++)for(int x=0;x<W;x++)clearPixel(cropped,x,y);
        equal(0,alpha(cropped,0,431));equal(0,alpha(cropped,W-1,431));
        glUniform3f(uniform(program,"OverlayBounds"),144,200,8);
        glUniform1f(uniform(program,"Opacity"),.3f);var faded=overlayPixels(program);long fadedMass=0;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)fadedMass+=alpha(faded,x,y);
        check(Math.abs(fadedMass/(double)mass-.3)<.03,"Coating rim does not fade with its card");
        long fadedLight=0;for(int n=0;n<faded.length;n+=4)for(int c=0;c<3;c++)fadedLight+=Byte.toUnsignedInt(faded[n+c]);
        check(Math.abs(fadedLight/(double)totalLight-.3)<.03,"Additive coating do not fade with their card");
        glUniform1f(uniform(program,"Opacity"),0);var invisible=overlayPixels(program);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)clearPixel(invisible,x,y);
        glUniform1f(uniform(program,"Opacity"),1);glUniform2f(uniform(program,"Burn"),.55f,.317f);var burned=overlayPixels(program);
        for(int y=H/2+24;y<H;y++)for(int x=0;x<W;x++)clearPixel(burned,x,y);
        glUniform2f(uniform(program,"Burn"),0,0);
        // Simulate an already drawn pale widget/text surface, then draw the production overlay above it.
        glClearColor(.85f,.85f,.85f,1);glClear(GL_COLOR_BUFFER_BIT);
        glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glDrawArrays(GL_TRIANGLE_FAN,0,4);glDisable(GL_BLEND);
        var bytes=MemoryUtil.memAlloc(W*H*4);long changed=0;
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);
            for(int y=(int)(H*.72);y<H-12;y++)for(int x=12;x<W-12;x++){
                int n=((H-1-y)*W+x)*4;
                changed+=Math.abs(Byte.toUnsignedInt(bytes.get(n))-217)+Math.abs(Byte.toUnsignedInt(bytes.get(n+1))-217)+Math.abs(Byte.toUnsignedInt(bytes.get(n+2))-217);
            }
        }finally{MemoryUtil.memFree(bytes);}
        check(changed>2000,"Trim is hidden by pale widgets");
        ImageIO.write(picture(overlay),"png",report.resolve("collector-coating.png").toFile());
        glUniform1f(uniform(program,"OverlayOnly"),0);glClearColor(0,0,0,0);
    }
    private static void clearPixel(byte[] image,int x,int y){int n=((H-1-y)*W+x)*4;for(int c=0;c<4;c++)equal(0,Byte.toUnsignedInt(image[n+c]));}
    private static int alpha(byte[] image,int x,int y){return Byte.toUnsignedInt(image[((H-1-y)*W+x)*4+3]);}
    private static long difference(byte[] a,byte[] b){long result=0;for(int i=0;i<a.length;i++)result+=Math.abs(Byte.toUnsignedInt(a[i])-Byte.toUnsignedInt(b[i]));return result;}
    private static BufferedImage baseArtwork(CardDefinition.Type type) {return artwork(type);}
    private static BufferedImage artwork(CardDefinition.Type type) {
        var image=new BufferedImage(288,400,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<400;y++)for(int x=0;x<288;x++)image.setRGB(x,y,CardFoilArtReference.sample(type,3,0,(x+.5f)/288,(y+.5f)/400).color());
        return image;
    }
    private static void layeredBackgrounds(int program,Path report,BufferedImage subject,float[][] poses)throws Exception{
        var sheet=new BufferedImage(W*4,(H+32)*5,BufferedImage.TYPE_INT_ARGB);var graphics=sheet.createGraphics();
        graphics.setColor(new Color(19,24,34));graphics.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
        int row=0;
        for(var type:CardDefinition.Type.values()){

            var base=baseArtwork(type);glActiveTexture(GL_TEXTURE1);int background=upload(base,false);
            byte[][] frames=new byte[poses.length][];
            for(int i=0;i<poses.length;i++){
                var pose=poses[i];frames[i]=draw(program,pose[0],pose[1],pose[2]);
                materialCheck(basePixels(program,pose[0],pose[1],pose[2]),base,subject,pose[0],pose[1],pose[2]);
            }
            for(float px:new float[]{-1,0,1})for(float py:new float[]{-1,0,1})for(float angle:new float[]{0,1.57f,3.14f})
                materialCheck(basePixels(program,px,py,angle),base,subject,px,py,angle);
            check(difference(frames[1],draw(program,0,0,.2f))==0,"Layered print moves at rest for "+type);
            glUniform1f(uniform(program,"FoilColorSeed"),.73f);byte[] other=draw(program,0,0,.2f);
            check(difference(frames[1],other)>10000,"Copy phase has no effect for "+type);
            glUniform1f(uniform(program,"FoilColorSeed"),.5f);
            check(difference(frames[1],draw(program,0,0,.2f))==0,"Copy finish is not deterministic for "+type);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            graphics.drawImage(base,0,row*(H+32),W,H,null);graphics.drawImage(subject,0,row*(H+32),W,H,null);
            for(int i=0;i<3;i++)graphics.drawImage(picture(frames[i]),(i+1)*W,row*(H+32),null);
            graphics.setColor(Color.WHITE);graphics.setFont(new Font("Segoe UI",Font.PLAIN,17));
            for(int i=0;i<4;i++)graphics.drawString(type+" / "+new String[]{"ordinary","left","centre","right + rotation"}[i],i*W+12,row*(H+32)+H+22);
            glDeleteTextures(background);row++;
        }
        graphics.dispose();ImageIO.write(sheet,"png",report.resolve("layered-backgrounds.png").toFile());
    }
    private static BufferedImage picture(byte[] pixels){
        var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int n=((H-1-y)*W+x)*4;
            image.setRGB(x,y,(Byte.toUnsignedInt(pixels[n+3])<<24)|(Byte.toUnsignedInt(pixels[n])<<16)|(Byte.toUnsignedInt(pixels[n+1])<<8)|Byte.toUnsignedInt(pixels[n+2]));
        }
        return image;
    }
    private static void preview(Path report,byte[][] samples) throws Exception {
        var sheet=new BufferedImage(W*3,H*2+64,BufferedImage.TYPE_INT_ARGB);var g=sheet.createGraphics();
        g.setColor(new Color(19,24,34));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
        for(int i=0;i<samples.length;i++){
            var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                int n=((H-1-y)*W+x)*4;byte[] pixels=samples[i];
                image.setRGB(x,y,(Byte.toUnsignedInt(pixels[n+3])<<24)|(Byte.toUnsignedInt(pixels[n])<<16)|(Byte.toUnsignedInt(pixels[n+1])<<8)|Byte.toUnsignedInt(pixels[n+2]));
            }
            int x=i%3*W,y=i/3*(H+32);g.drawImage(image,x,y,null);
            g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",Font.PLAIN,17));
            g.drawString(new String[]{"Left","Centre","Right + rotation","Upper left","Lower right"}[i],x+12,y+H+22);
        }
        g.dispose();ImageIO.write(sheet,"png",report.resolve("foil-preview.png").toFile());
    }
    private static int upload(BufferedImage image,boolean flipped){return upload(image,flipped,true);}
    private static int upload(BufferedImage image,boolean flipped,boolean premultiply){
        int texture=glGenTextures();glBindTexture(GL_TEXTURE_2D,texture);
        int width=image.getWidth(),height=image.getHeight();
        var bytes=MemoryUtil.memAlloc(width*height*4);
        try{
            for(int y=0;y<height;y++)for(int x=0;x<width;x++){
                int argb=image.getRGB(x,flipped?height-1-y:y),alpha=argb>>>24;
                int weight=premultiply?alpha:255;
                bytes.put((byte)(((argb>>16)&255)*weight/255)).put((byte)(((argb>>8)&255)*weight/255)).put((byte)((argb&255)*weight/255)).put((byte)alpha);
            }
            bytes.flip();glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width,height,0,GL_RGBA,GL_UNSIGNED_BYTE,bytes);
        }finally{MemoryUtil.memFree(bytes);}
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,flipped?GL_NEAREST:GL_LINEAR);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,flipped?GL_NEAREST:GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        return texture;
    }
    private static void materialCheck(byte[] pixels,BufferedImage base,BufferedImage subject,float px,float py,float angle){
        int subjectPixels=0,backgroundPixels=0;long subjectError=0,backgroundError=0;
        for(int y=24;y<H-24;y++)for(int x=24;x<W-24;x++){
            int n=((H-1-y)*W+x)*4,source=subject.getRGB(x/3,y/3),expected=base.getRGB(x*base.getWidth()/W,y*base.getHeight()/H);
            if((source>>>24)==255){subjectPixels++;for(int c=0;c<3;c++)subjectError+=Math.abs(Byte.toUnsignedInt(pixels[n+c])-(source>>(16-c*8)&255));}
            if((source>>>24)==0){backgroundPixels++;for(int c=0;c<3;c++)backgroundError+=Math.abs(Byte.toUnsignedInt(pixels[n+c])-Math.round((expected>>(16-c*8)&255)*.94f));}
        }
        check(subjectPixels>5000&&subjectError/(double)(subjectPixels*3)<1,"Base print changes the original subject colours");
        check(backgroundPixels>20000&&backgroundError/(double)(backgroundPixels*3)<2,"Base print changes the artwork beyond the archive's 0.94 print gain");
    }
    private static void stockCheck(){
        check(CardStockGeometry.OUTLINE.size()==28,"Pixel stock must have three orthogonal corner steps");
        var shape=new java.awt.geom.Path2D.Float();boolean firstPoint=true;
        for(var p:CardStockGeometry.OUTLINE){
            check(p.x()>=0&&p.x()<=144&&p.y()>=0&&p.y()<=200,"Stock extends beyond its printed dimensions");
            check(!(p.x()==0&&p.y()==0),"Square stock corner");
            check(p.x()==Math.round(p.x())&&p.y()==Math.round(p.y()),"Stock corner is not on the pixel grid");
            if(firstPoint){shape.moveTo(p.x(),p.y());firstPoint=false;}else shape.lineTo(p.x(),p.y());
        }
        shape.closePath();
        for(int i=0;i<CardStockGeometry.OUTLINE.size();i++){
            var a=CardStockGeometry.OUTLINE.get(i);var b=CardStockGeometry.OUTLINE.get((i+1)%CardStockGeometry.OUTLINE.size());
            check(a.x()==b.x()||a.y()==b.y(),"Card silhouette still has diagonal/smooth corner edges");
        }
        check(!shape.contains(.5,.5)&&!shape.contains(3.5,2.5)&&shape.contains(4.5,2.5)&&shape.contains(2.5,4.5),"Pixel corner steps have the wrong cutouts");
        var rect=new CardTextLayout.Rect(120,40,288,400);
        for(float x:new float[]{-.2269f,0,.2269f})for(float y:new float[]{-.2269f,0,.2269f}){
            var m=CardInspectionPose.matrix(rect,x,y);
            for(float px:new float[]{0,16,72,120,144})for(float py:new float[]{0,16,100,180,200}){
                var screen=new org.joml.Vector3f(px,py,0).mulPosition(m);
                var local=CardInspectionPose.local(m,screen.x,screen.y);
                check(Math.abs(local.x-px)<.0001&&Math.abs(local.y-py)<.0001,"Tilt moves inspector hotspots away from ink");
            }
        }
        var flat=CardInspectionPose.matrix(rect,0,0);
        var tilted=CardInspectionPose.matrix(rect,.2f,.2f);
        check(!CardFoilRenderer.light(flat,960,540).equals(CardFoilRenderer.light(tilted,960,540)),"Surface normal does not affect foil light");
        var motion=new CardInspectionPose();long now=1_000_000_000L;
        for(int i=0;i<60;i++)motion.update("card",rect,rect.x()+rect.width(),rect.y(),now+i*16_000_000L);
        var reset=motion.update("other card",rect,rect.x(),rect.y(),now+1_000_000_000L);
        check(Math.abs(reset.m02())<.00001&&Math.abs(reset.m12())<.00001,"Inspector inherits a previous card's tilt");
        for(var type:CardDefinition.Type.values())for(int palette=0;palette<14;palette++)for(int variation=0;variation<8;variation++){
            var first=CardFoilArtReference.sample(type,palette,variation,.2f,.3f);
            equal(first,CardFoilArtReference.sample(type,palette,variation,.2f,.3f));
        }
        System.out.println("PASS pixel-stepped stock, 225 tilted hotspot projections, inspector identity reset and deterministic foil plates");
    }
    private static BufferedImage subjectArtwork(Path project) throws Exception {
        var subject=new BufferedImage(144,200,BufferedImage.TYPE_INT_ARGB);
        try(var resources=new ZipFile(project.resolve("build/moddev/artifacts/neoforge-21.1.228-client-extra-aka-minecraft-resources.jar").toFile());
            var input=resources.getInputStream(resources.getEntry("assets/minecraft/textures/item/emerald.png"))){
            var g=subject.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(ImageIO.read(input),25,30,94,94,null);g.dispose();
        }
        return subject;
    }
}
