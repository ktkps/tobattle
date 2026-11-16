package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.CardDefinition;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import java.nio.file.*;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Actual production GPU generator compared with the preceding CPU print/data values. */
public final class CardArtBakeAcceptance {
    private static int compile(int kind,String source){int shader=glCreateShader(kind);glShaderSource(shader,source);glCompileShader(shader);check(glGetShaderi(shader,GL_COMPILE_STATUS)!=0,glGetShaderInfoLog(shader));return shader;}
    public static void run(Path project)throws Exception{
        var core=project.resolve("src/main/resources/assets/tobattle/shaders/core");
        int vertex=compile(GL_VERTEX_SHADER,Files.readString(core.resolve("card_art.vsh"))),fragment=compile(GL_FRAGMENT_SHADER,Files.readString(core.resolve("card_art.fsh")));
        int program=glCreateProgram();glAttachShader(program,vertex);glAttachShader(program,fragment);glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV0");
        glLinkProgram(program);check(glGetProgrami(program,GL_LINK_STATUS)!=0,glGetProgramInfoLog(program));glUseProgram(program);
        var matrix=MemoryUtil.memAllocFloat(16);var pixels=MemoryUtil.memAlloc(288*400*4);var mesh=MemoryUtil.memAllocFloat(20);
        int vao=glGenVertexArrays(),vbo=glGenBuffers(),target=glGenFramebuffers(),texture=glGenTextures();
        try{
            new Matrix4f().get(matrix);glUniformMatrix4fv(u(program,"ModelViewMat"),false,matrix);
            new Matrix4f().setOrtho(0,144,200,0,-1,1).get(matrix);glUniformMatrix4fv(u(program,"ProjMat"),false,matrix);
            mesh.put(new float[]{0,0,0,0,0,0,200,0,0,1,144,200,0,1,1,144,0,0,1,0}).flip();
            glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);glBufferData(GL_ARRAY_BUFFER,mesh,GL_STATIC_DRAW);
            glVertexAttribPointer(0,3,GL_FLOAT,false,20,0);glEnableVertexAttribArray(0);glVertexAttribPointer(1,2,GL_FLOAT,false,20,12);glEnableVertexAttribArray(1);
            glBindTexture(GL_TEXTURE_2D,texture);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,288,400,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
            glBindFramebuffer(GL_FRAMEBUFFER,target);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"Bake framebuffer incomplete");
            glViewport(0,0,288,400);glDisable(GL_BLEND);glDisable(GL_DEPTH_TEST);glDisable(GL_CULL_FACE);glDisable(GL_SCISSOR_TEST);
            int samples=0,maxDifference=0;long started=System.nanoTime();
            for(var type:CardDefinition.Type.values())for(int palette:new int[]{0,3,8,13})for(int variation:new int[]{0,7}){
                var scene=CardArtStage.collectible(type).scene();var colors=CardBgGenerator.PALETTES[palette];
                glUniform2f(u(program,"SceneFocus"),scene.focusX(),scene.focusY());glUniform2f(u(program,"SceneRadius"),scene.radiusX(),scene.radiusY());
                glUniform4f(u(program,"SceneFlow"),scene.angle(),scene.bend(),scene.twist(),scene.groundY());
                glUniform1f(u(program,"Variation"),variation);
                color(program,"PaletteDark",colors[0]);color(program,"PaletteMid",colors[1]);color(program,"PaletteLight",colors[2]);
                {
                    glDrawArrays(GL_TRIANGLE_FAN,0,4);
                    pixels.clear();glReadPixels(0,0,288,400,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
                    for(int y=3;y<400;y+=17)for(int x=2;x<288;x+=13){
                        var reference=CardFoilArtReference.sample(type,palette,variation,(x+.5f)/288,(y+.5f)/400);
                        int expected=reference.color(),index=(y*288+x)*4;
                        for(int channel=0;channel<4;channel++){
                            int shift=channel==3?24:16-channel*8;
                            int delta=Math.abs((expected>>>shift&255)-Byte.toUnsignedInt(pixels.get(index+channel)));maxDifference=Math.max(maxDifference,delta);
                            check(delta<=2,"GPU artwork changed: "+type+" palette="+palette+" variation="+variation+" x="+x+" y="+y+" delta="+delta);
                        }
                        samples++;
                    }
                }
            }
            System.out.println("PASS GPU artwork bake: "+samples+" colour samples, maximum channel difference "+maxDifference+"/255; verification "+((System.nanoTime()-started)/1_000_000)+" ms");
        }finally{
            glBindFramebuffer(GL_FRAMEBUFFER,0);glViewport(0,0,432,600);glUseProgram(0);glBindVertexArray(0);
            glDeleteTextures(texture);glDeleteFramebuffers(target);glDeleteBuffers(vbo);glDeleteVertexArrays(vao);glDeleteProgram(program);glDeleteShader(vertex);glDeleteShader(fragment);
            MemoryUtil.memFree(matrix);MemoryUtil.memFree(mesh);MemoryUtil.memFree(pixels);
        }
    }
    private static int u(int program,String name){int result=glGetUniformLocation(program,name);check(result>=0,"Missing artwork uniform "+name);return result;}
    private static void color(int program,String name,int color){glUniform3f(u(program,name),(color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f);}
}
