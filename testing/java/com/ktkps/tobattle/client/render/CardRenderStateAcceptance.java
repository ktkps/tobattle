package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static org.lwjgl.opengl.GL32.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** A world draw must see identical lighting/textures on capture and cache-hit frames. */
public final class CardRenderStateAcceptance {
    public static void run(){
        RenderSystem.initRenderThread();
        int[] textures={glGenTextures(),glGenTextures(),glGenTextures()};
        var first=new Vector3f(.2f,1,-.7f).normalize();var second=new Vector3f(-.2f,1,.7f).normalize();
        try{
            for(int i=0;i<3;i++){
                RenderSystem.activeTexture(GL_TEXTURE0+i);GlStateManager._bindTexture(textures[i]);RenderSystem.setShaderTexture(i,textures[i]);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            }
            RenderSystem.activeTexture(GL_TEXTURE2);RenderSystem.setShaderLights(first,second);
            RenderSystem.setShaderColor(.8f,.7f,.6f,1);RenderSystem.setTextureMatrix(new Matrix4f().translation(.1f,.2f,0));
            RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.enableCull();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            for(int iteration=0;iteration<6;iteration++){
                try(var scope=new GuiRenderScope(()->{})){
                    Lighting.setupForEntityInInventory();
                    try(var nested=new GuiRenderScope(()->{})){
                        RenderSystem.setShaderLights(new Vector3f(-.65f,-.85f,1),new Vector3f(.65f,-.15f,.35f));
                        for(int i=0;i<3;i++){RenderSystem.activeTexture(GL_TEXTURE0+i);GlStateManager._bindTexture(0);RenderSystem.setShaderTexture(i,0);}
                        RenderSystem.setShaderColor(1,1,1,.5f);RenderSystem.resetTextureMatrix();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
                        if(iteration%2==0)throw new ProbeFailure();
                    }
                }catch(ProbeFailure expected){}
                check(first.equals(RenderSystem.shaderLightDirections[0])&&second.equals(RenderSystem.shaderLightDirections[1]),"Portrait lighting leaks into the world/hand");
                check(glGetInteger(GL_ACTIVE_TEXTURE)==GL_TEXTURE2,"Active texture unit leaked");
                for(int i=0;i<3;i++){
                    check(RenderSystem.getShaderTexture(i)==textures[i],"Shader texture leaked on unit "+i);
                    RenderSystem.activeTexture(GL_TEXTURE0+i);check(glGetInteger(GL_TEXTURE_BINDING_2D)==textures[i],"Bound texture leaked on unit "+i);
                }
                RenderSystem.activeTexture(GL_TEXTURE2);
                check(glIsEnabled(GL_DEPTH_TEST)&&glGetBoolean(GL_DEPTH_WRITEMASK)&&glIsEnabled(GL_CULL_FACE),"World depth/culling leaked");
                check(Math.abs(RenderSystem.getShaderColor()[0]-.8f)<.00001f,"World tint leaked");
                check(Math.abs(RenderSystem.getTextureMatrix().m30()-.1f)<.00001f,"Texture matrix leaked");
            }
            long snapshots=CardRenderMetrics.scopeCount();
            try(var cards=CardRenderPass.begin(()->{})){
                for(int i=0;i<40;i++)try(var card=CardRenderPass.begin(()->{})){
                    for(int layer=0;layer<6;layer++)try(var part=CardRenderPass.begin(()->{})){
                        RenderSystem.disableBlend();RenderSystem.setShaderColor(.3f,.5f,.7f,.2f);
                    }
                    check(!glIsEnabled(GL_DEPTH_TEST)&&!glGetBoolean(GL_DEPTH_WRITEMASK)&&glIsEnabled(GL_BLEND),"Managed card baseline is broken");
                }
            }
            equal(1L,CardRenderMetrics.scopeCount()-snapshots);
            snapshots=CardRenderMetrics.scopeCount();
            try{
                try(var cards=CardRenderPass.begin(()->{})){
                    try(var nativeCapture=new GuiRenderScope(()->{})){
                        RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.setShaderColor(.2f,.4f,.6f,1);
                        try(var nestedItem=CardRenderPass.begin(()->{})){RenderSystem.disableDepthTest();RenderSystem.depthMask(false);}
                        check(glIsEnabled(GL_DEPTH_TEST)&&glGetBoolean(GL_DEPTH_WRITEMASK),"Nested native item lost capture depth");
                        check(Math.abs(RenderSystem.getShaderColor()[1]-.4f)<.00001f,"Nested native item lost capture tint");
                    }
                    try(var nextCard=CardRenderPass.begin(()->{})){throw new ProbeFailure();}
                }
            }catch(ProbeFailure expected){}
            equal(3L,CardRenderMetrics.scopeCount()-snapshots);
            check(first.equals(RenderSystem.shaderLightDirections[0])&&second.equals(RenderSystem.shaderLightDirections[1]),"Managed group leaked diffuse lights");
            check(glGetInteger(GL_ACTIVE_TEXTURE)==GL_TEXTURE2,"Managed group leaked active texture");
            for(int i=0;i<3;i++){
                check(RenderSystem.getShaderTexture(i)==textures[i],"Managed group leaked shader atlas");
                RenderSystem.activeTexture(GL_TEXTURE0+i);check(glGetInteger(GL_TEXTURE_BINDING_2D)==textures[i],"Managed group leaked bound atlas");
            }
            RenderSystem.activeTexture(GL_TEXTURE2);
            check(glIsEnabled(GL_DEPTH_TEST)&&glGetBoolean(GL_DEPTH_WRITEMASK)&&glIsEnabled(GL_CULL_FACE),"Managed group leaked depth/culling");
            check(Math.abs(RenderSystem.getShaderColor()[0]-.8f)<.00001f,"Managed group leaked tint");
            check(Math.abs(RenderSystem.getTextureMatrix().m30()-.1f)<.00001f,"Managed group leaked texture matrix");
            System.out.println("PASS ordered card group: 40 cards / 240 layers need one GL snapshot; native nested captures and exceptions restore external state");
            System.out.println("PASS world card state: nested and exceptional captures restore diffuse lights, atlas/overlay/lightmap bindings, active unit, depth, tint and texture matrix");
        }finally{
            for(int i=0;i<3;i++){RenderSystem.activeTexture(GL_TEXTURE0+i);GlStateManager._bindTexture(0);RenderSystem.setShaderTexture(i,0);GlStateManager._deleteTexture(textures[i]);}
            RenderSystem.activeTexture(GL_TEXTURE0);RenderSystem.setShaderColor(1,1,1,1);RenderSystem.resetTextureMatrix();RenderSystem.disableDepthTest();RenderSystem.disableBlend();RenderSystem.disableCull();
        }
    }
    private static final class ProbeFailure extends RuntimeException {}
}
