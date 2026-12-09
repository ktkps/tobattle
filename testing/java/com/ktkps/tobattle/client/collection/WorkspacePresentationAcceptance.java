package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.acceptance.Checks;
import java.util.*;
import static com.ktkps.tobattle.acceptance.Checks.*;

/** Desktop presentation contracts without starting Minecraft or using the mouse. */
public final class WorkspacePresentationAcceptance {
    public static void run(Checks checks){
        checks.run("statistics grid: scrolling reaches every card without activating gaps or clipped tiles",()->{
            var grid=new StatisticsCardGrid();grid.layout(460,240,80);equal(2,grid.columns());equal(0,grid.hit(10,10));equal(-1,grid.hit(grid.tileWidth()+2,10));equal(-1,grid.hit(10,180));equal(-1,grid.hit(10,240));
            grid.wheel(-10000);equal(79,grid.hit(grid.left(79)+10,grid.top(79)+10));grid.wheel(10000);equal(0,grid.hit(10,10));
            check(grid.pressBar(230),"Scroll track did not capture pointer");grid.dragBar(10000);equal(79,grid.hit(grid.left(79)+10,grid.top(79)+10));grid.release();
            grid.layout(460,240,1);equal(0,grid.maximum());equal(0,grid.hit(10,10));grid.layout(800,240,80);equal(5,grid.columns());grid.reset();equal(0,grid.hit(10,10));
        });
        checks.run("workspace toolbar: every action remains reachable at Minecraft GUI widths",()->{
            var toolbar=new WorkspaceToolbar(null);
            for(int width:new int[]{178,213,237,320,384,408,427,640,960}){
                toolbar.resize(width);var reached=EnumSet.noneOf(WorkspaceToolbar.Action.class);
                for(int y=0;y<WorkspaceSkin.BAR;y++)for(int x=0;x<width;x++)reached.add(toolbar.hit(x,y));
                for(var action:WorkspaceToolbar.Action.values())check(reached.contains(action),"Unreachable toolbar action at "+width+": "+action);
                check(toolbar.anchorX(WorkspaceToolbar.Action.ADD)>=0&&toolbar.anchorX(WorkspaceToolbar.Action.ADD)<width,"Menu anchor escapes the screen");
            }
        });
        checks.run("workspace scale: layout and pointer share one invertible transform",()->{
            for(float value:new float[]{.5f,.75f,1,1.25f,1.8f})for(int width:new int[]{320,427,960}){
                var scale=new WorkspaceScale(value);scale.resize(width,240);
                check(scale.screen(scale.width())>=width,"Scaled layout leaves an uncovered edge");
                for(double pointer:new double[]{0,17.25,width-1})check(Math.abs(scale.screen(scale.local(pointer))-pointer)<.00001,"Pointer mapping differs from rendering");
            }
            var scale=new WorkspaceScale(Float.NaN);equal(1f,scale.value());scale.value(-100);equal(.5f,scale.value());scale.value(100);equal(1.8f,scale.value());
            var zoom=new WorkspaceZoom();zoom.resize(320,240);check(zoom.contains(300,220),"Corner magnifier is unreachable");check(!zoom.contains(250,220),"Collapsed magnifier occupies a slider-sized area");
        });
        checks.run("workspace menu: disabled commands cannot execute and enabled commands execute once",()->{
            var font=new net.minecraft.client.gui.Font(id->null,false){@Override public int width(String value){return value.length()*6;}};
            var menu=new WorkspaceMenu(font);int[] actions={0};
            var rows=List.of(WorkspaceMenu.Item.action("rename",WorkspaceSkin.Icon.RENAME,()->actions[0]++,false),WorkspaceMenu.Item.separator(),WorkspaceMenu.Item.action("delete",WorkspaceSkin.Icon.DELETE,()->actions[0]++,true).destructive());
            menu.show(rows,8,40,320,240);menu.click(20,52,0);equal(0,actions[0]);check(menu.open(),"Disabled action dismisses menu before it can be understood");
            menu.click(20,85,0);equal(1,actions[0]);check(!menu.open(),"Executed menu remains active");menu.click(20,85,0);equal(1,actions[0]);
        });
        checks.run("statistics client: keeps report during refresh and ignores stale or unordered fragments",()->{
            var sent=new ArrayList<com.ktkps.tobattle.network.StatisticsNetwork.Request>();long[] now={0};var client=new StatisticsReportClient(sent::add,()->now[0]);
            var query=new com.ktkps.tobattle.statistics.BattleStatistics.Query(0,0,0,"",0,"",0,0,0,"","");var report=com.ktkps.tobattle.statistics.BattleStatistics.report(List.of(),query,1000);String json=new com.google.gson.Gson().toJson(report);
            client.request(query);client.tick();equal(0,sent.size());now[0]=221;client.tick();equal(1,sent.size());
            var first=sent.getFirst();client.receive(new com.ktkps.tobattle.network.StatisticsNetwork.Reply(first.id(),0,1,json));check(client.report()!=null&&!client.busy(),"Report did not commit atomically");var previous=client.report();
            client.request(query);check(client.report()==previous,"Refresh blanked the report");now[0]=450;client.tick();equal(2,sent.size());client.receive(new com.ktkps.tobattle.network.StatisticsNetwork.Reply(first.id(),0,1,json));check(client.busy(),"Stale response completed a newer request");
            client.receive(new com.ktkps.tobattle.network.StatisticsNetwork.Reply(sent.getLast().id(),1,2,"{}"));check(client.failed()&&!client.busy()&&client.report()==previous,"Unordered fragments replaced the valid report");
        });
        checks.run("workspace skin: pixel icons have stable nine-pixel geometry",()->{
            for(var icon:WorkspaceSkin.Icon.values()){equal(9,icon.pixels.length);for(String row:icon.pixels){equal(9,row.length());check(row.matches("[01]{9}"),"Invalid icon bitmap: "+icon);}}
        });
    }
    private WorkspacePresentationAcceptance(){}
}
