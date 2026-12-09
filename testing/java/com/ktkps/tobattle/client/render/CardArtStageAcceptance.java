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
            checkCreatureFraming(art, holo);
            CardArtAnimation.setEnabled(false);
            equal(special,CardArtStage.select(holo,CardDefinition.Type.CREATURE).portrait());
            System.out.println("PASS art direction: distinct/stable finish profiles, five scenes, "+cases+" tall/wide/square framing cases");
        } finally { CardArtAnimation.setEnabled(previous); }
    }

    private static void checkCreatureFraming(Battle.Art art, Battle.Art holo) {
        for (var finish : new Battle.Art[]{art, holo}) {
            var stage = CardArtStage.select(finish, CardDefinition.Type.CREATURE);
            var model = CardComposition.modelArea(0, 0, 144, 200, CardComposition.layout(finish));
            var item = stage.item(false);
            var framing = new CardArtStage.CreatureFraming(200 * item.anchorY() - model.y(),
                    CardComposition.layout(finish).titleTop - 2 - model.y(), item.size());
            var pose = stage.portrait();
            // Spider, wolf and chicken proportions exercise wide, low and small models.
            for (float[] body : new float[][]{{1.4f, .9f, .65f}, {.6f, .85f, .68f}, {.4f, .7f, .64f}}) {
                for (float yaw : new float[]{0, 45, 90, 225}) {
                    var frame = CardArtStage.creatureFrame(pose, model.width(), framing,
                            body[0], body[1], body[2], yaw, pose.roll(), 1.04f);
                    float drawnHeight = frame.spanY() * frame.scale();
                    float drawnWidth = frame.spanX() * frame.scale();
                    check(frame.top() >= 3.99f && frame.top() + drawnHeight <= framing.bottom() - 3.99f,
                            "Creature portrait reaches the title or the top edge");
                    check(drawnWidth <= model.width() * .87f, "Creature portrait clips the side");
                    check(Math.max(drawnWidth, drawnHeight) >= item.size() * .9f, "Creature portrait is too small");
                    double eyeY = frame.y() - (body[2] - body[1] / 2) * frame.scale() * 1.04f
                            * Math.cos(Math.toRadians(pose.tilt())) * Math.cos(Math.toRadians(pose.roll()));
                    check(Math.abs(eyeY - framing.focusY()) <= 8.01, "Creature focus drifts from the item line");
                }
            }
        }
    }
}
