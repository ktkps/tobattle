package com.ktkps.tobattle.client.render;

import com.ktkps.tobattle.client.collection.TabletopInspector;
import java.nio.file.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Deterministic work bounds, fairness, capture detail and safe overlap geometry. No FPS simulation. */
public final class CardRenderBudgetAcceptance {
    private CardRenderBudgetAcceptance(){}
    public static void run(Path report)throws Exception{
        var budget=new PortraitRefreshBudget();
        var tickets=new PortraitRefreshBudget.Ticket[40];int[] updated=new int[40];long[] stamp=new long[40];
        budget.beginFrame();
        for(int i=0;i<tickets.length;i++){tickets[i]=new PortraitRefreshBudget.Ticket();check(budget.request(tickets[i],true,true),"Cold portrait is missing");}
        int total=0,peak=0;
        for(int frame=1;frame<=180;frame++){
            budget.beginFrame();int captures=0;
            for(int i=0;i<tickets.length;i++){
                long target=(long)Math.floor(frame/60.0*20+(i%8)/8.0);
                if(budget.request(tickets[i],target!=stamp[i],false)){
                    stamp[i]=target;updated[i]++;captures++;budget.complete(250_000);
                }
            }
            check(captures<=PortraitRefreshBudget.LIMIT,"Warm portrait budget exceeded");total+=captures;peak=Math.max(peak,captures);
        }
        for(int n:updated)check(n>=10,"A visible portrait starves behind earlier cards");
        budget.beginFrame();budget.complete(PortraitRefreshBudget.NANOS);
        check(!budget.request(tickets[0],true,false),"Elapsed capture time does not defer work");
        var cold=new PortraitRefreshBudget.Ticket();check(budget.request(cold,true,true),"Time budget hides a new portrait");budget.forget(cold);
        budget.beginFrame();check(!budget.request(tickets[0],false,false),"Paused unchanged portrait is captured again");
        equal(1,CardCaptureResolution.scale(144));equal(2,CardCaptureResolution.scale(216));equal(3,CardCaptureResolution.scale(432));
        var tray=new TabletopInspector(0,0,88,600,40);
        equal(0f,tray.exposedHeight(0,0,-1));equal(100f,tray.exposedHeight(39,1,-1));
        check(tray.exposedHeight(0,1,-1)>=tray.step()+4,"Overlap clips rounded corners");
        check(tray.exposedHeight(0,1,1)>tray.exposedHeight(0,1,-1),"Raised card leaves a hole in the underlying draw order");
        Files.writeString(report.resolve("card-render-budget.txt"),"Deterministic workload: 40 visible animated portraits, 180 frames at 60 Hz. Warm captures="+total+", peak/frame="+peak+", per-portrait minimum="+java.util.Arrays.stream(updated).min().orElseThrow()+". Pixel counts per capture: 28800 / 115200 / 259200. This bounds scheduled work, not measured game FPS.\n");
        System.out.println("PASS card render budget: 40 portraits, bounded warm captures, no starvation, cold/paused lifecycle, resolution tiers and overlap clipping");
    }
}
