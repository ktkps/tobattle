package com.ktkps.tobattle.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Raster detail follows destination size; text is still drawn at framebuffer resolution. */
final class CardCaptureResolution {
    private static float targetScale;
    private CardCaptureResolution(){}
    static Target target(float scale){return new Target(scale);}
    static final class Target implements AutoCloseable {
        private final float previous=targetScale;
        Target(float scale){targetScale=scale;}
        public void close(){targetScale=previous;}
    }
    static int scale(float pixelWidth){return pixelWidth>288?3:pixelWidth>144?2:1;}
    static int scale(GuiGraphics g){
        var m=g.pose().last().pose();
        float width=144*(float)Math.sqrt(m.m00()*m.m00()+m.m01()*m.m01()+m.m02()*m.m02());
        return scale(width*(targetScale>0?targetScale:(float)Minecraft.getInstance().getWindow().getGuiScale()));
    }
}
