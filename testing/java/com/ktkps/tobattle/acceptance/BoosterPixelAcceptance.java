package com.ktkps.tobattle.acceptance;

import java.nio.*;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Actual production mesh/material at low resolution, then the shipped depth-aware compositor. */
final class BoosterPixelAcceptance {
    private static final int W=432,H=600;
    static void run(Path project,Path report,int material,int count)throws Exception{
        int oldFbo=glGetInteger(GL_FRAMEBUFFER_BINDING),oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING),oldBuffer=glGetInteger(GL_ARRAY_BUFFER_BINDING),oldProgram=glGetInteger(GL_CURRENT_PROGRAM),oldActive=glGetInteger(GL_ACTIVE_TEXTURE);
        int[] viewport=new int[4];glGetIntegerv(GL_VIEWPORT,viewport);int[] textures=new int[3];
        for(int i=0;i<3;i++){glActiveTexture(GL_TEXTURE0+i);textures[i]=glGetInteger(GL_TEXTURE_BINDING_2D);}glActiveTexture(GL_TEXTURE0);
        int lowColor=texture(W,H,false),lowDepth=texture(W,H,true),highColor=texture(W,H,false),highDepth=texture(W,H,true);
        int sharpColor=texture(W,H,false);
        int low=framebuffer(lowColor,lowDepth),high=framebuffer(highColor,highDepth);
        var core=project.resolve("src/main/resources/assets/tobattle/shaders/core");
        int vertex=compile(GL_VERTEX_SHADER,Files.readString(core.resolve("booster_pixel.vsh"))),fragment=compile(GL_FRAGMENT_SHADER,Files.readString(core.resolve("booster_pixel.fsh")));
        int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));
        int vao=glGenVertexArrays(),buffer=glGenBuffers();
        try{
            glBindFramebuffer(GL_FRAMEBUFFER,low);glViewport(0,0,W/2,H/2);glUseProgram(material);glBindVertexArray(oldVao);glBindBuffer(GL_ARRAY_BUFFER,oldBuffer);
            for(int i=0;i<3;i++){glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,textures[i]);}glActiveTexture(GL_TEXTURE0);
            matrix(material,"ProjMat",new Matrix4f().setOrtho(-.36f,.36f,-.5f,.5f,-4,4));matrix(material,"ModelViewMat",new Matrix4f().rotateY(.34f));
            glEnable(GL_DEPTH_TEST);glDepthMask(true);glDepthFunc(GL_LEQUAL);glDisable(GL_BLEND);glDisable(GL_CULL_FACE);glClearColor(0,0,0,0);glClearDepth(1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glDrawArrays(GL_TRIANGLES,0,count);
            byte[] source=rgba(W/2,H/2);float[] sourceDepth=depth(W/2,H/2);
            glUseProgram(program);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glBufferData(GL_ARRAY_BUFFER,new float[]{-1,-1,0,0,0, 1,-1,0,1,0, 1,1,0,1,1, -1,1,0,0,1},GL_STATIC_DRAW);
            for(Object[] attr:new Object[][]{{"Position",3,0},{"UV0",2,12}}){int location=glGetAttribLocation(program,(String)attr[0]);glEnableVertexAttribArray(location);glVertexAttribPointer(location,(int)attr[1],GL_FLOAT,false,20,(int)attr[2]);}
            glUniform1i(glGetUniformLocation(program,"Sampler0"),0);glUniform1i(glGetUniformLocation(program,"DepthSampler"),1);glUniform2f(glGetUniformLocation(program,"UvScale"),.5f,.5f);
            glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,lowColor);glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D,lowDepth);
            glBindFramebuffer(GL_FRAMEBUFFER,high);glViewport(0,0,W,H);glClearColor(.025f,.035f,.055f,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
            var pixels=rgba(W,H);var writtenDepth=depth(W,H);int occupied=0;
            for(int y=0;y<H;y+=2)for(int x=0;x<W;x+=2){
                int cell=(y/2*(W/2)+x/2),base=(y*W+x)*4;
                for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++)for(int c=0;c<4;c++)check(pixels[base+c]==pixels[((y+dy)*W+x+dx)*4+c],"Pixel compositor smooths or shifts a screen cell");
                if(Byte.toUnsignedInt(source[cell*4+3])>0){occupied++;check(Math.abs(writtenDepth[y*W+x]-sourceDepth[cell])<.000001f,"Pixel compositor loses actual 3D surface depth");}
            }
            check(occupied>1000,"Pixel pass lost the booster silhouette");
            var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){int i=((H-1-y)*W+x)*4;image.setRGB(x,y,(Byte.toUnsignedInt(pixels[i])<<16)|(Byte.toUnsignedInt(pixels[i+1])<<8)|Byte.toUnsignedInt(pixels[i+2]));}
            ImageIO.write(image,"png",report.resolve("booster-pixelated.png").toFile());
            // A full-resolution ink mask restores printing without restoring the smooth silhouette.
            var sharp=MemoryUtil.memAlloc(W*H*4);
            try{
                for(int y=0;y<H;y++)for(int x=0;x<W;x++)sharp.put((byte)255).put((byte)0).put((byte)0).put((byte)(x>W/3&&x<W*2/3?255:127));
                sharp.flip();glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,sharpColor);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,sharp);
            }finally{MemoryUtil.memFree(sharp);}
            glUniform2f(glGetUniformLocation(program,"PrintGrid"),W,H);
            glUniform1i(glGetUniformLocation(program,"SharpSampler"),2);glUniform2f(glGetUniformLocation(program,"SharpUvScale"),1,1);
            glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);var layered=rgba(W,H);int restored=0;
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                int i=(y*W+x)*4,cell=(y/2*(W/2)+x/2)*4;
                if(Byte.toUnsignedInt(source[cell+3])==0){check(layered[i]==pixels[i],"Sharp print escapes pixel silhouette");continue;}
                if(x>W/3&&x<W*2/3){check(Byte.toUnsignedInt(layered[i])==255&&layered[i+1]==0,"Sharp printing was pixelated or discarded");restored++;}
                else for(int c=0;c<3;c++)check(layered[i+c]==pixels[i+c],"Sharp layer changes unprinted material");
            }
            check(restored>1000,"Missing sharp-print coverage");
            glClearDepth(0);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);var occluder=rgba(W,H);glDrawArrays(GL_TRIANGLE_FAN,0,4);
            check(java.util.Arrays.equals(occluder,rgba(W,H)),"Pixel booster draws through foreground world geometry");
            check(glGetError()==GL_NO_ERROR,"GL error in booster pixel pass");
            System.out.println("PASS booster pixel pass: actual low-resolution mesh, sharp 2x2 cells, preserved surface depth and foreground occlusion");
        }finally{
            glClearDepth(1);glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);glDeleteVertexArrays(vao);glDeleteBuffers(buffer);glDeleteFramebuffers(low);glDeleteFramebuffers(high);
            for(int texture:new int[]{lowColor,lowDepth,highColor,highDepth,sharpColor})glDeleteTextures(texture);
            glBindFramebuffer(GL_FRAMEBUFFER,oldFbo);glBindVertexArray(oldVao);glBindBuffer(GL_ARRAY_BUFFER,oldBuffer);glUseProgram(oldProgram);glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);
            for(int i=0;i<3;i++){glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,textures[i]);}glActiveTexture(oldActive);
        }
    }
    private static int texture(int width,int height,boolean depth){int id=glGenTextures();glBindTexture(GL_TEXTURE_2D,id);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);glTexImage2D(GL_TEXTURE_2D,0,depth?GL_DEPTH_COMPONENT24:GL_RGBA8,width,height,0,depth?GL_DEPTH_COMPONENT:GL_RGBA,GL_FLOAT,(ByteBuffer)null);return id;}
    private static int framebuffer(int color,int depth){int fbo=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth,0);check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Incomplete pixel framebuffer");return fbo;}
    private static byte[] rgba(int w,int h){var data=MemoryUtil.memAlloc(w*h*4);try{glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,data);byte[] out=new byte[data.remaining()];data.get(out);return out;}finally{MemoryUtil.memFree(data);}}
    private static float[] depth(int w,int h){var data=MemoryUtil.memAllocFloat(w*h);try{glReadPixels(0,0,w,h,GL_DEPTH_COMPONENT,GL_FLOAT,data);float[] out=new float[data.remaining()];data.get(out);return out;}finally{MemoryUtil.memFree(data);}}
    private static int compile(int type,String source){int shader=glCreateShader(type);glShaderSource(shader,source);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
    private static void matrix(int program,String name,Matrix4f matrix){var data=MemoryUtil.memAllocFloat(16);try{matrix.get(data);glUniformMatrix4fv(glGetUniformLocation(program,name),false,data);}finally{MemoryUtil.memFree(data);}}
}
