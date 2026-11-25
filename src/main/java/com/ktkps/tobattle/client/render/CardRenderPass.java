package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.opengl.GL11;

/** One external GL snapshot for an ordered group of cards; internal layers use an explicit GUI baseline.
 * Native/full state scopes suspend this contract, so nested item/entity renders remain isolated. */
public final class CardRenderPass implements AutoCloseable {
    private static CardRenderPass current;
    private final Runnable flush;
    private final GuiRenderScope external;
    private final int[] viewport;
    private boolean closed;
    private CardRenderPass(Runnable flush){
        this.flush=flush;
        if(current==null){
            external=new GuiRenderScope(flush);viewport=new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);current=this;
        }else{external=null;viewport=current.viewport;}
        flush.run();baseline();
    }
    public static CardRenderPass begin(GuiGraphics graphics){return new CardRenderPass(graphics::flush);}
    static CardRenderPass begin(Runnable flush){return new CardRenderPass(flush);}
    static void viewport(int[] destination){
        if(current==null)throw new IllegalStateException("No card render pass");
        System.arraycopy(current.viewport,0,destination,0,4);
    }
    private static void baseline(){
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.setShaderColor(1,1,1,1);
    }
    static Suspension suspend(){return new Suspension();}
    static final class Suspension implements AutoCloseable {
        private final CardRenderPass previous=current;
        Suspension(){current=null;}
        public void close(){current=previous;}
    }
    @Override public void close(){
        if(closed)return;closed=true;
        try{flush.run();}finally{
            if(external!=null){current=null;external.close();}
            else baseline();
        }
    }
}
