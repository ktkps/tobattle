package com.ktkps.tobattle.client.animation;

/** Shared timing for a card being absorbed by a building or equipment socket. */
public record CardAbsorption(float travel,float arc,float scale,float dissolve,float pulse,float reveal){
    public static final double DURATION=.58;
    public static CardAbsorption sample(double progress){
        double p=Math.clamp((progress-.12)/.78,0,1),smooth=p*p*(3-2*p);
        double reveal=Math.clamp((progress-.08)/.28,0,1);
        return new CardAbsorption((float)smooth,(float)(-Math.sin(p*Math.PI)*7),
                (float)(1-.96*smooth),(float)Math.clamp((progress-.7)/.3,0,1),
                (float)Math.sin(Math.clamp((progress-.45)/.55,0,1)*Math.PI),(float)(reveal*reveal*(3-2*reveal)));
    }
}
