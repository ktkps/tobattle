package com.ktkps.tobattle.acceptance;

import com.google.gson.*;
import com.ktkps.tobattle.client.render.CardGlyphGeometry;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** The production glyph shader with real vanilla bitmap providers, at fractional scales and rotations. */
public final class CardTextShaderAcceptance {
    private static final int W=480,H=240,SIZE=512;
    private record Glyph(int x,int y,int w,int h,float advance,float logicalScale,long ink){}
    private static final Map<Integer,Glyph> glyphs=new LinkedHashMap<>();
    private static int program,buffer,atlas;
    public static void main(String[] args)throws Exception{
        Path project=Path.of(args[0]),report=Path.of(args[1]);Files.createDirectories(report);
        var bitmap=atlas(project);
        check(glfwInit(),"GLFW unavailable");glfwDefaultWindowHints();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Card glyph verification",0,0);check(window!=0,"No hidden GL context");
        try{
            glfwMakeContextCurrent(window);GL.createCapabilities();
            Path core=project.resolve("src/main/resources/assets/tobattle/shaders/core");
            int vertex=compile(GL_VERTEX_SHADER,ShaderSource.read(core,"card_text.vsh")),fragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(core,"card_text.fsh"));
            program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
            glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"Color");glBindAttribLocation(program,2,"UV0");glBindAttribLocation(program,3,"UV1");glBindAttribLocation(program,4,"UV2");
            glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);
            matrix("ModelViewMat",new Matrix4f());matrix("ProjMat",new Matrix4f().setOrtho(0,W,H,0,-1,1));matrix("CardInverse",new Matrix4f());
            glUniform1f(u("Intensity"),0);
            glUniform1f(u("Opacity"),1);glUniform1f(u("Brightness"),1);glUniform2f(u("Burn"),0,0);
            glUniform1i(u("Sampler0"),0);glBindVertexArray(glGenVertexArrays());buffer=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glVertexAttribPointer(0,3,GL_FLOAT,false,36,0);glEnableVertexAttribArray(0);glVertexAttribPointer(1,4,GL_FLOAT,false,36,12);glEnableVertexAttribArray(1);
            glVertexAttribPointer(2,2,GL_FLOAT,false,36,28);glEnableVertexAttribArray(2);
            atlas=glGenTextures();glBindTexture(GL_TEXTURE_2D,atlas);
            var bytes=MemoryUtil.memAlloc(SIZE*SIZE*4);
            try{for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){int c=bitmap.getRGB(x,y);bytes.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)(c>>>24));}
                bytes.flip();glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,SIZE,SIZE,0,GL_RGBA,GL_UNSIGNED_BYTE,bytes);
            }finally{MemoryUtil.memFree(bytes);}
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);glDisable(GL_CULL_FACE);glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
            int cases=0;
            for(char letter:new char[]{'Ж','ы','Н','о','Z','8'})for(float scale:new float[]{.65f,.85f,1.1f,1.75f})for(float angle:new float[]{0,.37f,1.57f}){
                double min=Double.POSITIVE_INFINITY,max=0;var glyph=glyphs.get((int)letter);
                for(float phase:new float[]{.05f,.25f,.45f,.65f,.85f}){
                    clear();draw(Character.toString(letter),80+phase,80+phase,scale,angle);var result=pixels();double mass=mass(result);
                    double expected=glyph.ink()/255.0*Math.pow(glyph.logicalScale()*scale,2);
                    check(mass>expected*.65&&mass<expected*1.25,"Glyph loses coverage: "+letter+" scale="+scale+" angle="+angle+" mass="+mass+" expected="+expected);
                    min=Math.min(min,mass);max=Math.max(max,mass);
                }
                check(max-min<max*.30,"Glyph flickers across fractional positions: U+"+Integer.toHexString(letter)+" scale="+scale+" angle="+angle+" min="+min+" max="+max);cases++;
            }
            clear();draw("Скорость. Двойной урон. Zombie 0123456789",20,32,.85f,0);var ordinary=pixels();
            // FreeType/intensity providers use red coverage. Their output must match the color bitmap path.
            int intensityAtlas=glGenTextures();glBindTexture(GL_TEXTURE_2D,intensityAtlas);var red=MemoryUtil.memAlloc(SIZE*SIZE);
            try{for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++)red.put((byte)(bitmap.getRGB(x,y)>>>24));red.flip();
                glTexImage2D(GL_TEXTURE_2D,0,GL_R8,SIZE,SIZE,0,GL_RED,GL_UNSIGNED_BYTE,red);
            }finally{MemoryUtil.memFree(red);}
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glUniform1f(u("Intensity"),1);clear();draw("Скорость. Двойной урон. Zombie 0123456789",20,32,.85f,0);
            check(Math.abs(mass(pixels())-mass(ordinary))<.1,"Intensity atlas loses glyph coverage");
            glDeleteTextures(intensityAtlas);glBindTexture(GL_TEXTURE_2D,atlas);glUniform1f(u("Intensity"),0);
            check(glGetUniformLocation(program,"FoilEnabled")==-1,"Old foil lettering material remains");
            check(glGetUniformLocation(program,"StampEnabled")==-1,"Removed latent lettering is still active");
            glUniform2f(u("Burn"),.5f,.317f);clear();draw("Сгорание",20,40,1,0);draw("Сгорание",20,150,1,0);
            var burned=pixels();check(regionMass(burned,0,100)>5&&regionMass(burned,110,H)==0,"Burn leaves floating glyphs");
            glUniform2f(u("Burn"),0,0);glUniform1f(u("Opacity"),.3f);clear();draw("Исчезновение",20,40,1,0);var faded=pixels();
            glUniform1f(u("Opacity"),1);clear();draw("Исчезновение",20,40,1,0);var opaque=pixels();
            check(Math.abs(mass(faded)/mass(opaque)-.3)<.03,"Text opacity disagrees with the card");
            clear();
            draw("Название карты / Card title",18,22,1.5f,0);
            draw("Скорость. Наносит двойной урон строениям.",18,55,1.1f,0);
            draw("Скорость. Наносит двойной урон строениям.",18.35f,82.45f,.85f,0);
            draw("Скорость. Наносит двойной урон строениям.",18.65f,105.25f,.65f,0);
            draw("6    4    3    2    20",18,135,1.25f,0);
            draw("Поворот: текст и цифры",260,130,.85f,.37f);
            draw("Голографическая надпись",18,188,1.35f,0);
            ImageIO.write(pixels(),"png",report.resolve("card-text-preview.png").toFile());
            check(glGetError()==GL_NO_ERROR,"GL error");
            Files.writeString(report.resolve("results.txt"),"PASS "+cases+" glyph/scale/rotation cases, five subpixel positions each; real vanilla Cyrillic/Latin/digits; ordinary ink, burn and opacity.\nGPU: "+glGetString(GL_RENDERER)+"\n");
            System.out.println("PASS card lettering: "+cases+" glyph/scale/rotation cases, fractional positions, ordinary ink, burn, opacity; "+glGetString(GL_RENDERER));
            glDeleteTextures(atlas);glDeleteBuffers(buffer);glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
        }finally{glfwDestroyWindow(window);glfwTerminate();}
    }
    private static BufferedImage atlas(Path project)throws Exception{
        var image=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB);
        String wanted="TOBATTLE Скорость. Наносит двойной урон строениям. Zombie Dev 0123456789 Название карты Card title Поворот текст и цифры Голографическая надпись Сгорание Исчезновение Ж ы Н о Z 8 Д : /";
        var desired=new HashSet<Integer>();wanted.codePoints().forEach(desired::add);desired.remove(32);
        try(var zip=new ZipFile(project.resolve("build/moddev/artifacts/neoforge-21.1.228-client-extra-aka-minecraft-resources.jar").toFile())){
            var json=JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("assets/minecraft/font/include/default.json")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(var entry:json.getAsJsonArray("providers")){
                var provider=entry.getAsJsonObject();if(!provider.get("type").getAsString().equals("bitmap"))continue;
                String file=provider.get("file").getAsString().replace("minecraft:","assets/minecraft/textures/");
                var source=ImageIO.read(zip.getInputStream(zip.getEntry(file)));var rows=provider.getAsJsonArray("chars");
                int columns=rows.get(0).getAsString().codePointCount(0,rows.get(0).getAsString().length()),w=source.getWidth()/columns,h=source.getHeight()/rows.size();
                check(w<=32&&h<=32,"Unexpected bitmap font cell");
                float scale=(provider.has("height")?provider.get("height").getAsFloat():8)/h;
                for(int row=0;row<rows.size();row++){
                    int[] points=rows.get(row).getAsString().codePoints().toArray();
                    for(int col=0;col<points.length;col++){
                        int cp=points[col];if(!desired.contains(cp)||glyphs.containsKey(cp))continue;
                        int at=glyphs.size(),x=(at%16)*32,y=(at/16)*32,max=0;long ink=0;
                        for(int py=0;py<h;py++)for(int px=0;px<w;px++){int argb=source.getRGB(col*w+px,row*h+py);image.setRGB(x+px,y+py,argb);int alpha=argb>>>24;ink+=alpha;if(alpha>0)max=Math.max(max,px+1);}
                        glyphs.put(cp,new Glyph(x,y,w,h,max*scale+1,scale,ink));
                    }
                }
            }
        }
        for(int cp:desired)check(glyphs.containsKey(cp),"Missing vanilla glyph "+Character.toString(cp));
        return image;
    }
    private static void draw(String text,float x,float y,float scale,float angle){
        var data=new ArrayList<Float>();var used=new ArrayList<Glyph>();float cursor=0,c=(float)Math.cos(angle),s=(float)Math.sin(angle);
        for(int cp:text.codePoints().toArray()){
            if(cp==32){cursor+=4;continue;}var glyph=glyphs.get(cp);check(glyph!=null,"Unloaded glyph "+cp);
            float w=glyph.w()*glyph.logicalScale(),h=glyph.h()*glyph.logicalScale();
            float[][] corners={{0,0,0,0},{0,h,0,1},{w,h,1,1},{w,0,1,0}};
            float[] quad=new float[36];int at=0;
            for(var corner:corners){
                float lx=(cursor+corner[0])*scale,ly=corner[1]*scale;
                for(float v:new float[]{x+lx*c-ly*s,y+lx*s+ly*c,0,1,1,1,1,(glyph.x()+corner[2]*glyph.w())/SIZE,(glyph.y()+corner[3]*glyph.h())/SIZE})quad[at++]=v;
            }
            CardGlyphGeometry.expand(quad,new Matrix4f().setOrtho(0,W,H,0,-1,1),W,H);
            for(float value:quad)data.add(value);used.add(glyph);cursor+=glyph.advance();
        }
        var vertices=MemoryUtil.memAllocFloat(data.size());
        try{for(float v:data)vertices.put(v);vertices.flip();glBindBuffer(GL_ARRAY_BUFFER,buffer);glBufferData(GL_ARRAY_BUFFER,vertices,GL_STREAM_DRAW);
            // Independent quads are emitted as triangle fans, matching vanilla's glyph vertex order.
            for(int offset=0;offset<data.size()/9;offset+=4){var glyph=used.get(offset/4);
                glVertexAttribI2i(3,Math.round(glyph.x()/(float)SIZE*65535),Math.round(glyph.y()/(float)SIZE*65535));
                glVertexAttribI2i(4,Math.round((glyph.x()+glyph.w())/(float)SIZE*65535),Math.round((glyph.y()+glyph.h())/(float)SIZE*65535));
                glDrawArrays(GL_TRIANGLE_FAN,offset,4);
            }
        }finally{MemoryUtil.memFree(vertices);}
    }
    private static int u(String name){int value=glGetUniformLocation(program,name);check(value>=0,"Missing uniform "+name);return value;}
    private static int compile(int type,String source){int shader=glCreateShader(type);glShaderSource(shader,source);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
    private static void matrix(String name,Matrix4f matrix){var values=MemoryUtil.memAllocFloat(16);try{matrix.get(values);glUniformMatrix4fv(u(name),false,values);}finally{MemoryUtil.memFree(values);}}
    private static void clear(){glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);}
    private static BufferedImage pixels(){glFinish();var bytes=MemoryUtil.memAlloc(W*H*4);try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);for(int y=0;y<H;y++)for(int x=0;x<W;x++){int at=((H-1-y)*W+x)*4;image.setRGB(x,y,((bytes.get(at+3)&255)<<24)|((bytes.get(at)&255)<<16)|((bytes.get(at+1)&255)<<8)|(bytes.get(at+2)&255));}return image;}finally{MemoryUtil.memFree(bytes);}}
    private static double mass(BufferedImage image){return regionMass(image,0,H);}
    private static double regionMass(BufferedImage image,int start,int end){long sum=0;for(int y=start;y<end;y++)for(int x=0;x<W;x++)sum+=image.getRGB(x,y)>>>24;return sum/255.0;}
    private static long difference(BufferedImage a,BufferedImage b){long sum=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++){int p=a.getRGB(x,y),q=b.getRGB(x,y);for(int shift=0;shift<24;shift+=8)sum+=Math.abs(((p>>shift)&255)-((q>>shift)&255));}return sum;}
}
