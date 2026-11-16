package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.core.CardDefinition;

/** Frozen visual oracle for the GPU cutover; excluded from the shipped runtime. */
public final class CardFoilArtReference {
    public record Sample(int color,int plate) {}
    private CardFoilArtReference() {}
    /** CPU reference for deterministic design probes and GPU parity checks; never used to build runtime textures. */
    public static Sample sample(CardDefinition.Type type,int palette,int variation,float u,float v) {
        return sample(row(type,palette,variation,v),u);
    }
    private record Row(int[] colors,CardArtStage.Scene scene,float phase,float y,float dy,float cosine,float sine) {}
    private static Row row(CardDefinition.Type type,int palette,int variation,float v){
        var colors=CardBgGenerator.PALETTES[Math.floorMod(palette,CardBgGenerator.PALETTES.length)];
        var scene=CardArtStage.collectible(type).scene();
        float phase=Math.floorMod(variation,8)*.37f;
        float angle=scene.angle()+(Math.floorMod(variation,8)-3.5f)*.025f;
        return new Row(colors,scene,phase,v,(v-scene.focusY())*1.35f,(float)Math.cos(angle),(float)Math.sin(angle));
    }
    private static Sample sample(Row row,float u){
        var colors=row.colors();var scene=row.scene();
        float dx=u-scene.focusX(),dy=row.dy(),d=dx*dx+dy*dy+.12f;
        float flow=dx*row.cosine()+dy*row.sine()+scene.bend()*(dx*dx-dy*dy)+scene.twist()*dx*dy/d;
        float inlay=smooth(-.28f,.28f,(float)Math.sin(flow*14+row.phase()));
        float focus=squared(dx/scene.radiusX())+squared((row.y()-scene.focusY())/scene.radiusY());
        float glow=(float)Math.exp(-focus*1.3f);
        // The key light sits above-left, matching the studio light on the 3D subject.
        float key=(float)Math.exp(-squared((dx+.15f)/.25f)-squared((row.y()-scene.focusY()+.10f)/.20f));
        float ground=(float)Math.exp(-squared(dx/.33f)-squared((row.y()-scene.groundY())/.026f));
        float shade=Math.clamp(.12f+glow*.30f+key*.13f+inlay*.055f-ground*.10f,0,1);
        int base=shade<.5f?mix(colors[0],colors[1],shade*2):mix(colors[1],colors[2],shade*2-1);
        // Filled regions share the artwork's colour outside the reflection. No contour ink.
        base=mix(base,colors[2],inlay*.025f*glow);
        // Quiet colour is part of the print itself, with no dark overlay or rectangular rules panel.
        float reading=smooth(.54f,.74f,row.y());
        int quiet=mix(colors[0],colors[1],.55f+Math.clamp(row.y()-.74f,0,.26f)*.16f);
        base=mix(base,quiet,reading);
        float gx=row.cosine()+2*scene.bend()*dx+scene.twist()*dy*(d-2*dx*dx)/(d*d);
        float gy=(row.sine()-2*scene.bend()*dy+scene.twist()*dx*(d-2*dy*dy)/(d*d))*1.35f;
        float length=Math.max(.00001f,(float)Math.hypot(gx,gy));
        int directionX=Math.round((gx/length*.5f+.5f)*255);
        int directionY=Math.round((gy/length*.5f+.5f)*255);
        int coverage=Math.round((.12f+inlay*.88f)*(.62f+.38f*(1-glow))*255);
        int travel=Math.round((.5f+.5f*(float)Math.sin(flow*5+row.phase()))*255);
        return new Sample(0xFF000000|base,(travel<<24)|(coverage<<16)|(directionX<<8)|directionY);
    }
    private static float squared(float value){return value*value;}
    private static float smooth(float a,float b,float value){float t=Math.clamp((value-a)/(b-a),0,1);return t*t*(3-2*t);}
    private static int mix(int a,int b,float t){int result=0;for(int shift=16;shift>=0;shift-=8)result|=Math.round(((a>>shift)&255)*(1-t)+((b>>shift)&255)*t)<<shift;return result;}
}
