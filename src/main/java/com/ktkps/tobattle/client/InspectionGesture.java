package com.ktkps.tobattle.client;

import java.util.function.Predicate;

/** Shared Alt inspection: pin one visible identity until Alt is released or the view is dismissed. */
public final class InspectionGesture<I> {
    private I selected;
    private float scroll;
    private boolean dismissed;
    public void update(boolean alt, boolean enabled, I candidate, Predicate<I> readable) {
        if (!alt) { selected=null; scroll=0; dismissed=false; return; }
        if (!enabled || dismissed) { selected=null; scroll=0; return; }
        if (selected!=null) { if (!readable.test(selected)) dismiss(); return; }
        if (candidate!=null && readable.test(candidate)) selected=candidate;
    }
    public I selected() { return selected; }
    public boolean active() { return selected!=null; }
    public float scroll() { return scroll; }
    public void scroll(double amount) { if(active())scroll=Math.clamp(scroll-(float)amount*.08f,0,1); }
    public void dismiss() { selected=null; scroll=0; dismissed=true; }
}
