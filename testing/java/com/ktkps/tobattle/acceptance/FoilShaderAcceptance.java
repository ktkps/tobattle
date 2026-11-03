package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.client.render.CardBgGenerator;
import com.ktkps.tobattle.client.render.CardFoilRenderer;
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
        check(glfwInit(),"Cannot initialize GLFW");
        glfwDefaultWindowHints();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"ToBattle foil shader check",0,0);
        check(window!=0,"Cannot create hidden OpenGL 3.2 context");
        try {
            glfwMakeContextCurrent(window);GL.createCapabilities();
            var source=project.resolve("src/main/resources/assets/tobattle/shaders/core");
            int vertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("card_foil.vsh")));
            int fragment=compile(GL_FRAGMENT_SHADER,Files.readString(source.resolve("card_foil.fsh")));
            int boosterVertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("booster_foil.vsh")));
            int boosterProgram=glCreateProgram();glAttachShader(boosterProgram,boosterVertex);glAttachShader(boosterProgram,fragment);
            glLinkProgram(boosterProgram);check(glGetProgrami(boosterProgram,GL_LINK_STATUS)!=0,glGetProgramInfoLog(boosterProgram));
            glDeleteProgram(boosterProgram);glDeleteShader(boosterVertex);
            int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
            glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
            glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));
            glUseProgram(program);
            var matrix=MemoryUtil.memAllocFloat(16);
            try {
                new Matrix4f().get(matrix);glUniformMatrix4fv(uniform(program,"ModelViewMat"),false,matrix);
                new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(uniform(program,"ProjMat"),false,matrix);
            } finally {MemoryUtil.memFree(matrix);}
            glUniform1f(uniform(program,"FoilSeed"),.37f);
            glUniform1f(uniform(program,"FoilColorSeed"),.5f);
            glUniform1i(uniform(program,"FoilPattern"),0);
            var base=baseArtwork(project);
            int artwork=glGenTextures();glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,artwork);
            var artBytes=MemoryUtil.memAlloc(144*200*4);
            try{
                var subject=subjectArtwork(project);
                for(int y=199;y>=0;y--)for(int x=0;x<144;x++){
                    int argb=subject.getRGB(x,y);
                    artBytes.put((byte)(argb>>16)).put((byte)(argb>>8)).put((byte)argb).put((byte)(argb>>>24));
                }
                artBytes.flip();glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,144,200,0,GL_RGBA,GL_UNSIGNED_BYTE,artBytes);
            }finally{MemoryUtil.memFree(artBytes);}
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            glUniform1i(uniform(program,"SubjectSampler"),0);
            glUniform1i(uniform(program,"PrintSampler"),0);
            glUniform1f(uniform(program,"PrintEnabled"),0);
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
            byte[] left=draw(program,-.50f,0,0),center=draw(program,0,0,.2f),right=draw(program,.50f,0,.6f);
            check(alpha(center,0,0)==0 && alpha(center,W-1,0)==0 && alpha(center,0,H-1)==0 && alpha(center,W-1,H-1)==0,"Square corner leaks");
            equal(255,alpha(center,W/2,H/2));
            check(difference(left,right)>3_000_000,"Card movement does not produce a distinct foil reflection");
            check(difference(center,draw(program,0,0,.2f))==0,"A stationary card changes its material");
            check(glGetUniformLocation(program,"FoilTime")==-1,"Idle animation is still part of the shader");
            var still=new Matrix4f().translate(200,100,0);
            var light=CardFoilRenderer.light(still,960,540);
            equal(light,CardFoilRenderer.light(new Matrix4f(still),960,540));
            check(!light.equals(CardFoilRenderer.light(new Matrix4f(still).translate(60,0,0),960,540)),"Translation does not drive reflection");
            check(!light.equals(CardFoilRenderer.light(new Matrix4f(still).rotateZ(.3f),960,540)),"Rotation does not drive reflection");
            check(glGetError()==GL_NO_ERROR,"OpenGL reported an error");
            preview(project,report,base,left,center,right);
            auraCheck(project,source,report);
            Files.writeString(report.resolve("results.txt"),"Actual GLSL compiled and linked. Artwork sampling, rounded transparency, card translation/rotation, stationary material and removed idle clock checks passed.\nGPU: "+glGetString(GL_RENDERER)+"\nIris/Oculus/Sodium are not loaded by this standalone check.\n");
            System.out.println("PASS foil GLSL compilation, artwork material, rounded alpha, movement-driven reflection and stationary stability: "+glGetString(GL_RENDERER));
        } finally {glfwDestroyWindow(window);glfwTerminate();}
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
    private static byte[] draw(int program,float x,float y,float angle){
        glUniform3f(uniform(program,"FoilLight"),x,y,angle);
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);
        try {glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);byte[] result=new byte[bytes.remaining()];bytes.get(result);return result;}
        finally {MemoryUtil.memFree(bytes);}
    }
    private static int alpha(byte[] image,int x,int y){return Byte.toUnsignedInt(image[((H-1-y)*W+x)*4+3]);}
    private static long difference(byte[] a,byte[] b){long result=0;for(int i=0;i<a.length;i++)result+=Math.abs(Byte.toUnsignedInt(a[i])-Byte.toUnsignedInt(b[i]));return result;}
    private static BufferedImage baseArtwork(Path project) throws Exception {
        var base=new BufferedImage(144,200,BufferedImage.TYPE_INT_ARGB);
        try(var background=CardBgGenerator.generate("foil_preview")){
            for(int y=0;y<200;y++)for(int x=0;x<144;x++){
                int abgr=background.getPixelRGBA(x,y);
                base.setRGB(x,y,(abgr&0xFF00FF00)|((abgr&255)<<16)|((abgr>>>16)&255));
            }
        }
        return base;
    }
    private static void preview(Path project,Path report,BufferedImage base,byte[]... samples) throws Exception {
        var rim=ImageIO.read(project.resolve("src/main/resources/assets/tobattle/textures/gui/card/card_overlay.png").toFile());
        var foilRim=ImageIO.read(project.resolve("src/main/resources/assets/tobattle/textures/gui/card/card_overlay_foil.png").toFile());
        BufferedImage subject;
        try(var resources=new ZipFile(project.resolve("build/moddev/artifacts/neoforge-21.1.228-client-extra-aka-minecraft-resources.jar").toFile());
            var input=resources.getInputStream(resources.getEntry("assets/minecraft/textures/item/emerald.png"))){subject=ImageIO.read(input);}
        var sheet=new BufferedImage(4*312+24,450,BufferedImage.TYPE_INT_ARGB);var g=sheet.createGraphics();
        g.setColor(new Color(19,24,34));g.fillRect(0,0,sheet.getWidth(),sheet.getHeight());
        for(int i=0;i<=samples.length;i++){
            var foil=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
            if(i>0)for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                byte[] pixels=samples[i-1];int n=((H-1-y)*W+x)*4;
                int a=Byte.toUnsignedInt(pixels[n+3]);
                int r=a==0?0:Math.min(255,Byte.toUnsignedInt(pixels[n])*255/a);
                int green=a==0?0:Math.min(255,Byte.toUnsignedInt(pixels[n+1])*255/a);
                int b=a==0?0:Math.min(255,Byte.toUnsignedInt(pixels[n+2])*255/a);
                foil.setRGB(x,y,(a<<24)|(r<<16)|(green<<8)|b);
            }
            int x=24+i*312;g.setClip(new java.awt.geom.RoundRectangle2D.Float(x,16,288,400,32,32));
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(base,x,16,288,400,null);g.drawImage(foil,x,16,288,400,null);
            if(i==0)g.drawImage(subject,x+50,16+60,188,188,null);
            g.drawImage(i==0?rim:foilRim,x,16,288,400,null);
            g.setClip(null);g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",Font.PLAIN,15));
            g.drawString(new String[]{"Обычная","Смещение влево","По центру","Смещение и поворот"}[i],x,438);
        }
        g.dispose();ImageIO.write(sheet,"png",report.resolve("foil-preview.png").toFile());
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
