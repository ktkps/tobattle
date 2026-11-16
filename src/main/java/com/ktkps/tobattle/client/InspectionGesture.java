package com.ktkps.tobattle.client;

import java.util.function.Predicate;

/** Shared click/drag discrimination and pinned readable identity. Never moves a card or sends a command. */
public final class InspectionGesture<I> {
    private I selected;

    private I pressed;private double x,y;private boolean dragged;
    public void update(boolean enabled,Predicate<I> readable){if(!enabled||selected!=null&&!readable.test(selected))dismiss();}
    public void press(I candidate,double x,double y){pressed=candidate;this.x=x;this.y=y;dragged=false;}
    public void move(double x,double y){if(pressed!=null&&Math.hypot(x-this.x,y-this.y)>4)dragged=true;}
    public boolean release(double x,double y,Predicate<I> readable){move(x,y);var candidate=pressed;pressed=null;if(candidate==null||dragged||!readable.test(candidate))return false;open(candidate,readable);return true;}
    public void open(I candidate,Predicate<I> readable){if(candidate!=null&&readable.test(candidate)){selected=candidate;}}
    public I selected() { return selected; }
    public boolean active() { return selected!=null; }
    public void dismiss() { selected=pressed=null; }
}
