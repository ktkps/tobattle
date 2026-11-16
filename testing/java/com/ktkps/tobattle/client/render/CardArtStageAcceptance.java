package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.CardDefinition;
import java.util.HashSet;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Presentation contracts: copies keep distinct cache identities; framing protects heads and side edges. */
public final class CardArtStageAcceptance {
    private CardArtStageAcceptance() {}

    public static void run() {
        boolean previous=CardArtAnimation.enabled();
        try {
            CardArtAnimation.setEnabled(true);
            var art=new Battle.Art("minecraft:apple","","common",91);
            var holo=art.withFinish("holographic",37);
            var scenes=new HashSet<CardArtStage.Scene>();
            int cases=0;
            for(var type:CardDefinition.Type.values()) {
                var ordinary=CardArtStage.select(art,type);
                var special=CardArtStage.select(holo,type);
                check(!ordinary.collectible()&&special.collectible(),"Finish does not select art direction");
                check(!ordinary.equals(special),"Ordinary and collectible portraits share a cache identity");
                equal(special,CardArtStage.select(holo,type));
                equal(special,CardArtStage.select(holo.withFinish("holographic",991),type));
                check(scenes.add(special.scene()),"Card types share an indistinguishable composition");
                for(boolean square:new boolean[]{false,true})for(float[] body:new float[][]{
                        {.6f,1.8f},{.6f,2.9f},{1.95f,2.2f},{.9f,.9f},{4,4},{.3f,.4f},{1.4f,2.7f}}) {
                    var pose=special.portrait(square);
                    for(float yaw:new float[]{0,90,225,360}) {
                        float width=square?144:136,height=square?144:188;
                        var frame=CardArtStage.frame(pose,width,height,.5f,body[0],body[1],yaw+pose.yawOffset());
                        check(Float.isFinite(frame.scale())&&frame.scale()>0,"Invalid portrait fit");
                        check(frame.top()>=-.001f,"Portrait clips its head above the artwork");
                        float half=frame.spanX()*frame.scale()/2;
                        check(frame.x()-half>=-.001f&&frame.x()+half<=width+.001f,"Portrait clips a side edge");
                        cases++;
                    }
                }
            }
            var ordinary=CardArtStage.select(art,CardDefinition.Type.CREATURE).portrait();
            var special=CardArtStage.select(holo,CardDefinition.Type.CREATURE).portrait();
            var oldFrame=CardArtStage.frame(ordinary,136,188,.5f,.6f,1.8f,225);
            var newFrame=CardArtStage.frame(special,136,188,.5f,.6f,1.8f,225+special.yawOffset());
            check(newFrame.scale()>oldFrame.scale(),"Collectible humanoid became smaller");
            CardArtAnimation.setEnabled(false);
            equal(special,CardArtStage.select(holo,CardDefinition.Type.CREATURE).portrait());
            System.out.println("PASS art direction: distinct/stable finish profiles, five scenes, "+cases+" tall/wide/square framing cases");
        } finally { CardArtAnimation.setEnabled(previous); }
    }
}
