package com.ktkps.tobattle.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Vector3f;

/** The exposed cut edge of a thin sheet; the print stays on a single front plane. */
public final class CardStockRenderer {
    private static net.minecraft.client.renderer.ShaderInstance shader;
    public static void register(net.neoforged.neoforge.client.event.RegisterShadersEvent event){
        shader=null;
        try{event.registerShader(new net.minecraft.client.renderer.ShaderInstance(event.getResourceProvider(),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tobattle","card_stock"),DefaultVertexFormat.POSITION_TEX_COLOR),loaded->shader=loaded);}
        catch(java.io.IOException failure){com.mojang.logging.LogUtils.getLogger().error("Cannot load card varnish",failure);}
    }
    static org.joml.Vector2f tilt(GuiGraphics g){
        var m=g.pose().last().pose();
        var x=new Vector3f(m.m00(),m.m01(),m.m02());var y=new Vector3f(m.m10(),m.m11(),m.m12());
        var n=x.cross(y).normalize();return new org.joml.Vector2f(n.x,n.y);
    }
    static void varnish(GuiGraphics g,org.joml.Vector2f tilt,long seed,float burn,float opacity,float brightness){
        if(shader==null||tilt.lengthSquared()<.0001f||opacity<=0||burn>=1)return;
        try(var state=GuiRenderScope.state(g)){
            RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.disableCull();RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1,1,1,1);var program=shader;RenderSystem.setShader(()->program);
            program.safeGetUniform("StockTilt").set(tilt.x,tilt.y);program.safeGetUniform("Burn").set(burn,(float)((seed%997)*.317));
            program.safeGetUniform("Opacity").set(opacity);program.safeGetUniform("Brightness").set(brightness);
            var mesh=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);var m=g.pose().last().pose();
            mesh.addVertex(m,0,0,0).setUv(0,0).setColor(-1);mesh.addVertex(m,0,200,0).setUv(0,1).setColor(-1);
            mesh.addVertex(m,144,200,0).setUv(1,1).setColor(-1);mesh.addVertex(m,144,0,0).setUv(1,0).setColor(-1);
            BufferUploader.drawWithShader(mesh.buildOrThrow());
        }
    }
    private CardStockRenderer() {}

    static void edge(GuiGraphics g, float opacity, float brightness) {
        var matrix = g.pose().last().pose();
        var front = new Vector3f(72,100,0).mulPosition(matrix);
        var back = new Vector3f(72,100,-CardStockGeometry.THICKNESS).mulPosition(matrix);
        float dx = back.x-front.x, dy = back.y-front.y;
        if (dx*dx+dy*dy < .00001f || opacity <= 0) return;
        try (var state = GuiRenderScope.state(g)) {
            RenderSystem.disableDepthTest(); RenderSystem.depthMask(false); RenderSystem.disableCull();
            RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1,1,1,1); RenderSystem.setShader(GameRenderer::getPositionColorShader);
            var mesh = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var points = CardStockGeometry.OUTLINE;
            for (int i=0;i<points.size();i++) {
                var a=points.get(i);var b=points.get((i+1)%points.size());
                var p=new Vector3f(a.x(),a.y(),0).mulPosition(matrix);
                var q=new Vector3f(b.x(),b.y(),0).mulPosition(matrix);
                float nx=q.y-p.y, ny=p.x-q.x, length=(float)Math.hypot(nx,ny);
                if(length<.0001f || nx*dx+ny*dy<=0)continue;
                float light=(.80f+.13f*(nx*.6f-ny*.8f)/length)*brightness;
                int r=Math.round(222*light),green=Math.round(215*light),blue=Math.round(199*light),alpha=Math.round(opacity*255);
                mesh.addVertex(p.x,p.y,p.z).setColor(r,green,blue,alpha);
                mesh.addVertex(q.x,q.y,q.z).setColor(r,green,blue,alpha);
                mesh.addVertex(q.x+dx,q.y+dy,back.z+q.z-front.z).setColor(r,green,blue,alpha);
                mesh.addVertex(p.x+dx,p.y+dy,back.z+p.z-front.z).setColor(r,green,blue,alpha);
            }
            var data=mesh.build();if(data!=null)BufferUploader.drawWithShader(data);
        }
    }
}
