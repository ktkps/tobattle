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
import java.util.*;

/** One glyph pass for all card faces. Vanilla owns shaping/atlases; coverage is sampled at the destination. */
public final class CardTextRenderer {
    private static final VertexFormat FORMAT=VertexFormat.builder().add("Position",VertexFormatElement.POSITION).add("Color",VertexFormatElement.COLOR)
            .add("UV0",VertexFormatElement.UV0).add("UV1",VertexFormatElement.UV1).add("UV2",VertexFormatElement.UV2).build();
    private static ShaderInstance shader;
    private static ByteBufferBuilder memory;
    private record TextKey(Font font,Object text,int color,boolean shadow){}
    record Glyph(RenderType type,float[] quad,int minU,int minV,int maxU,int maxV){}
    record GlyphRun(List<Glyph> glyphs,int bytes){}
    private static final Map<TextKey,GlyphRun> RUNS=new LinkedHashMap<>(256,.75f,true);
    private static int runBytes;
    public static void clear(){RUNS.clear();runBytes=0;if(memory!=null){memory.close();memory=null;}}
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
    static GlyphRun run(Font font,Object value,FormattedCharSequence text,int color,boolean shadow){
        var key=new TextKey(font,value,color,shadow);var cached=RUNS.get(key);
        if(cached!=null){CardRenderMetrics.textHit();return cached;}
        CardRenderMetrics.textMiss();var glyphs=new ArrayList<Glyph>();var capture=new Capture(glyphs);
        font.drawInBatch(text,0,0,color,shadow,new Matrix4f(),type->{capture.type=type;return capture;},Font.DisplayMode.NORMAL,0,0xF000F0);
        var run=new GlyphRun(List.copyOf(glyphs),glyphs.size()*180);
        boolean[] stable={true};text.accept((index,style,codePoint)->{if(style.isObfuscated())stable[0]=false;return true;});
        if(stable[0]&&run.bytes()<=8*1024*1024){
            while(!RUNS.isEmpty()&&(RUNS.size()>=2048||runBytes+run.bytes()>8*1024*1024)){
                var iterator=RUNS.entrySet().iterator();var oldest=iterator.next();runBytes-=oldest.getValue().bytes();iterator.remove();
            }
            RUNS.put(key,run);runBytes+=run.bytes();
        }
        return run;
    }
    /** Vanilla remains the sole glyph shaper. Cached quads are local, before pose-dependent coverage expansion. */
    private static final class Capture implements VertexConsumer {
        final List<Glyph> glyphs;RenderType type;
        final float[] quad=new float[36];int count,index;
        Capture(List<Glyph> glyphs){this.glyphs=glyphs;}
        @Override public VertexConsumer addVertex(float x,float y,float z){index=count++*9;quad[index]=x;quad[index+1]=y;quad[index+2]=z;return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){quad[index+3]=r/255f;quad[index+4]=g/255f;quad[index+5]=b/255f;quad[index+6]=a/255f;return this;}
        @Override public VertexConsumer setUv(float u,float v){quad[index+7]=u;quad[index+8]=v;return this;}
        @Override public VertexConsumer setUv1(int u,int v){return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){return this;}
        @Override public VertexConsumer setUv2(int u,int v){
            if(count==4){
                float minU=Float.POSITIVE_INFINITY,minV=minU,maxU=Float.NEGATIVE_INFINITY,maxV=maxU;
                for(int i=0;i<36;i+=9){minU=Math.min(minU,quad[i+7]);minV=Math.min(minV,quad[i+8]);maxU=Math.max(maxU,quad[i+7]);maxV=Math.max(maxV,quad[i+8]);}
                glyphs.add(new Glyph(type,quad.clone(),Math.round(minU*65535),Math.round(minV*65535),Math.round(maxU*65535),Math.round(maxV*65535)));count=0;
            }
            return this;
        }
    }
    /** Same local -> GUI transform as vanilla's VertexConsumer.addVertex(matrix,...), before expansion. */
    static boolean projectGlyph(float[] source,float[] quad,Matrix4f matrix,float x,float y,GuiRenderScope.ClipBounds bounds){
        System.arraycopy(source,0,quad,0,36);
        float left=Float.POSITIVE_INFINITY,top=left,right=Float.NEGATIVE_INFINITY,bottom=right;
        for(int i=0;i<36;i+=9){
            float lx=quad[i]+x,ly=quad[i+1]+y,lz=quad[i+2];
            quad[i]=matrix.m00()*lx+matrix.m10()*ly+matrix.m20()*lz+matrix.m30();
            quad[i+1]=matrix.m01()*lx+matrix.m11()*ly+matrix.m21()*lz+matrix.m31();
            quad[i+2]=matrix.m02()*lx+matrix.m12()*ly+matrix.m22()*lz+matrix.m32();
            left=Math.min(left,quad[i]);right=Math.max(right,quad[i]);top=Math.min(top,quad[i+1]);bottom=Math.max(bottom,quad[i+1]);
        }
        return bounds==null||!(right<bounds.left()-2||left>bounds.right()+2||bottom<bounds.top()-2||top>bounds.bottom()+2);
    }
    static final class Pass implements AutoCloseable {
        private final GuiGraphics g;
        private final Font font;
        private final Matrix4f inverse,clip;
        private final int[] viewport=new int[4];
        private final float[] quad=new float[36];
        private final long seed;
        private final float burn,opacity,brightness;
        private final CardRenderPass scope;
        private RenderType type;
        private BufferBuilder vertices;
        private Pass(GuiGraphics g,Font font,long seed,float burn,float opacity,float brightness){
            scope=CardRenderPass.begin(g);
            if(memory==null)memory=new ByteBufferBuilder(16384);
            this.g=g;this.font=font;this.seed=seed;this.burn=burn;this.opacity=opacity;this.brightness=brightness;
            this.inverse=new Matrix4f(g.pose().last().pose()).invert();
            this.clip=new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
            CardRenderPass.viewport(viewport);
        }
        void fill(int left,int top,int right,int bottom,int color){
            if(opacity<=0||burn>=1)return;flush();
            int alpha=Math.round((color>>>24)*opacity),red=Math.round(((color>>16)&255)*brightness),green=Math.round(((color>>8)&255)*brightness),blue=Math.round((color&255)*brightness);
            int tinted=(alpha<<24)|(Math.clamp(red,0,255)<<16)|(Math.clamp(green,0,255)<<8)|Math.clamp(blue,0,255);
            CardBurnRenderer.fill(g,left,top,right,bottom,tinted,seed,burn);
        }
        void draw(String value,float x,float y,int color,boolean shadow){
            drawRun(value,FormattedCharSequence.forward(value,Style.EMPTY),x,y,color,shadow);
        }
        void draw(FormattedCharSequence value,float x,float y,int color,boolean shadow){
            drawRun(value,value,x,y,color,shadow);
        }
        private void drawRun(Object key,FormattedCharSequence text,float x,float y,int color,boolean shadow){
            if(opacity<=0||burn>=1)return;
            var run=run(font,key,text,color,shadow);
            var matrix=g.pose().last().pose();var bounds=GuiRenderScope.clipBounds();
            for(var glyph:run.glyphs()){
                boolean clipped=!projectGlyph(glyph.quad(),quad,matrix,x,y,bounds);
                CardRenderMetrics.glyph(clipped);if(clipped)continue;
                if(vertices==null||type!=glyph.type()){
                    flush();type=glyph.type();vertices=new BufferBuilder(memory,VertexFormat.Mode.QUADS,FORMAT);
                }
                CardGlyphGeometry.expand(quad,clip,viewport[2],viewport[3]);
                for(int i=0;i<36;i+=9)vertices.addVertex(quad[i],quad[i+1],quad[i+2]).setColor(quad[i+3],quad[i+4],quad[i+5],quad[i+6])
                        .setUv(quad[i+7],quad[i+8]).setUv1(glyph.minU(),glyph.minV()).setUv2(glyph.maxU(),glyph.maxV());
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
