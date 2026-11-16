package com.ktkps.tobattle.core;

import java.util.Map;

/** Public, inert presentation metadata attached to a committed action by authored content. */
public record EffectVisual(Kind kind,int color) {
    public enum Kind { PROJECTILE, WAVE }
    public EffectVisual {if(kind==null||color<0||color>0xFFFFFF)throw new IllegalArgumentException("Invalid effect visual");}
    public static EffectVisual from(Map<String,Object> data){
        var value=data.get("tobattle:visual");if(value==null)return null;
        if(!(value instanceof Map<?,?> map)||!java.util.Set.of("kind","color").containsAll(map.keySet()))throw new IllegalArgumentException("Invalid visual metadata");
        var kind=switch(String.valueOf(map.get("kind"))){case "projectile"->Kind.PROJECTILE;case "wave"->Kind.WAVE;default->throw new IllegalArgumentException("Unknown effect visual");};
        var color=map.get("color");if(color==null)return new EffectVisual(kind,0x9CDAFF);
        if(!(color instanceof Number n)||n.doubleValue()!=n.intValue())throw new IllegalArgumentException("Invalid visual color");
        return new EffectVisual(kind,n.intValue());
    }
}
