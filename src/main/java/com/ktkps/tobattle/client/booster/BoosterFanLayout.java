package com.ktkps.tobattle.client.booster;

/** Conservative rotated bounds keep even neighbouring corners separated after dealing. */
public final class BoosterFanLayout {
    private BoosterFanLayout(){}
    public record Position(float x,float y,float angle,float width){}
    public static Position position(int index,int count,int width,int height){
        float gap=6,extent=(float)(Math.cos(Math.toRadians(12))+200.0/144*Math.sin(Math.toRadians(12)));
        float card=Math.max(1,Math.min(112,Math.min(height*.30f,(width-32-gap*(count-1))/(count*extent))));
        float step=card*extent+gap;
        float norm=count==1?0:(index-(count-1)*.5f)/((count-1)*.5f);
        return new Position(width*.5f+(index-(count-1)*.5f)*step,height*.43f+Math.abs(norm)*Math.abs(norm)*card*.28f,norm*12,card);
    }
}
