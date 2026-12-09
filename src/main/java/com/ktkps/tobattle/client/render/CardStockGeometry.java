package com.ktkps.tobattle.client.render;

import java.util.List;
import java.util.ArrayList;

/** Printed stock dimensions only. Never used as board collision or targeting geometry. */
public final class CardStockGeometry {
    public static final float WIDTH = 144, HEIGHT = 200, RADIUS = 8, THICKNESS = .8f;
    public record Point(float x, float y) {}
    public static final List<Point> OUTLINE = outline(WIDTH, HEIGHT, RADIUS);

    public static float stackDepth(int count){return count<=1?THICKNESS*.60f/144:Math.min(.14f,.025f+count*.002f);}
    private CardStockGeometry() {}

    static List<Point> outline(float width, float height, float radius) {
        float r = Math.clamp(radius, 0, Math.min(width, height) / 2);
        if(r==0)return List.of(new Point(width,0),new Point(width,height),new Point(0,height),new Point(0,0));
        var points = new ArrayList<Point>(28);
        float[][] stair={{0,-1},{0,-.75f},{.5f,-.75f},{.5f,-.5f},{.75f,-.5f},{.75f,0},{1,0}};
        for (int corner = 0; corner < 4; corner++) {
            float cx = corner < 2 ? width - r : r;
            float cy = corner == 0 || corner == 3 ? r : height - r;
            for(var step:stair){
                float x=step[0]*r,y=step[1]*r;
                for(int turn=0;turn<corner;turn++){float previous=x;x=-y;y=previous;}
                points.add(new Point(cx+x,cy+y));
            }
        }
        return List.copyOf(points);
    }
}
