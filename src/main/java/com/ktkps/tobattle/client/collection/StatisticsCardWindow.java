package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.statistics.BattleStatistics;
import com.ktkps.tobattle.client.ClientCardTexts;
import com.ktkps.tobattle.client.render.*;
import net.minecraft.client.gui.GuiGraphics;
import java.time.*;
import java.time.format.*;
import java.util.*;

/** Immutable per-card metric snapshot. Values and denominators are provided by the server. */
final class StatisticsCardWindow extends WorkspaceWindow {
    private final TabletopScreen owner;
    private String card="";
    private BattleStatistics.Report report;
    private int scroll;
    StatisticsCardWindow(TabletopScreen owner){super("statistics_card");this.owner=owner;width=540;height=310;}
    @Override boolean persistent(){return false;}
    @Override int minimumWidth(){return 380;}
    void show(String card,BattleStatistics.Report report){this.card=card;this.report=report;scroll=0;}
    private Locale locale(){return Locale.forLanguageTag(ClientCardTexts.language().replace('_','-'));}
    private String number(long n){return java.text.NumberFormat.getIntegerInstance(locale()).format(n);}
    private String percent(long n,long total){if(total==0)return "—";var f=java.text.NumberFormat.getPercentInstance(locale());f.setMaximumFractionDigits(2);return f.format(n/(double)total);}
    private int bodyHeight(){return Math.max(height,width<280?520:width<420?430:310);}
    @Override void content(GuiGraphics g,int mx,int my){if(report==null)return;
        var values=report.cardRates().get(card);if(values==null)return;var d=owner.display(card);boolean compact=width<420,single=width<280;int body=bodyHeight();scroll=Math.clamp(scroll,0,body-height);
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,-scroll,0);int textX=compact?x+12:x+124,textWidth=compact?width-24:width-140;
            if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),compact?x+width*.5f:x+62,y+108,84,117,0,0,true,false);
            g.drawString(font,WorkspaceSkin.fit(font,owner.cardName(card),textWidth),textX,y+35,WorkspaceSkin.INK,false);
            int metricY=y+(compact?180:55),tile=single?width-24:compact?(width-28)/2:(width-140)/2;
            metric(g,textX,metricY,tile,"stats.pickrate",percent(values.included(),values.population()),label("stats.card.picks",number(values.included()),number(values.population())));
            metric(g,single?textX:textX+tile+6,single?metricY+85:metricY,tile,"stats.column.winrate",percent(values.wins(),values.wins()+values.losses()),label("stats.card.wins",number(values.wins()),number(values.wins()+values.losses())));
            int outcomes=metricY+(single?172:87);g.drawString(font,WorkspaceSkin.fit(font,label("stats.card.outcomes",number(values.losses()),number(values.draws()),number(values.actors())),textWidth),textX,outcomes,WorkspaceSkin.MUTED,false);
            if(values.wins()+values.losses()<30)g.drawString(font,text("stats.dashboard.small"),textX,outcomes+18,WorkspaceSkin.ACCENT,false);
            var format=DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale()).withZone(ZoneId.systemDefault());String dates=label("stats.card.period",format.format(Instant.ofEpochMilli(report.from())),format.format(Instant.ofEpochMilli(report.until()-1)));
            int top=y+body-(report.query().player()!=null?120:104);g.drawString(font,WorkspaceSkin.fit(font,dates,width-24),x+12,top,WorkspaceSkin.FAINT,false);g.drawString(font,WorkspaceSkin.fit(font,label("stats.card.population",label("stats.owner."+report.query().owner()),label("stats.opponent."+report.query().opponent())),width-24),x+12,top+16,WorkspaceSkin.FAINT,false);
            if(report.query().player()!=null){String playerName=report.players().stream().filter(p->p.id().equals(report.query().player())).map(BattleStatistics.Player::name).findFirst().orElse(report.query().player().toString());g.drawString(font,WorkspaceSkin.fit(font,label("stats.card.player",playerName),width-24),x+12,top+48,WorkspaceSkin.ACCENT,false);}
            boolean context=!report.query().hero().isEmpty()||!report.query().entity().isEmpty();
            if(context)g.drawString(font,WorkspaceSkin.fit(font,label("stats.card.context",report.query().hero().isEmpty()?label("stats.any"):owner.cardName(report.query().hero()),report.query().entity().isEmpty()?label("stats.any"):owner.entityName(report.query().entity())),width-24),x+12,top+32,WorkspaceSkin.FAINT,false);
            g.drawString(font,WorkspaceSkin.fit(font,label("stats.card.denominator"),width-24),x+12,top+(report.query().player()!=null?64:context?48:32),WorkspaceSkin.MUTED,false);
            button(g,x+12,y+body-32,Math.min(150,width-24),"stats.card.inspect",at(mx,my+scroll,x+12,y+body-32,Math.min(150,width-24),18));
        }
        if(body>height){int track=height-HEADER-8,thumb=Math.max(12,track*height/body),offset=(track-thumb)*scroll/Math.max(1,body-height);g.fill(x+width-5,y+HEADER+4+offset,x+width-3,y+HEADER+4+offset+thumb,WorkspaceSkin.BORDER);}
    }
    private void metric(GuiGraphics g,int bx,int by,int w,String title,String value,String detail){WorkspaceSkin.box(g,bx,by,w-4,75,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);g.drawString(font,WorkspaceSkin.fit(font,label(title),w-16),bx+7,by+8,WorkspaceSkin.MUTED,false);try(var pose=GuiRenderScope.pose(g)){g.pose().translate(bx+7,by+25,0);g.pose().scale(2,2,1);g.drawString(font,WorkspaceSkin.fit(font,value,(w-16)/2),0,0,WorkspaceSkin.INK,false);}g.drawString(font,WorkspaceSkin.fit(font,detail,w-16),bx+7,by+59,WorkspaceSkin.FAINT,false);}
    @Override void click(double mx,double my,int button){my+=scroll;int imageX=width<420?x+width/2-42:x+20;if(button==0&&(at(mx,my,x+12,y+bodyHeight()-32,Math.min(150,width-24),18)||at(mx,my,imageX,y+49,84,117)))owner.inspectDefinition(card);}
    @Override void scroll(double mx,double my,double amount){scroll=Math.clamp(scroll-(int)Math.signum(amount)*24,0,bodyHeight()-height);}
}
