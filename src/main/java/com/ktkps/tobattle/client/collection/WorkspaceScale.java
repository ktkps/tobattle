package com.ktkps.tobattle.client.collection;

/** One root transform for layout, rendering and pointer coordinates of the entire workbench. */
public final class WorkspaceScale {
    public static final float MIN=.5f,MAX=1.8f;
    private float value;
    private int screenWidth=1,screenHeight=1;
    public WorkspaceScale(float value){value(value);}
    public float value(){return value;}
    public void value(float requested){value=Math.round(Math.clamp(Float.isFinite(requested)?requested:1,MIN,MAX)*100)/100f;}
    public void resize(int width,int height){screenWidth=Math.max(1,width);screenHeight=Math.max(1,height);}
    public int width(){return Math.max(1,(int)Math.ceil(screenWidth/(double)value));}
    public int height(){return Math.max(1,(int)Math.ceil(screenHeight/(double)value));}
    public double local(double screen){return screen/value;}
    public double screen(double local){return local*value;}
}
