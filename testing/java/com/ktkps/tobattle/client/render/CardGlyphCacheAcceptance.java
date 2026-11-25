package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Counts provider calls and compares cached local quads with vanilla affine vertex transforms. */
public final class CardGlyphCacheAcceptance {
    private CardGlyphCacheAcceptance(){}
    public static void run(){
        CardTextRenderer.clear();var font=new ProbeFont();var text=FormattedCharSequence.forward("AБ",Style.EMPTY);
        var first=CardTextRenderer.run(font,text,text,-1,true);equal(1,font.calls);equal(4,first.glyphs().size());
        check(first==CardTextRenderer.run(font,text,text,-1,true),"Styled glyph run is not reused");equal(1,font.calls);
        var digits=FormattedCharSequence.forward("12",Style.EMPTY);
        CardTextRenderer.run(font,"12",digits,-1,false);int calls=font.calls;
        CardTextRenderer.run(font,new String("12"),FormattedCharSequence.forward("12",Style.EMPTY),-1,false);equal(calls,font.calls);
        CardTextRenderer.run(font,"12",digits,0xFFEECC88,false);equal(calls+1,font.calls);
        var random=FormattedCharSequence.forward("A",Style.EMPTY.withObfuscated(true));
        calls=font.calls;CardTextRenderer.run(font,random,random,-1,false);CardTextRenderer.run(font,random,random,-1,false);equal(calls+2,font.calls);
        float[] source=first.glyphs().getFirst().quad(),out=new float[36];
        for(float angle:new float[]{0,.2f,1.4f}){
            var matrix=new Matrix4f().translation(140,70,3).rotateZ(angle).scale(.47f,.81f,1);
            check(CardTextRenderer.projectGlyph(source,out,matrix,3.5f,6.25f,null),"Unclipped glyph dropped");
            for(int i=0;i<36;i+=9){
                var expected=new Vector3f(source[i]+3.5f,source[i+1]+6.25f,source[i+2]).mulPosition(matrix);
                check(Math.abs(out[i]-expected.x)<.0001f&&Math.abs(out[i+1]-expected.y)<.0001f&&Math.abs(out[i+2]-expected.z)<.0001f,"Cached glyph pose differs from vanilla");
                for(int c=3;c<9;c++)equal(source[i+c],out[i+c]);
            }
            check(!CardTextRenderer.projectGlyph(source,out,matrix,3.5f,6.25f,new GuiRenderScope.ClipBounds(0,0,20,20)),"Fully clipped glyph still prepared");
        }
        for(int i=0;i<2200;i++)CardTextRenderer.run(font,"A"+i,FormattedCharSequence.forward("A",Style.EMPTY),-1,false);
        calls=font.calls;CardTextRenderer.run(font,text,text,-1,true);equal(calls+1,font.calls);
        CardTextRenderer.clear();calls=font.calls;CardTextRenderer.run(font,"12",digits,-1,false);equal(calls+1,font.calls);CardTextRenderer.clear();
        System.out.println("PASS glyph run cache: warm provider calls removed, styles/shadows/digits, obfuscated text, affine replay, clipped glyphs, eviction and reload");
    }
    private static final class ProbeFont extends Font {
        int calls;
        ProbeFont(){super(id->null,false);}
        @Override public int drawInBatch(FormattedCharSequence text,float x,float y,int colour,boolean shadow,Matrix4f pose,MultiBufferSource buffers,Font.DisplayMode mode,int background,int light){
            calls++;int[] count={0};
            text.accept((index,style,codePoint)->{
                if(shadow)glyph(buffers.getBuffer(null),count[0]*6+1,1,0xFF333333);
                glyph(buffers.getBuffer(null),count[0]*6,0,colour);count[0]++;return true;
            });return count[0]*6;
        }
        private void glyph(VertexConsumer out,float x,float y,int c){
            for(int i=0;i<4;i++)out.addVertex(x+(i>=2?5:0),y+(i==1||i==2?7:0),0)
                    .setColor(c>>16&255,c>>8&255,c&255,c>>>24).setUv(i>=2?.2f:.1f,i==1||i==2?.3f:.1f).setUv2(240,240);
        }
    }
}
