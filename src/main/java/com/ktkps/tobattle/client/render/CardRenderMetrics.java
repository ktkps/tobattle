package com.ktkps.tobattle.client.render;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;

/** Render-thread diagnostics for comparing the same card scene before/after warm-up. */
public final class CardRenderMetrics {
    private static long since=Util.getMillis(),hits,misses,dynamic,models;
    private CardRenderMetrics(){}
    static void hit(){hits++;}static void miss(){misses++;}static void dynamic(){dynamic++;}static void model(){models++;}
    public static void reset(){since=Util.getMillis();hits=misses=dynamic=models=0;}
    public static String describe(){return "FPS: "+Minecraft.getInstance().getFps()+"; за "+((Util.getMillis()-since)/1000)+" с: кэш "+hits+", сборки лиц "+misses+", динамические лица "+dynamic+", модели "+models;}
}
