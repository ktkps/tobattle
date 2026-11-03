package com.ktkps.tobattle.client.render;
/** Pure number presentation: semantic color and an opaque, non-vanishing change animation. */
public final class CardNumberVisual {
 public static final int WHITE=0xFFFFFFFF, GREEN=0xFF55FF55, RED=0xFFFF5555;
 private CardNumberVisual() {}
 public static int color(int value,int ordinary,boolean lowerIsBetter){int sign=Integer.compare(value,ordinary);return sign==0?WHITE:(sign<0)==lowerIsBetter?GREEN:RED;}
 public static int healthColor(int health,int maximum,int ordinary){return health<maximum?RED:color(health,ordinary,false);}
 public record Frame(int value,float scale,boolean after) {}
 public static Frame frame(int before,int after,float progress){
  float p=Math.clamp(progress,0,1);
  if(before==after || p>=1)return new Frame(after,1,true);
  // Both halves remain fully opaque; only the confirmed old/new glyph is drawn.
  float scale=1-.14f*(float)Math.sin(Math.PI*p);
  return new Frame(p<.5f?before:after,scale,p>=.5f);
 }
}
