package com.ktkps.tobattle.acceptance;

import com.ktkps.tobattle.client.booster.BoosterModelAcceptance;
import com.ktkps.tobattle.client.render.CardBgGenerator;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Renders the production mesh and glossy shader together, without starting Minecraft. */
final class BoosterMaterialAcceptance {
    private static final int W=432,H=600;
    public static void main(String[] args)throws Exception{
        Path project=Path.of(args[0]),report=Path.of(args[1]);Files.createDirectories(report);
        check(org.lwjgl.glfw.GLFW.glfwInit(),"Cannot initialize GLFW");
        org.lwjgl.glfw.GLFW.glfwDefaultWindowHints();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE,org.lwjgl.glfw.GLFW.GLFW_FALSE);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR,3);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR,2);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE,org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE);
        long window=org.lwjgl.glfw.GLFW.glfwCreateWindow(W,H,"Booster material check",0,0);
        check(window!=0,"Cannot create booster OpenGL context");
        try{
            org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(window);org.lwjgl.opengl.GL.createCapabilities();
            Path source=project.resolve("src/main/resources/assets/tobattle/shaders/core");
            int vertex=compile(GL_VERTEX_SHADER,Files.readString(source.resolve("booster_foil.vsh")));
            int fragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(source,"booster_foil.fsh"));
            int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);glLinkProgram(program);
            check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));
            try{BoosterModelAcceptance.run();run(program,report,project);}finally{glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);}
        }finally{org.lwjgl.glfw.GLFW.glfwDestroyWindow(window);org.lwjgl.glfw.GLFW.glfwTerminate();}
    }
    private static int compile(int type,String source){int shader=glCreateShader(type);glShaderSource(shader,source);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
    static void run(int program,Path report)throws Exception{
        run(program,report,report.toAbsolutePath().getParent().getParent().getParent());
    }
    private static void run(int program,Path report,Path project)throws Exception{
        int vao=glGenVertexArrays(),buffer=glGenBuffers(),target=glGenTextures(),fbo=glGenFramebuffers();
        BufferedImage shears;
        try(var paths=Files.list(project.resolve("build/moddev/artifacts"))){
            var jar=paths.filter(p->p.getFileName().toString().endsWith("-client-extra-aka-minecraft-resources.jar")).findFirst().orElseThrow();
            try(var resources=new java.util.zip.ZipFile(jar.toFile());var input=resources.getInputStream(resources.getEntry("assets/minecraft/textures/item/shears.png"))){shears=ImageIO.read(input);}
        }
        var iconCheck=new BufferedImage(640,400,BufferedImage.TYPE_INT_ARGB);BoosterModelAcceptance.mark(iconCheck,shears);
        for(int y=0;y<16;y++)for(int x=0;x<16;x++)if((shears.getRGB(x,y)>>>24)!=0)check(iconCheck.getRGB(181+x,40+y)==shears.getRGB(x,y),"Wrapper does not use the vanilla shears pixels");
        var sheetPrint=wrapper(shears);var foilMask=BoosterModelAcceptance.mask(ornament(project));
        BoosterModelAcceptance.protect(foilMask,foreground(shears));

        ImageIO.write(sheetPrint,"png",report.resolve("booster-wrap-sheet.png").toFile());
        ImageIO.write(foilMask,"png",report.resolve("booster-wrap-mask.png").toFile());
        var whiteLight=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);var lightGraphics=whiteLight.createGraphics();lightGraphics.setColor(Color.WHITE);lightGraphics.fillRect(0,0,16,16);lightGraphics.dispose();
        int print=texture(sheetPrint),mask=texture(foilMask),lightmap=texture(whiteLight);
        try{
            glBindTexture(GL_TEXTURE_2D,target);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,W,H,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
            glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,target,0);
            int depth=glGenRenderbuffers();glBindRenderbuffer(GL_RENDERBUFFER,depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,W,H);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depth);
            try{
                check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Booster preview framebuffer incomplete");
                glUseProgram(program);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,buffer);
                int stride=48;
                for(Object[] a:new Object[][]{{"Position",3,0},{"UV0",2,12},{"Normal",3,20},{"Color",4,32}}){int index=glGetAttribLocation(program,(String)a[0]);check(index>=0,"Missing booster attribute "+a[0]);glEnableVertexAttribArray(index);glVertexAttribPointer(index,(int)a[1],GL_FLOAT,false,stride,(int)a[2]);}
                glUniform1i(glGetUniformLocation(program,"SubjectSampler"),0);glUniform1i(glGetUniformLocation(program,"FoilMaskSampler"),1);
                glUniform1i(glGetUniformLocation(program,"Sampler2"),2);
                glUniform3f(glGetUniformLocation(program,"Light0_Direction"),-.45f,.65f,.85f);
                glUniform3f(glGetUniformLocation(program,"Light1_Direction"),.55f,-.15f,.7f);
                glUniform1f(glGetUniformLocation(program,"FoilColorSeed"),.24f);glUniform3f(glGetUniformLocation(program,"FoilLight"),0,0,0);
                glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,lightmap);
                glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,mask);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,print);
                matrix(program,"ProjMat",new Matrix4f().setOrtho(-.36f,.36f,-.5f,.5f,-4,4));
                var vertices=new java.util.ArrayList<float[]>();vertices.addAll(BoosterModelAcceptance.vertices(0,0,false));vertices.addAll(BoosterModelAcceptance.vertices(0,0,true));
                float[] triangles=new float[vertices.size()/4*6*12];int cursor=0;
                for(int quad=0;quad<vertices.size();quad+=4)for(int corner:new int[]{0,1,2,0,2,3}){System.arraycopy(vertices.get(quad+corner),0,triangles,cursor,12);cursor+=12;}
                glBufferData(GL_ARRAY_BUFFER,triangles,GL_STATIC_DRAW);
                glViewport(0,0,W,H);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDisable(GL_BLEND);glDisable(GL_CULL_FACE);
                var sheet=new BufferedImage(W*5,H,BufferedImage.TYPE_INT_RGB);var g=sheet.createGraphics();
                byte[] first=null;
                float[] angles={-15,0,20,90,180};
                for(int i=0;i<angles.length;i++){
                    byte[] pixels=draw(program,angles[i],triangles.length/12);
                    if(i==1){first=pixels;check(java.util.Arrays.equals(pixels,draw(program,angles[i],triangles.length/12)),"Stationary gloss flickers");}
                    if(i==2)check(difference(first,pixels)>100_000,"Turning the pack does not change the material");
                    BufferedImage image=image(pixels);g.drawImage(image,i*W,0,null);
                    ImageIO.write(image,"png",report.resolve("booster-pose-"+i+".png").toFile());
                }
                g.dispose();ImageIO.write(sheet,"png",report.resolve("booster-model-gloss.png").toFile());

                glBufferData(GL_ARRAY_BUFFER,triangles,GL_STATIC_DRAW);
                matrix(program,"ProjMat",new Matrix4f().setOrtho(-.36f,.36f,-.5f,.5f,-4,4));
                byte[] bright=draw(program,0,triangles.length/12);
                int emptyMask=texture(new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB));
                byte[] plain;
                try{
                    glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,emptyMask);
                    glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,print);
                    plain=draw(program,0,triangles.length/12);
                }finally{
                    glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,mask);glActiveTexture(GL_TEXTURE0);glDeleteTextures(emptyMask);
                }
                int changed=0;
                for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                    int i=(y*W+x)*4;
                    boolean different=bright[i]!=plain[i]||bright[i+1]!=plain[i+1]||bright[i+2]!=plain[i+2];
                    if(different){
                        changed++;
                        float px=(x+.5f)/W*.72f-.36f,py=(y+.5f)/H-.5f;
                        check(Math.abs(px)<.18f&&Math.abs(py)<.31f,"Foil lettering visible outside the central reflection");
                    }
                }
                check(changed>100,"Neutral pose has no central foil reflection");
                glUniform3f(glGetUniformLocation(program,"Light0_Direction"),.6f,-.5f,-.4f);
                check(difference(bright,draw(program,0,triangles.length/12))>20_000,"Wrapper ignores directional lighting");
                glUniform3f(glGetUniformLocation(program,"Light0_Direction"),-.45f,.65f,.85f);
                BoosterPixelAcceptance.run(project,report,program,triangles.length/12);
                ByteBuffer dimPixels=MemoryUtil.memAlloc(16*16*4);
                try{
                    for(int i=0;i<16*16;i++)dimPixels.put((byte)64).put((byte)64).put((byte)64).put((byte)255);dimPixels.flip();
                    glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,lightmap);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,16,16,GL_RGBA,GL_UNSIGNED_BYTE,dimPixels);glActiveTexture(GL_TEXTURE0);
                }finally{MemoryUtil.memFree(dimPixels);}
                byte[] dim=draw(program,0,triangles.length/12);
                int sample=(H/2*W+W/2)*4;
                for(int c=0;c<3;c++)check(Math.abs(Byte.toUnsignedInt(dim[sample+c])-Byte.toUnsignedInt(bright[sample+c])*64/255f)<2,"Wrapper ignores world lightmap");
                ImageIO.write(image(dim),"png",report.resolve("booster-dim-light.png").toFile());
                check(glGetError()==GL_NO_ERROR,"OpenGL error rendering booster mesh");
                System.out.println("PASS booster material: continuous print, local foil lettering, five poses, deterministic reflection, directional light and world lightmap");
            }finally{glDeleteRenderbuffers(depth);}
        }finally{
            glDisable(GL_DEPTH_TEST);glBindFramebuffer(GL_FRAMEBUFFER,0);glBindVertexArray(0);
            glDeleteVertexArrays(vao);glDeleteBuffers(buffer);glDeleteFramebuffers(fbo);glDeleteTextures(target);glDeleteTextures(print);glDeleteTextures(mask);glDeleteTextures(lightmap);
        }
    }
    private static byte[] draw(int program,float angle,int count){
        matrix(program,"ModelViewMat",new Matrix4f().rotateY((float)Math.toRadians(angle)));
        glClearColor(.025f,.035f,.055f,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glDrawArrays(GL_TRIANGLES,0,count);
        ByteBuffer pixels=MemoryUtil.memAlloc(W*H*4);try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,pixels);byte[] data=new byte[pixels.remaining()];pixels.get(data);return data;}finally{MemoryUtil.memFree(pixels);}
    }
    private static void matrix(int program,String name,Matrix4f value){var data=MemoryUtil.memAllocFloat(16);try{value.get(data);glUniformMatrix4fv(glGetUniformLocation(program,name),false,data);}finally{MemoryUtil.memFree(data);}}
    private static long difference(byte[] a,byte[] b){long sum=0;for(int i=0;i<a.length;i++)sum+=Math.abs(Byte.toUnsignedInt(a[i])-Byte.toUnsignedInt(b[i]));return sum;}
    private static BufferedImage image(byte[] pixels){var result=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);for(int y=0;y<H;y++)for(int x=0;x<W;x++){int i=((H-1-y)*W+x)*4;result.setRGB(x,y,(Byte.toUnsignedInt(pixels[i])<<16)|(Byte.toUnsignedInt(pixels[i+1])<<8)|Byte.toUnsignedInt(pixels[i+2]));}return result;}
    private static int texture(BufferedImage image){
        int id=glGenTextures();glBindTexture(GL_TEXTURE_2D,id);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        var pixels=MemoryUtil.memAlloc(image.getWidth()*image.getHeight()*4);try{for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int c=image.getRGB(x,y);pixels.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)(c>>24));}pixels.flip();glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,image.getWidth(),image.getHeight(),0,GL_RGBA,GL_UNSIGNED_BYTE,pixels);}finally{MemoryUtil.memFree(pixels);}return id;
    }
    private static BufferedImage wrapper(BufferedImage shears){
        var image=BoosterModelAcceptance.sheet();
        var g=image.createGraphics();try{g.drawImage(foreground(shears),0,0,null);}finally{g.dispose();}return image;
    }
    private static BufferedImage foreground(BufferedImage shears){
        var image=new BufferedImage(640,400,BufferedImage.TYPE_INT_ARGB);
        var g=image.createGraphics();g.setColor(new Color(0xE5DFC2));g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,34));g.drawString("TOBATTLE!",204,90);g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,14));g.drawString("STANDARD EDITION",238,114);
        // A simple registration pattern makes compressed/stretched UV strips visible.
        for(int y=145;y<335;y+=19){g.setColor(new Color(0x91A8B5));g.fillRect(0,y,640,2);}g.dispose();BoosterModelAcceptance.mark(image,shears);return image;
    }
    private static com.ktkps.tobattle.booster.BoosterDefinition.Ornament ornament(Path project)throws Exception{
        var json=com.google.gson.JsonParser.parseString(Files.readString(project.resolve("src/main/datapack/data/tobattle/tobattle/edition.json"))).getAsJsonObject().getAsJsonObject("ornament");
        var text=new java.util.HashMap<String,String>();json.getAsJsonObject("text").entrySet().forEach(e->text.put(e.getKey(),e.getValue().getAsString()));
        return new com.ktkps.tobattle.booster.BoosterDefinition.Ornament(text,json.get("angle").getAsFloat());
    }
}
