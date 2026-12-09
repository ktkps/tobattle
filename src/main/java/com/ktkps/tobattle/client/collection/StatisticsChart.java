package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.statistics.BattleStatistics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import static com.ktkps.tobattle.client.collection.WorkspaceWindow.*;

/** Plot geometry and range gesture only. Every plotted value comes from the server report. */
final class StatisticsChart {
    private int x,y,width,height,anchor,pointer;
    private long from,until;
    private boolean dragging;
    private String tooltip;
    boolean contains(double mx,double my){return at(mx,my,x,y,width,height);}
    void render(GuiGraphics g,Font font,BattleStatistics.Report report,boolean rate,int bx,int by,int bw,int bh,int mx,int my){
        x=bx;y=by;width=bw;height=Math.max(32,bh);tooltip=null;WorkspaceSkin.box(g,x,y,width,height,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
        int left=x+34,right=x+width-10,top=y+10,bottom=y+height-22;var points=report.timeline();
        long maximum=Math.max(1,points.stream().mapToLong(BattleStatistics.Point::matches).max().orElse(1));
        for(int i=0;i<=2;i++){int gy=top+(bottom-top)*i/2;g.fill(left,gy,right,gy+1,0xFF303B5D);String value=rate?(100-i*50)+"%":Long.toString(Math.round(maximum*(1-i*.5)));g.drawString(font,value,x+4,gy-3,WorkspaceSkin.FAINT,false);}
        var format=DateTimeFormatter.ofPattern(report.interval()<86_400_000L?"dd.MM HH:mm":report.until()-report.from()>365*86_400_000L?"dd.MM.yy":"dd.MM",Locale.ROOT).withZone(ZoneId.systemDefault());
        g.drawString(font,format.format(Instant.ofEpochMilli(report.from())),left,bottom+8,WorkspaceSkin.FAINT,false);String end=format.format(Instant.ofEpochMilli(report.until()-1));g.drawString(font,end,right-font.width(end),bottom+8,WorkspaceSkin.FAINT,false);
        int oldX=0,oldY=0;boolean connected=false;
        for(var point:points){
            int px=left+(int)((center(point,report)-report.from())/Math.max(1,report.until()-report.from())*(right-left));px=Math.clamp(px,left,right);
            boolean present=!rate||point.wins()+point.losses()>0;double value=rate?point.wins()/(double)Math.max(1,point.wins()+point.losses()):point.matches()/(double)maximum;int py=bottom-(int)((bottom-top)*value);
            if(present){if(connected)line(g,oldX,oldY,px,py,rate?WorkspaceSkin.GOOD:WorkspaceSkin.ACCENT);g.fill(px-1,py-1,px+2,py+2,rate?WorkspaceSkin.GOOD:WorkspaceSkin.ACCENT);oldX=px;oldY=py;}connected=present;
        }
        if(report.matches()==0)g.drawCenteredString(font,text("stats.empty"),x+width/2,y+height/2-4,WorkspaceSkin.MUTED);
        if(contains(mx,my)&&mx>=left&&!points.isEmpty()){
            var point=points.stream().min(java.util.Comparator.comparingDouble(p->Math.abs(left+(center(p,report)-report.from())/(double)Math.max(1,report.until()-report.from())*(right-left)-mx))).orElseThrow();
            int px=Math.clamp(mx,left,right);g.fill(px,top,px+1,bottom,0x889CAFE7);
            var percent=java.text.NumberFormat.getPercentInstance(Locale.forLanguageTag(com.ktkps.tobattle.client.ClientCardTexts.language().replace('_','-')));percent.setMaximumFractionDigits(1);
            String percentage=point.wins()+point.losses()==0?"—":percent.format(point.wins()/(double)(point.wins()+point.losses()));
            tooltip=format.format(Instant.ofEpochMilli(Math.max(report.from(),point.time())))+" · "+label("stats.chart.point",point.matches(),percentage);
        }
        if(dragging){int a=Math.clamp(Math.min(anchor,pointer),left,right),b=Math.clamp(Math.max(anchor,pointer),left,right);g.fill(a,top,b,bottom,0x335D7EC0);}
    }
    private static double center(BattleStatistics.Point point,BattleStatistics.Report report){long start=Math.max(point.time(),report.from()),end=Math.min(point.time()+report.interval(),report.until());return start+(end-start)*.5;}
    static void line(GuiGraphics g,int x0,int y0,int x1,int y1,int color){int steps=Math.max(1,Math.max(Math.abs(x1-x0),Math.abs(y1-y0)));for(int i=0;i<=steps;i++){int x=x0+(x1-x0)*i/steps,y=y0+(y1-y0)*i/steps;g.fill(x,y,x+1,y+1,color);}}
    void tooltip(GuiGraphics g,Font font,int mx,int my,int vw,int vh){if(tooltip!=null&&!dragging)WorkspaceSkin.tooltip(g,font,net.minecraft.network.chat.Component.literal(tooltip),mx,my,vw,vh);}
    void press(double mx,BattleStatistics.Report report){dragging=true;anchor=pointer=(int)mx;from=report.from();until=report.until();}
    void move(double mx){if(dragging)pointer=(int)mx;}
    long[] release(double mx){if(!dragging)return null;dragging=false;pointer=(int)mx;if(Math.abs(pointer-anchor)<8)return null;int left=x+34,right=x+width-10;double a=Math.clamp((Math.min(anchor,pointer)-left)/(double)Math.max(1,right-left),0,1),b=Math.clamp((Math.max(anchor,pointer)-left)/(double)Math.max(1,right-left),0,1);return new long[]{from+(long)((until-from)*a),from+(long)((until-from)*b)};}
    void cancel(){dragging=false;}
}
