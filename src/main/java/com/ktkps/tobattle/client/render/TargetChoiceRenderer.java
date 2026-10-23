package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.table.BattleFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Quaternionf;

/** A dotted quadratic arc from the server-provided choice source to the pointer. No target rules. */
public final class TargetChoiceRenderer {
    private TargetChoiceRenderer(){}
    public static void render(GuiGraphics g,BattleFrame frame){
        if(!frame.boardChoice() || frame.choice()==null || frame.busy())return;
        var source=frame.card(frame.choice().source());if(source==null)return;
        float sx=source.x(),sy=source.y(),ex=frame.mouseX(),ey=frame.mouseY();
        float distance=(float)Math.hypot(ex-sx,ey-sy);if(distance<8)return;
        float cx=(sx+ex)/2,cy=(sy+ey)/2-Math.min(90,Math.max(28,distance*.28f));
        try(var state=GuiRenderScope.state(g)){
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
            int steps=Math.max(24,(int)(distance*1.5f));float walked=0,px=sx,py=sy;
            for(int i=1;i<=steps;i++){
                float t=i/(float)steps,u=1-t;
                float x=u*u*sx+2*u*t*cx+t*t*ex,y=u*u*sy+2*u*t*cy+t*t*ey;
                walked+=Math.hypot(x-px,y-py);px=x;py=y;
                if(walked<7)continue;walked%=7;
                if(source.geometry().hit(x,y))continue;
                g.fill(Math.round(x)-1,Math.round(y)-1,Math.round(x)+2,Math.round(y)+2,0xE8E9CD92);
            }
            try(var tip=GuiRenderScope.pose(g)){
                g.pose().translate(ex,ey,0);g.pose().mulPose(new Quaternionf().rotateZ((float)Math.atan2(ey-cy,ex-cx)));
                for(int x=-6;x<0;x++){int half=Math.max(1,-x/2);g.fill(x,-half,x+1,half+1,0xFFEED7A4);}
            }
        }
    }
}
