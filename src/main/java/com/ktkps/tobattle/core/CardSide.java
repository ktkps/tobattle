package com.ktkps.tobattle.core;

import java.util.Locale;

/** Physical card edges for geometry and edge highlighting; combat emits only the forward ray. */
public enum CardSide {
    FRONT(0,-1),RIGHT(1,0),BACK(0,1),LEFT(-1,0);
    public final int x,y;
    CardSide(int x,int y){this.x=x;this.y=y;}
    public String key(){return name().toLowerCase(Locale.ROOT);}
    public static CardSide parse(String key){return valueOf(key.toUpperCase(Locale.ROOT));}
}
