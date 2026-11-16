package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.*;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import java.io.IOException;

/** One glyph pass for all card faces. Vanilla owns shaping/atlases; coverage is sampled at the destination. */
public final class CardTextRenderer {
    private static final VertexFormat FORMAT=VertexFormat.builder().add("Position",VertexFormatElement.POSITION).add("Color",VertexFormatElement.COLOR)
            .add("UV0",VertexFormatElement.UV0).add("UV1",VertexFormatElement.UV1).add("UV2",VertexFormatElement.UV2).build();
    private static ShaderInstance shader;
    private static ByteBufferBuilder memory;
    public static void clear(){if(memory!=null){memory.close();memory=null;}}
    private CardTextRenderer(){}
    public static void register(RegisterShadersEvent event){
        shader=null;
        try{event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("tobattle","card_text"),FORMAT),loaded->shader=loaded);}
        catch(IOException failure){throw new IllegalStateException("Cannot load ToBattle card lettering",failure);}
    }
    static Pass begin(GuiGraphics g,Font font,long seed,float burn,float opacity,float brightness){
        return new Pass(g,font,seed,burn,opacity,brightness);
    }
    static final class Pass implements AutoCloseable {
        private final GuiGraphics g;
        private final Font font;
        private final Matrix4f inverse,clip;
        private final int[] viewport=new int[4];
        private final GlyphVertices glyphVertices=new GlyphVertices();
        private final long seed;
        private final float burn,opacity,brightness;
        private final GuiRenderScope scope;
        private RenderType type;
        private BufferBuilder vertices;
        private Pass(GuiGraphics g,Font font,long seed,float burn,float opacity,float brightness){
            if(memory==null)memory=new ByteBufferBuilder(16384);
            this.g=g;this.font=font;this.seed=seed;this.burn=burn;this.opacity=opacity;this.brightness=brightness;
            this.inverse=new Matrix4f(g.pose().last().pose()).invert();
            this.clip=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
            org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT,viewport);
            scope=GuiRenderScope.state(g);
        }
        void draw(String value,float x,float y,int color,boolean shadow){
            draw(FormattedCharSequence.forward(value,Style.EMPTY),x,y,color,shadow);
        }
        void draw(FormattedCharSequence value,float x,float y,int color,boolean shadow){
            if(opacity<=0||burn>=1)return;
            font.drawInBatch(value,x,y,color,shadow,g.pose().last().pose(),this::buffer,Font.DisplayMode.NORMAL,0,0xF000F0);
        }
        private VertexConsumer buffer(RenderType requested){
            if(vertices==null||type!=requested){
                flush();type=requested;
                vertices=new BufferBuilder(memory,VertexFormat.Mode.QUADS,FORMAT);
            }
            return glyphVertices;
        }
        /** Vanilla shaping feeds the same bounded quad emitter for every font/provider. */
        private final class GlyphVertices implements VertexConsumer {
            private final float[] quad=new float[36];
            private int count,index;
            @Override public VertexConsumer addVertex(float x,float y,float z){index=count++*9;quad[index]=x;quad[index+1]=y;quad[index+2]=z;return this;}
            @Override public VertexConsumer setColor(int r,int g,int b,int a){quad[index+3]=r/255f;quad[index+4]=g/255f;quad[index+5]=b/255f;quad[index+6]=a/255f;return this;}
            @Override public VertexConsumer setUv(float u,float v){quad[index+7]=u;quad[index+8]=v;return this;}
            @Override public VertexConsumer setUv1(int u,int v){return this;}
            @Override public VertexConsumer setNormal(float x,float y,float z){return this;}
            @Override public VertexConsumer setUv2(int u,int v){
                if(count==4){
                    float minU=Float.POSITIVE_INFINITY,minV=minU,maxU=Float.NEGATIVE_INFINITY,maxV=maxU;
                    for(int i=0;i<36;i+=9){minU=Math.min(minU,quad[i+7]);minV=Math.min(minV,quad[i+8]);maxU=Math.max(maxU,quad[i+7]);maxV=Math.max(maxV,quad[i+8]);}
                    CardGlyphGeometry.expand(quad,clip,viewport[2],viewport[3]);
                    for(int i=0;i<36;i+=9)vertices.addVertex(quad[i],quad[i+1],quad[i+2]).setColor(quad[i+3],quad[i+4],quad[i+5],quad[i+6])
                            .setUv(quad[i+7],quad[i+8]).setUv1(Math.round(minU*65535),Math.round(minV*65535)).setUv2(Math.round(maxU*65535),Math.round(maxV*65535));
                    count=0;
                }
                return this;
            }
        }
        private void flush(){
            if(vertices==null)return;
            var mesh=vertices.build();vertices=null;if(mesh==null)return;
            g.flush();
            type.setupRenderState();
            try{
                var nativeShader=RenderSystem.getShader();
                var program=shader;if(program==null){mesh.close();throw new IllegalStateException("Card lettering shader is not registered");}
                boolean intensity=nativeShader==GameRenderer.getRendertypeTextIntensityShader();
                RenderSystem.setShader(()->program);RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
                RenderSystem.enableBlend();
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                        GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShaderColor(1,1,1,1);
                program.safeGetUniform("CardInverse").set(inverse);
                program.safeGetUniform("Intensity").set(intensity?1f:0f);
                program.safeGetUniform("Burn").set(burn,(float)((seed%997)*.317));
                program.safeGetUniform("Opacity").set(opacity);program.safeGetUniform("Brightness").set(brightness);
                BufferUploader.drawWithShader(mesh);
            }finally{type.clearRenderState();}
        }
        @Override public void close(){
            try{flush();}finally{scope.close();}
        }
    }
}
