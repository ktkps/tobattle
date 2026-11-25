package com.ktkps.tobattle.client.render;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;

/** Render-thread diagnostics for comparing the same card scene before/after warm-up. */
public final class CardRenderMetrics {
    private static long since=Util.getMillis(),hits,misses,dynamic,models,captures,pixels,cpuNanos,deferred,scopes,textHits,textMisses,glyphs,glyphsClipped,cardNanos,textNanos,artNanos,printNanos,effectNanos,cards;
    private record ItemCost(long count,long nanos){}
    private static final java.util.Map<String,ItemCost> ITEMS=new java.util.HashMap<>();
    private CardRenderMetrics(){}
    static void itemModel(String id,long nanos){
        var previous=ITEMS.get(id);
        if(previous!=null||ITEMS.size()<256)ITEMS.put(id,new ItemCost(previous==null?1:previous.count()+1,(previous==null?0:previous.nanos())+nanos));
    }
    public static String describeItems(){
        return "Захваты моделей предметов (количество / CPU мс): "+ITEMS.entrySet().stream()
                .sorted((a,b)->Long.compare(b.getValue().nanos(),a.getValue().nanos())).limit(16)
                .map(e->e.getKey()+": "+e.getValue().count()+" / "+(e.getValue().nanos()/1_000_000.0))
                .collect(java.util.stream.Collectors.joining("; "));
    }
    static void hit(){hits++;}static void miss(){misses++;}static void direct(){dynamic++;}static void model(){models++;}
    static long captureCpu(){return cpuNanos;}
    static void capture(int width,int height,long nanos,long nestedStart){captures++;pixels+=(long)width*height;cpuNanos+=Math.max(0,nanos-(cpuNanos-nestedStart));}
    static void deferred(){deferred++;}
    static long scopeCount(){return scopes;}
    static void scope(){scopes++;}
    static void textHit(){textHits++;}static void textMiss(){textMisses++;}
    static void glyph(boolean clipped){if(clipped)glyphsClipped++;else glyphs++;}
    static void card(long nanos){cards++;cardNanos+=nanos;}
    static void text(long nanos){textNanos+=nanos;}static void art(long nanos){artNanos+=nanos;}
    static void print(long nanos){printNanos+=nanos;}static void effects(long nanos){effectNanos+=nanos;}
    public static void reset(){ITEMS.clear();since=Util.getMillis();hits=misses=dynamic=models=captures=pixels=cpuNanos=deferred=scopes=textHits=textMisses=glyphs=glyphsClipped=cardNanos=textNanos=artNanos=printNanos=effectNanos=cards=0;}
    public static String describe(){return "FPS: "+Minecraft.getInstance().getFps()+"; за "+((Util.getMillis()-since)/1000)+" с: кэш "+hits+", сборки лиц "+misses+", прямой арт "+dynamic+", модели "+models+", захваты "+captures+" / "+(pixels/1_000_000)+" Мпкс, CPU захватов "+(cpuNanos/1_000_000)+" мс, отложено "+deferred+"; CPU карт "+(cardNanos/1_000_000)+" мс / "+cards+", арт "+(artNanos/1_000_000)+", печать "+(printNanos/1_000_000)+", текст "+(textNanos/1_000_000)+", эффекты "+(effectNanos/1_000_000)+" мс; GL scopes "+scopes+", текст кэш "+textHits+" / "+textMisses+", глифы "+glyphs+", отсечено "+glyphsClipped;}
}
