package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.acceptance.ShaderSource;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Draws the shipped rarity shader in the existing hidden GL context, with production geometry/timing. */
final class CardRarityEmblemAcceptance {
    private static final int W=576,H=800;
    private CardRarityEmblemAcceptance(){}
    static Map<CardComposition.Rarity,BufferedImage> run(Path project,Path report)throws Exception{
        double glint=timing();var source=project.resolve("src/main/resources/assets/tobattle/shaders/core");
        int vertex=compile(GL_VERTEX_SHADER,ShaderSource.read(source,"card_foil.vsh"));
        int fragment=compile(GL_FRAGMENT_SHADER,ShaderSource.read(source,"card_rarity.fsh"));
        int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);
        glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");glBindAttribLocation(program,2,"Color");
        glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));
        int oldFbo=glGetInteger(GL_FRAMEBUFFER_BINDING),oldProgram=glGetInteger(GL_CURRENT_PROGRAM),oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int[] viewport=new int[4];glGetIntegerv(GL_VIEWPORT,viewport);
        int vao=glGenVertexArrays(),buffer=glGenBuffers(),texture=glGenTextures(),fbo=glGenFramebuffers();
        var prints=new EnumMap<CardComposition.Rarity,BufferedImage>(CardComposition.Rarity.class);
        try{
            glUseProgram(program);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,buffer);
            glBufferData(GL_ARRAY_BUFFER,new float[]{67,141,0,67/144f,141/200f, 67,147,0,67/144f,147/200f,
                    77,147,0,77/144f,147/200f, 77,141,0,77/144f,141/200f},GL_STATIC_DRAW);
            glVertexAttribPointer(0,3,GL_FLOAT,false,20,0);glEnableVertexAttribArray(0);
            glVertexAttribPointer(1,2,GL_FLOAT,false,20,12);glEnableVertexAttribArray(1);
            glBindTexture(GL_TEXTURE_2D,texture);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,W,H,0,GL_RGBA,GL_UNSIGNED_BYTE,(ByteBuffer)null);
            glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Incomplete rarity target");
            var matrix=MemoryUtil.memAllocFloat(16);
            try{
                new Matrix4f().get(matrix);glUniformMatrix4fv(u(program,"ModelViewMat"),false,matrix);
                new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(u(program,"ProjMat"),false,matrix);
            }finally{MemoryUtil.memFree(matrix);}
            glUniform3f(u(program,"FoilLight"),0,0,0);glUniform1f(u(program,"CollectorFinish"),0);
            glUniform2f(u(program,"Burn"),0,0);glUniform1f(u(program,"Opacity"),1);glUniform1f(u(program,"Brightness"),1);
            glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);glDisable(GL_CULL_FACE);glDisable(GL_BLEND);glDisable(GL_SCISSOR_TEST);
            for(var rarity:CardComposition.Rarity.values()){
                configure(program,rarity,0,false);var image=frame();prints.put(rarity,image);
                equal(1,components(image));
                for(int y=141*4;y<147*4;y++)for(int x=67*4;x<77*4;x++){
                    equal(image.getRGB(x/4*4,y/4*4),image.getRGB(x,y));
                    check(alpha(image,x,y)==0||alpha(image,x,y)==255,"Crystal has a softened pixel edge");
                }
                for(int y=0;y<H;y++)for(int x=0;x<W;x++)if(alpha(image,x,y)>0){
                    check(x>=67*4&&x<77*4&&y>=141*4&&y<147*4,"Crystal escapes nameplate socket");
                }
            }
            var rare=prints.get(CardComposition.Rarity.RARE);var legend=prints.get(CardComposition.Rarity.LEGENDARY);
            for(var image:prints.values())for(int y=0;y<H;y++)for(int x=0;x<W;x++)
                equal(alpha(rare,x,y),alpha(image,x,y));
            int green=rare.getRGB(72*4,144*4);
            check((green>>8&255)>(green>>16&255)*2&&(green>>8&255)>(green&255)*2,"Rare crystal is not green");
            int common=prints.get(CardComposition.Rarity.COMMON).getRGB(72*4,144*4);
            check(Math.abs((common>>8&255)-(common>>16&255))<20&&Math.abs((common&255)-(common>>16&255))<25,"Common crystal is not neutral white");
            for(var image:prints.values()){
                check(luminance(image.getRGB(71*4,141*4))>luminance(image.getRGB(71*4,146*4))*1.8,"Crystal lacks a light crown and dark lower bevel");
            }
            int mythic=prints.get(CardComposition.Rarity.MYTHIC).getRGB(72*4,144*4);
            check((mythic&255)>(mythic>>8&255)&&(mythic>>16&255)>(mythic>>8&255),"Mythic crystal is not amethyst/rose");
            var colours=new HashSet<Integer>();
            var facetColours=new HashSet<Integer>();
            for(int i=0;i<16;i++){
                configure(program,CardComposition.Rarity.LEGENDARY,i*1.2,false);var image=frame();
                colours.add(image.getRGB(72*4,144*4));
                int bevel=image.getRGB(76*4,143*4);
                facetColours.add(bevel);
                check((bevel>>16&255)>(bevel>>8&255)&&(bevel>>8&255)>=(bevel&255),"Legendary refraction leaves the fire palette");
                int core=image.getRGB(72*4,144*4);
                check((core>>16&255)>(core>>8&255)&&(core>>8&255)>(core&255),"Legendary energy leaves its orange/yellow palette");
            }
            check(colours.size()>4&&facetColours.size()>4,"Colour does not flow across legendary facets");
            facetColours.clear();
            for(int i=0;i<16;i++){configure(program,CardComposition.Rarity.MYTHIC,i*1.2,false);facetColours.add(frame().getRGB(76*4,143*4));}
            check(facetColours.size()>4,"Colour does not flow across mythic facets");
            configure(program,CardComposition.Rarity.LEGENDARY,glint,false);var steady=frame();
            configure(program,CardComposition.Rarity.LEGENDARY,glint,true);var reflected=frame();
            check(regionMass(reflected,68,76)>regionMass(steady,68,76),"Facet glint does not brighten crystal");
            configure(program,CardComposition.Rarity.LEGENDARY,glint+.35,true);var recovered=frame();
            configure(program,CardComposition.Rarity.LEGENDARY,glint+.35,false);check(same(recovered,frame()),"Crystal does not recover after glint");
            for(var rarity:CardComposition.Rarity.values()){
                configure(program,rarity,0,false);var start=frame();
                configure(program,rarity,1.7,false);var moving=frame();check(!same(start,moving),"Missing internal energy in "+rarity);
                configure(program,rarity,1.7,false);check(same(moving,frame()),"Paused energy is not deterministic");
                for(int y=0;y<H;y++)for(int x=0;x<W;x++)equal(alpha(start,x,y),alpha(moving,x,y));
            }
            for(var rarity:CardComposition.Rarity.values()){
                configure(program,rarity,1.7,false);
                glUniform3f(u(program,"FoilLight"),-1,-1,.2f);var ordinary=frame();
                glUniform3f(u(program,"FoilLight"),1,1,-.2f);check(same(ordinary,frame()),"Ordinary crystal responds to collector light");
                glUniform1f(u(program,"CollectorFinish"),1);var first=frame();
                glUniform3f(u(program,"FoilLight"),-1,-1,.2f);var second=frame();
                check(!same(first,second),"Collector crystal lacks pose response: "+rarity);
                int max=0;
                for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                    equal(alpha(ordinary,x,y),alpha(second,x,y));
                    int before=ordinary.getRGB(x,y),after=first.getRGB(x,y);
                    for(int shift=0;shift<=16;shift+=8)max=Math.max(max,Math.abs((before>>shift&255)-(after>>shift&255)));
                }
                check(max>0&&max<=31,"Collector facet reflection is missing or too strong");
                glUniform1f(u(program,"CollectorFinish"),0);
            }
            glUniform3f(u(program,"FoilLight"),0,0,0);
            configure(program,CardComposition.Rarity.LEGENDARY,0,false);
            glUniform1f(u(program,"Opacity"),.3f);var faded=frame();check(Math.abs(mass(faded)/mass(legend)-.3)<.03,"Emblem fade differs from card fade");
            glUniform1f(u(program,"Opacity"),1);glUniform2f(u(program,"Burn"),1,0);equal(0.0,mass(frame()));glUniform2f(u(program,"Burn"),0,0);
            var strip=new BufferedImage(W*5,H,BufferedImage.TYPE_INT_ARGB);var g=strip.createGraphics();
            try{double[] times={glint-.2,glint-.045,glint,glint+.045,glint+.2};
                for(int i=0;i<times.length;i++){configure(program,CardComposition.Rarity.LEGENDARY,times[i],true);g.drawImage(frame(),i*W,0,null);}
            }finally{g.dispose();}
            ImageIO.write(strip,"png",report.resolve("legendary-crystal-glint.png").toFile());
            check(glGetError()==GL_NO_ERROR,"OpenGL error in rarity print");
        }finally{
            glBindFramebuffer(GL_FRAMEBUFFER,oldFbo);glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);glUseProgram(oldProgram);glBindVertexArray(oldVao);
            glDeleteFramebuffers(fbo);glDeleteTextures(texture);glDeleteBuffers(buffer);glDeleteVertexArrays(vao);glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
        }
        System.out.println("PASS rarity GLSL: four stepped settings, crystal colours, rare facet glint, identical silhouettes, nameplate bounds, burn and opacity");
        return prints;
    }
    private static double timing(){
        int active=0,events=0;double center=-1,start=0;float nearest=Float.MAX_VALUE,previous=CardRarityEmblem.NO_GLINT;
        for(int i=0;i<24000;i++){
            double time=i*.005;float value=CardRarityEmblem.glintPosition(1234,time);
            equal(value,CardRarityEmblem.glintPosition(1234,time));
            if(value!=CardRarityEmblem.NO_GLINT){
                active++;check(value>=-1.75f&&value<=1.75f,"Glint outside crossing range");
                if(previous==CardRarityEmblem.NO_GLINT){if(events>0)check(time-start>5,"Glints too frequent");start=time;events++;}
                else check(value>previous,"Glint reverses mid-crossing");
                if(Math.abs(value)<nearest){nearest=Math.abs(value);center=time;}
            }else if(previous!=CardRarityEmblem.NO_GLINT)check(time-start<=.285,"Glint lasts too long");
            previous=value;
        }
        check(active>0&&active<1200&&events>=8&&nearest<.05,"Missing occasional 280 ms facet glints");return center;
    }
    private static void configure(int program,CardComposition.Rarity rarity,double time,boolean animate){
        glUniform2f(u(program,"Flow"),CardRarityEmblem.flowPhase(time),CardRarityEmblem.copyPhase(1234));
        glUniform1f(u(program,"Tier"),rarity.ordinal());
        glUniform1f(u(program,"Glint"),animate&&rarity==CardComposition.Rarity.LEGENDARY?CardRarityEmblem.glintPosition(1234,time):CardRarityEmblem.NO_GLINT);
    }
    private static BufferedImage frame(){
        glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);glDrawArrays(GL_TRIANGLE_FAN,0,4);
        var bytes=MemoryUtil.memAlloc(W*H*4);var image=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
        try{glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bytes);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){int p=((H-1-y)*W+x)*4;image.setRGB(x,y,Byte.toUnsignedInt(bytes.get(p+3))<<24|Byte.toUnsignedInt(bytes.get(p))<<16|Byte.toUnsignedInt(bytes.get(p+1))<<8|Byte.toUnsignedInt(bytes.get(p+2)));}
        }finally{MemoryUtil.memFree(bytes);}return image;
    }
    private static int components(BufferedImage image){
        int result=0;boolean inside=false;for(int x=0;x<W;x++){boolean ink=false;for(int y=0;y<H;y++)if(alpha(image,x,y)>32){ink=true;break;}if(ink&&!inside)result++;inside=ink;}return result;
    }
    private static int alpha(BufferedImage image,int x,int y){return image.getRGB(x,y)>>>24;}
    private static double regionMass(BufferedImage image,int left,int right){double mass=0;for(int y=0;y<H;y++)for(int x=left*4;x<right*4;x++){int c=image.getRGB(x,y);mass+=(c>>16&255)+(c>>8&255)+(c&255);}return mass;}
    private static int luminance(int c){return (c>>16&255)+(c>>8&255)+(c&255);}
    private static double mass(BufferedImage image){double mass=0;for(int y=0;y<H;y++)for(int x=0;x<W;x++)mass+=alpha(image,x,y);return mass;}
    private static boolean same(BufferedImage a,BufferedImage b){for(int y=0;y<H;y++)for(int x=0;x<W;x++)if(a.getRGB(x,y)!=b.getRGB(x,y))return false;return true;}
    private static int u(int program,String name){int value=glGetUniformLocation(program,name);check(value>=0,"Missing rarity uniform "+name);return value;}
    private static int compile(int kind,String text){int shader=glCreateShader(kind);glShaderSource(shader,text);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
}
