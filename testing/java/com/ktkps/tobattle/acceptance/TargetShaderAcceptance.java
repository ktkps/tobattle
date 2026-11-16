package com.ktkps.tobattle.acceptance;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Actual target GLSL in a hidden context, without starting Minecraft or a visible window. */
public final class TargetShaderAcceptance {
    private static final int W=480,H=320;
    public static void main(String[] args)throws Exception{
        var root=Path.of(args[0]);var report=Path.of(args[1]);Files.createDirectories(report);
        check(glfwInit(),"GLFW unavailable");glfwDefaultWindowHints();glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Target shader verification",0,0);check(window!=0,"Hidden GL context unavailable");
        try{
            glfwMakeContextCurrent(window);GL.createCapabilities();
            var shaders=root.resolve("src/main/resources/assets/tobattle/shaders/core");
            int vertex=compile(GL_VERTEX_SHADER,Files.readString(shaders.resolve("attack_target.vsh")));
            int fragment=compile(GL_FRAGMENT_SHADER,Files.readString(shaders.resolve("attack_target.fsh")));
            int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
            glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
            glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);
            var matrix=MemoryUtil.memAllocFloat(16);
            try{
                new Matrix4f().get(matrix);glUniformMatrix4fv(u(program,"ModelViewMat"),false,matrix);
                new Matrix4f().setOrtho(0,W,H,0,-1,1).get(matrix);glUniformMatrix4fv(u(program,"ProjMat"),false,matrix);
            }finally{MemoryUtil.memFree(matrix);}
            glUniform4f(u(program,"ColorModulator"),1,1,1,1);
            glUniform3f(u(program,"Tint"),.3f,.94f,.72f);glUniform1f(u(program,"Opacity"),.88f);
            glBindVertexArray(glGenVertexArrays());glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());
            glBufferData(GL_ARRAY_BUFFER,new float[]{0,0,0,0,0,1,1,1,1, 0,H,0,0,H,1,1,1,1,
                    W,H,0,W,H,1,1,1,1, W,0,0,W,0,1,1,1,1},GL_STATIC_DRAW);
            glVertexAttribPointer(0,3,GL_FLOAT,false,36,0);glEnableVertexAttribArray(0);
            glVertexAttribPointer(1,2,GL_FLOAT,false,36,12);glEnableVertexAttribArray(1);
            glVertexAttribPointer(2,4,GL_FLOAT,false,36,20);glEnableVertexAttribArray(2);
            glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);
            var first=frame(program,0);var second=frame(program,.7f);
            check(alpha(first,140,160)==0&&alpha(first,340,160)==0,"Glow covers a card centre");
            check(visibleIn(first,105,97,175,105)>120,"Missing full top rim");
            check(visibleIn(first,305,217,375,225)>120,"Missing enemy bottom rim");
            check(visibleIn(first,97,108,104,135)>40,"Missing upper third of side rim");
            check(visibleIn(first,97,155,104,205)==0,"Glow spreads too far down the side");
            check(visibleIn(first,377,185,384,213)>40,"Missing enemy lower side rim");
            check(visibleIn(first,220,95,260,225)==0,"Connecting line remains");
            int white=first.getRGB(140,100),red=first.getRGB(340,220);
            check(((white>>16)&255)>70&&Math.abs(((white>>16)&255)-((white>>8)&255))<10&&Math.abs(((white>>8)&255)-(white&255))<10,"Damage prediction is not white");
            check(((red>>16)&255)>2*((red>>8)&255)&&((red>>16)&255)>2*(red&255),"Lethal prediction is not red");
            check(alpha(first,100,110)>alpha(first,100,125)&&alpha(first,100,125)>alpha(first,100,138),"Side light ends abruptly instead of fading");
            check(alpha(first,140,100)<220,"Rim is an opaque white strip");
            check(difference(first,second)>100,"Prediction has no subtle motion");
            executing=true;var strike=frame(program,.7f);executing=false;check(alphaMass(strike)>alphaMass(second)*1.15,"Impact does not flash");
            rotation=.6f;var rotated=frame(program,.7f);rotation=0;check(difference(second,rotated)>20000,"Rim does not rotate with the card");
            targetX=170;var overlap=frame(program,.7f);targetX=340;check(alphaMass(overlap)>10000,"Overlap extinguishes the material");
            ImageIO.write(first,"png",report.resolve("prediction-white-red.png").toFile());ImageIO.write(strike,"png",report.resolve("contact-flash.png").toFile());ImageIO.write(rotated,"png",report.resolve("rotated-rim.png").toFile());
            var composed=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);var g=composed.createGraphics();
            g.setColor(new Color(0x151D24));g.fillRect(0,0,W,H);g.setPaint(new GradientPaint(0,100,new Color(0x31465B),0,220,new Color(0x202D3C)));
            g.fillRoundRect(100,100,80,120,10,10);g.fillRoundRect(300,100,80,120,10,10);g.setColor(new Color(0x63717D));g.drawRoundRect(100,100,80,120,10,10);g.drawRoundRect(300,100,80,120,10,10);g.drawImage(first,0,0,null);g.dispose();ImageIO.write(composed,"png",report.resolve("soft-rim-composite.png").toFile());
            Files.writeString(report.resolve("results.txt"),"PASS full facing rim, one-third sides, white damage, red lethal, contact flash, rotation, overlap and clear centres.\nGPU: "+glGetString(GL_RENDERER)+"\n");
            System.out.println("PASS combat rim shader: white/red prediction, side extent, impact flash and rotation; "+glGetString(GL_RENDERER));
            glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
        }finally{glfwDestroyWindow(window);glfwTerminate();}
    }
    private static float targetX=340,rotation;
    private static boolean executing;
    private static void mark(int program,float x,boolean receiving){
        glUniform4f(u(program,"Card"),x,160,40,60);
        glUniform1f(u(program,"Angle"),rotation);
        float sign=receiving?-1:1;
        glUniform2f(u(program,"Normal"),sign*(float)Math.sin(rotation),-sign*(float)Math.cos(rotation));
        glUniform3f(u(program,"Tint"),1,receiving?.12f:1,receiving?.08f:1);
        glUniform3f(u(program,"Mark"),5,receiving?1:0,executing?1:0);
        glDrawArrays(GL_TRIANGLE_FAN,0,4);
    }
    private static int visibleIn(BufferedImage image,int x0,int y0,int x1,int y1){int count=0;for(int y=y0;y<y1;y++)for(int x=x0;x<x1;x++)if(alpha(image,x,y)>8)count++;return count;}
    private static long alphaMass(BufferedImage image){long sum=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++)sum+=alpha(image,x,y);return sum;}
    private static long difference(BufferedImage a,BufferedImage b){
        long sum=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++){int first=a.getRGB(x,y),second=b.getRGB(x,y);for(int shift=0;shift<32;shift+=8)sum+=Math.abs(((first>>>shift)&255)-((second>>>shift)&255));}return sum;
    }
    private static int u(int program,String name){int result=glGetUniformLocation(program,name);check(result>=0,"Missing uniform "+name);return result;}
    private static int compile(int type,String source){int shader=glCreateShader(type);glShaderSource(shader,source);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
    private static int alpha(BufferedImage image,int x,int y){return image.getRGB(x,y)>>>24;}
    private static BufferedImage frame(int program,float time){
        glUniform1f(u(program,"EffectTime"),time);glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glEnable(GL_BLEND);glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);mark(program,140,false);mark(program,targetX,true);glFinish();
        var pixels=MemoryUtil.memAlloc(W*H*4);
        try{
            glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,pixels);var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){int at=((H-1-y)*W+x)*4;
                int alpha=pixels.get(at+3)&255;
                int r=alpha==0?0:Math.min(255,(pixels.get(at)&255)*255/alpha);
                int g=alpha==0?0:Math.min(255,(pixels.get(at+1)&255)*255/alpha);
                int b=alpha==0?0:Math.min(255,(pixels.get(at+2)&255)*255/alpha);
                image.setRGB(x,y,(alpha<<24)|(r<<16)|(g<<8)|b);}
            return image;
        }finally{MemoryUtil.memFree(pixels);}
    }
}


