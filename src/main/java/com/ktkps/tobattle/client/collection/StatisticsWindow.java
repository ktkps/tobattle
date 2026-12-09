package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.statistics.BattleStatistics;
import com.ktkps.tobattle.client.ClientCardTexts;
import com.ktkps.tobattle.client.render.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.time.*;
import java.util.*;

/** Administrative card, composition and paired-matchup reports with a shared filter draft. */
final class StatisticsWindow extends WorkspaceWindow {
    private final TabletopScreen owner;
    private final StatisticsReportClient reports=new StatisticsReportClient();
    private final List<StatisticsPicker> pickers;
    private final StatisticsCardWindow cardWindow;
    private final StatisticsMatchupWindow matchupWindow;
    private UUID player;
    private boolean trend;
    private final StatisticsChart chart=new StatisticsChart();
    private final StatisticsCardGrid cardGrid=new StatisticsCardGrid();
    private final WorkspaceSelect select=new WorkspaceSelect(font);
    private final MobPortraits portraits=new MobPortraits();
    private final EditBox fromDate=search("stats.date.from"),untilDate=search("stats.date.until");
    private int tab=1,side=1,opponent,period=2,condition,minimum=0,offset,sort;
    private int draftSide,draftOpponent,draftCondition,draftMinimum,filterScroll;
    private String version="current",draftVersion="current",hero="",card="",entity="",dateError="";
    private long from,until;
    private boolean filters,rate,customRequested;
    private String openedFrom="",openedUntil="";
    private boolean initialized;
    StatisticsWindow(TabletopScreen owner){super("statistics");this.owner=owner;width=660;height=450;pickers=List.of(new StatisticsPicker(0,owner),new StatisticsPicker(1,owner),new StatisticsPicker(2,owner),new StatisticsPicker(3,owner));cardWindow=new StatisticsCardWindow(owner);matchupWindow=new StatisticsMatchupWindow(owner);fromDate.setMaxLength(10);untilDate.setMaxLength(10);}
    StatisticsPicker picker(int kind){return pickers.get(kind);}
    StatisticsCardWindow cardWindow(){return cardWindow;}
    StatisticsMatchupWindow matchupWindow(){return matchupWindow;}
    private Locale locale(){return Locale.forLanguageTag(ClientCardTexts.language().replace('_','-'));}
    private String number(long n){return java.text.NumberFormat.getIntegerInstance(locale()).format(n);}
    private String percent(long a,long b){if(b==0)return "—";var f=java.text.NumberFormat.getPercentInstance(locale());f.setMaximumFractionDigits(1);return f.format(a/(double)b);}
    private void request(boolean reset){if(reset){offset=0;cardGrid.reset();}long now=System.currentTimeMillis(),start=from,end=until;
        if(period<5){long days=new int[]{1,7,30,90,365}[period];start=Math.max(0,now-days*86_400_000L);end=now+1;}else if(period==5){start=end=0;}
        reports.request(new BattleStatistics.Query(tab,side,opponent,entity,0,version,condition,minimum,offset,hero,card,sort,start,end,player));initialized=true;
    }
    private BattleStatistics.Report report(){var r=reports.report();return r!=null&&r.query().tab()==tab?r:null;}
    private int tabsWidth(){return (width-46)/3;}
    private int chipWidth(){return (width-32)/4;}
    private int tableTop(){return y+139;}
    private int pageSize(){return Math.clamp((height-170)/56,1,24);}
    @Override int minimumWidth(){return 420;}
    @Override int minimumHeight(){return 280;}
    @Override void content(GuiGraphics g,int mx,int my){
        if(!initialized)request(true);reports.tick();int tw=tabsWidth();
        for(int i=1;i<=3;i++)WorkspaceSkin.tab(g,font,x+8+(i-1)*tw,y+27,tw-2,text("stats.tab."+i),tab==i,at(mx,my,x+8+(i-1)*tw,y+27,tw-2,21));
        WorkspaceSkin.button(g,font,x+width-32,y+27,23,21,Component.empty(),at(mx,my,x+width-32,y+27,23,21),trend);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CHART,x+width-25,y+33,trend?WorkspaceSkin.ACCENT:WorkspaceSkin.MUTED);
        combo(g,x+9,y+54,width-135,text("stats.range."+period));button(g,x+width-121,y+54,84,"stats.filters",at(mx,my,x+width-121,y+54,84,20));WorkspaceSkin.button(g,font,x+width-32,y+54,23,20,Component.empty(),at(mx,my,x+width-32,y+54,23,20),false);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.RESET,x+width-25,y+60,WorkspaceSkin.MUTED);
        for(int i=0;i<4;i++)chip(g,i,x+10+i*(chipWidth()+4),y+82,chipWidth(),mx,my);
        var r=report();if(r==null){g.drawCenteredString(font,text(reports.failed()?"stats.failed":"stats.loading"),x+width/2,y+144,WorkspaceSkin.MUTED);return;}
        if(trend)trend(g,r,mx,my);else if(tab==1)cards(g,r,mx,my);else ranking(g,r,mx,my);
        String status=reports.failed()?label("stats.failed"):reports.busy()?label("stats.loading"):label("stats.dashboard.sample",number(r.matches()),number(r.participants()));
        g.drawString(font,WorkspaceSkin.fit(font,status,width-120),x+10,y+height-17,reports.failed()?WorkspaceSkin.DANGER:WorkspaceSkin.FAINT,false);
    }
    private void chip(GuiGraphics g,int kind,int bx,int by,int bw,int mx,int my){
        String id=kind==0?hero:kind==1?card:kind==2?entity:player==null?"":player.toString();WorkspaceSkin.box(g,bx,by,bw,23,at(mx,my,bx,by,bw,23)?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,id.isEmpty()?WorkspaceSkin.BORDER:WorkspaceSkin.ACCENT_DARK);
        if(!id.isEmpty()&&kind<2){var d=owner.display(id);if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),bx+12,by+11,12,17,0,0,true,false);}
        else if(!id.isEmpty()&&kind==2)portraits.render(g,id,bx+2,by+1,20,20,0,0);else WorkspaceSkin.icon(g,kind==2?WorkspaceSkin.Icon.MOB:WorkspaceSkin.Icon.CARDS,bx+7,by+7,WorkspaceSkin.FAINT);
        String title=kind==3?playerName():id.isEmpty()?label("stats.pick."+kind):kind==2?owner.entityName(id):owner.cardName(id);g.drawString(font,WorkspaceSkin.fit(font,title,bw-33),bx+25,by+8,WorkspaceSkin.INK,false);
    }
    private String playerName(){var r=report();return player==null?label(side==1?"stats.players.all":"stats.owner."+side):r==null?player.toString():r.players().stream().filter(p->p.id().equals(player)).map(BattleStatistics.Player::name).findFirst().orElse(player.toString());}
    private void trend(GuiGraphics g,BattleStatistics.Report r,int mx,int my){
        g.drawString(font,text("stats.dashboard.trend"),x+10,y+120,WorkspaceSkin.MUTED,false);
        int bx=x+width-158;WorkspaceSkin.tab(g,font,bx,y+113,70,text("stats.chart.matches"),!rate,at(mx,my,bx,y+113,70,21));
        if(side!=0)WorkspaceSkin.tab(g,font,bx+72,y+113,76,text("stats.column.winrate"),rate,at(mx,my,bx+72,y+113,76,21));
        chart.render(g,font,r,rate&&side!=0,x+10,y+140,width-20,Math.max(40,height-170),mx,my);
    }
    private String endpointName(BattleStatistics.Endpoint endpoint){return (endpoint.player()?label("stats.players.side"):owner.entityName(endpoint.entity()))+" · "+owner.cardName(endpoint.hero());}
    private void gridLayout(BattleStatistics.Report r){cardGrid.layout(width-28,Math.max(1,height-168),r.rows().size());}
    private void cards(GuiGraphics g,BattleStatistics.Report r,int mx,int my){
        gridLayout(r);
        WorkspaceSkin.tab(g,font,x+10,y+113,92,text("stats.column.games"),sort==0,at(mx,my,x+10,y+113,92,21));
        WorkspaceSkin.tab(g,font,x+106,y+113,96,text("stats.column.winrate"),sort==1,at(mx,my,x+106,y+113,96,21));
        int hovered=cardGrid.hit(mx-x-10,my-tableTop());
        try(var clip=GuiRenderScope.clipLocal(g,x+10,tableTop(),width-28,Math.max(1,height-168))){
            for(int i=0;i<r.rows().size();i++){
                int top=cardGrid.top(i);if(top+StatisticsCardGrid.TILE_HEIGHT<=0||top>=height-168)continue;
                var row=r.rows().get(i);var rates=r.cardRates().get(row.id());int bx=x+10+cardGrid.left(i),by=tableTop()+top,w=cardGrid.tileWidth();boolean over=i==hovered;
                WorkspaceSkin.box(g,bx,by,w,StatisticsCardGrid.TILE_HEIGHT,over?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,over?WorkspaceSkin.BORDER:WorkspaceSkin.EDGE);
                var d=owner.display(row.id());if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),bx+w/2,by+53,64,89,0,0,true,false);
                g.drawString(font,WorkspaceSkin.fit(font,owner.cardName(row.id()),w-12),bx+6,by+106,WorkspaceSkin.INK,false);
                tileMetric(g,bx,by+125,w,r.query().condition()==0?"stats.card.deck_winrate":"stats.column.winrate",percent(row.wins(),row.wins()+row.losses()),WorkspaceSkin.GOOD);
                tileMetric(g,bx,by+142,w,"stats.pickrate",rates==null?"—":percent(rates.included(),rates.population()),WorkspaceSkin.MUTED);
                tileMetric(g,bx,by+159,w,"stats.column.games",number(row.games()),WorkspaceSkin.MUTED);
            }
        }
        if(r.rows().isEmpty())g.drawCenteredString(font,text("stats.empty"),x+width/2,tableTop()+25,WorkspaceSkin.MUTED);
        if(cardGrid.maximum()>0){int sx=x+width-13,sy=tableTop();g.fill(sx,sy,sx+4,sy+height-168,WorkspaceSkin.EDGE);g.fill(sx,sy+cardGrid.thumbTop(),sx+4,sy+cardGrid.thumbTop()+cardGrid.thumbHeight(),WorkspaceSkin.MUTED);}
    }
    private void tileMetric(GuiGraphics g,int bx,int by,int w,String key,String value,int color){
        g.drawString(font,WorkspaceSkin.fit(font,label(key),Math.max(1,w-font.width(value)-18)),bx+6,by,WorkspaceSkin.FAINT,false);
        g.drawString(font,value,bx+w-6-font.width(value),by,color,false);
    }
    private void ranking(GuiGraphics g,BattleStatistics.Report r,int mx,int my){
        g.drawString(font,text("stats.column.name"),x+11,y+120,WorkspaceSkin.FAINT,false);g.drawString(font,text("stats.column.games"),x+width-167,y+120,WorkspaceSkin.FAINT,false);g.drawString(font,text(tab==3?"stats.matchup.left_winrate":"stats.column.winrate"),x+width-113,y+120,sort==1?WorkspaceSkin.ACCENT:WorkspaceSkin.FAINT,false);g.drawString(font,text(tab==3?"stats.matchup.draws":"stats.column.share"),x+width-54,y+120,WorkspaceSkin.FAINT,false);
        for(int i=0;i<Math.min(pageSize(),r.rows().size());i++){
            var row=r.rows().get(i);int cy=tableTop()+i*56;boolean over=at(mx,my,x+8,cy,width-16,53);WorkspaceSkin.box(g,x+8,cy,width-16,53,over?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,over?WorkspaceSkin.BORDER:WorkspaceSkin.EDGE);
            var pair=r.matchups().get(row.id());var d=owner.display(row.hero());
            if(tab==3&&pair!=null){
                if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),x+23,cy+26,20,28,0,0,true,false);
                var other=owner.display(pair.right().hero());if(other!=null)BattleCardRenderer.print(g,font,other.face(),other.stats(),x+44,cy+26,20,28,0,0,true,false);
                g.drawString(font,WorkspaceSkin.fit(font,"A · "+endpointName(pair.left()),Math.max(30,width-238)),x+61,cy+8,WorkspaceSkin.INK,false);
                g.drawString(font,WorkspaceSkin.fit(font,"B · "+endpointName(pair.right()),Math.max(30,width-238)),x+61,cy+22,WorkspaceSkin.MUTED,false);
                g.drawString(font,WorkspaceSkin.fit(font,label(pair.mirror()?"stats.matchup.mirror":"stats.matchup.row",number(row.wins()),number(row.losses()),number(row.draws())),Math.max(30,width-238)),x+61,cy+38,WorkspaceSkin.FAINT,false);
            }else{
                if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),x+29,cy+26,29,40,0,0,true,false);
                g.drawString(font,WorkspaceSkin.fit(font,label("stats.deck",owner.cardName(row.hero()),row.deck().values().stream().mapToInt(Integer::intValue).sum()+1),Math.max(30,width-228)),x+51,cy+13,WorkspaceSkin.INK,false);
                g.drawString(font,WorkspaceSkin.fit(font,label("stats.dashboard.players",number(row.actors())),Math.max(30,width-228)),x+51,cy+31,WorkspaceSkin.FAINT,false);
            }
            long games=row.games(),won=row.wins(),lost=row.losses();
            g.drawString(font,number(games),x+width-167,cy+13,WorkspaceSkin.MUTED,false);g.drawString(font,pair!=null&&pair.mirror()?"—":percent(won,won+lost),x+width-113,cy+13,WorkspaceSkin.GOOD,false);g.drawString(font,tab==3?percent(row.draws(),games):percent(games,r.participants()),x+width-54,cy+13,WorkspaceSkin.MUTED,false);
            int bar=x+width-113;g.fill(bar,cy+31,bar+42,cy+34,WorkspaceSkin.EDGE);if(won+lost>0&&(pair==null||!pair.mirror()))g.fill(bar,cy+31,bar+(int)(42*won/(double)(won+lost)),cy+34,WorkspaceSkin.GOOD);
        }
        if(r.rows().isEmpty())g.drawCenteredString(font,text("stats.empty"),x+width/2,tableTop()+25,WorkspaceSkin.MUTED);
        button(g,x+width-99,y+height-25,40,"previous",at(mx,my,x+width-99,y+height-25,40,18));button(g,x+width-55,y+height-25,45,"next",at(mx,my,x+width-55,y+height-25,45,18));
    }
    @Override void click(double mx,double my,int button){
        if(select.open()){if(select.contains(mx,my))select.click(mx,my);else select.close();return;}if(filters){filterClick(mx,my,button);return;}if(button!=0)return;
        fromDate.setFocused(false);untilDate.setFocused(false);
        if(at(mx,my,x+width-32,y+27,23,21)){trend=!trend;chart.cancel();return;}
        if(at(mx,my,x+8,y+27,3*tabsWidth(),21)){int next=1+Math.clamp((int)(mx-x-8)/tabsWidth(),0,2);if(next!=tab){tab=next;chart.cancel();request(true);}return;}
        if(at(mx,my,x+9,y+54,width-135,20)){var options=new ArrayList<WorkspaceSelect.Option>();for(int i=0;i<7;i++)options.add(new WorkspaceSelect.Option(i,text("stats.range."+i)));select.show(options,period,x+9,y+76,width-135,viewportWidth,viewportHeight,v->{if(v==6)openFilters(true);else{period=v;request(true);}});return;}
        if(at(mx,my,x+width-121,y+54,84,20)){openFilters(false);return;}if(at(mx,my,x+width-32,y+54,23,20)){request(false);return;}
        if(at(mx,my,x+10,y+82,width-20,23)){int kind=Math.clamp((int)(mx-x-10)/(chipWidth()+4),0,3);var current=report();if(kind==3)pickers.get(kind).players(current==null?List.of():current.players());pickers.get(kind).choose(id->{if(kind==0)hero=id;else if(kind==1)card=id;else if(kind==2)entity=id;else{player=id.isEmpty()?null:UUID.fromString(id);side=1;}request(true);});return;}
        var r=report();if(r==null)return;
        if(trend){if(at(mx,my,x+width-158,y+113,148,21)){rate=side!=0&&mx>=x+width-86;return;}if(chart.contains(mx,my)){chart.press(mx,r);return;}}
        else if(tab==1){
            gridLayout(r);
            if(at(mx,my,x+10,y+113,92,21)||at(mx,my,x+106,y+113,96,21)){sort=mx<x+106?0:1;request(true);return;}
            if(at(mx,my,x+width-15,tableTop(),8,Math.max(1,height-168))){cardGrid.pressBar(my-tableTop());return;}
            int index=cardGrid.hit(mx-x-10,my-tableTop());if(index>=0){cardWindow.show(r.rows().get(index).id(),r);owner.showWindow(cardWindow.id);}
        }
        else{
            if(at(mx,my,x+width-175,y+113,165,24)){sort=mx>=x+width-120&&mx<x+width-60?1:0;request(true);return;}
            if(at(mx,my,x+width-99,y+height-25,40,18)){offset=Math.max(0,offset-pageSize());request(false);return;}if(at(mx,my,x+width-55,y+height-25,45,18)){if(offset+pageSize()<r.totalRows()){offset+=pageSize();request(false);}return;}
            if(at(mx,my,x+8,tableTop(),width-16,pageSize()*56)){int index=(int)(my-tableTop())/56;if(index<r.rows().size()){var row=r.rows().get(index);if(tab==2){owner.hideWindow(id);owner.inspectComposition(row.hero(),row.deck());}else{var pair=r.matchups().get(row.id());if(pair!=null){matchupWindow.show(pair,row);owner.showWindow(matchupWindow.id);}}}}
        }
    }
    private int fw(){return Math.min(500,viewportWidth-16);}private int fh(){return Math.min(278,viewportHeight-WorkspaceSkin.BAR-16);}private int fx(){return (viewportWidth-fw())/2;}private int fy(){return WorkspaceSkin.BAR+(viewportHeight-WorkspaceSkin.BAR-fh())/2;}
    private void openFilters(boolean custom){customRequested=custom;filters=true;draftSide=side;draftOpponent=opponent;draftCondition=condition;draftMinimum=minimum;draftVersion=version;filterScroll=0;dateError="";var r=report();long start=from>0?from:r==null?System.currentTimeMillis()-30*86_400_000L:r.from(),end=until>0?until:r==null?System.currentTimeMillis():r.until()-1;fromDate.setValue(Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).toLocalDate().toString());untilDate.setValue(Instant.ofEpochMilli(end).atZone(ZoneId.systemDefault()).toLocalDate().toString());openedFrom=fromDate.getValue();openedUntil=untilDate.getValue();fromDate.setFocused(false);untilDate.setFocused(false);}
    private void filterLayout(){int half=(fw()-28)/2,top=fy()+141-filterScroll;fromDate.setX(fx()+18);untilDate.setX(fx()+half+24);fromDate.setY(top+6);untilDate.setY(top+6);fromDate.setWidth(half-14);untilDate.setWidth(half-14);}
    private void renderFilters(GuiGraphics g,int mx,int my){
        int bx=fx(),by=fy(),w=fw(),h=fh(),half=(w-28)/2;WorkspaceSkin.shadow(g,bx,by,w,h);WorkspaceSkin.box(g,bx,by,w,h,WorkspaceSkin.BACK,WorkspaceSkin.BORDER);g.drawString(font,text("stats.filters"),bx+11,by+10,WorkspaceSkin.INK,false);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CLOSE,bx+w-18,by+10,WorkspaceSkin.MUTED);
        filterLayout();try(var clip=GuiRenderScope.clipLocal(g,bx+5,by+30,w-10,h-65)){
            int top=by+34-filterScroll;combo(g,bx+10,top,half,text("stats.owner."+draftSide));combo(g,bx+16+half,top,half,text("stats.opponent."+draftOpponent));combo(g,bx+10,top+28,half,text(tab==1?"stats.condition."+draftCondition:"stats.condition.composition"));combo(g,bx+16+half,top+28,half,draftVersion.equals("current")?text("stats.current_version"):draftVersion.isEmpty()?text("stats.history"):text("stats.version",draftVersion.substring(0,Math.min(8,draftVersion.length()))));
            combo(g,bx+10,top+56,half,text("stats.minimum."+(draftMinimum==0?0:1)));g.drawString(font,text("stats.date.from"),bx+12,top+90,WorkspaceSkin.MUTED,false);g.drawString(font,text("stats.date.until"),bx+18+half,top+90,WorkspaceSkin.MUTED,false);
            for(var field:List.of(fromDate,untilDate)){WorkspaceSkin.box(g,field.getX()-6,field.getY()-6,half,23,WorkspaceSkin.PANEL,field.isFocused()?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);field.render(g,mx,my,0);}
            g.drawString(font,text("stats.date.format"),bx+12,top+138,WorkspaceSkin.FAINT,false);if(!dateError.isEmpty())g.drawString(font,text(dateError),bx+12,top+156,WorkspaceSkin.DANGER,false);
            if(reports.report()!=null)g.drawString(font,WorkspaceSkin.fit(font,label("stats.dashboard.retention",number(reports.report().retained()),number(BattleStatistics.RETAIN)),w-24),bx+12,top+176,WorkspaceSkin.FAINT,false);
        }
        button(g,bx+10,by+h-27,82,"workspace.cancel",at(mx,my,bx+10,by+h-27,82,20));WorkspaceSkin.button(g,font,bx+w-112,by+h-27,102,20,text("stats.apply"),at(mx,my,bx+w-112,by+h-27,102,20),true);
    }
    private void filterClick(double mx,double my,int button){if(button!=0)return;int bx=fx(),by=fy(),w=fw(),h=fh(),half=(w-28)/2;filterLayout();
        if(!at(mx,my,bx,by,w,h)||at(mx,my,bx+w-25,by,25,26)||at(mx,my,bx+10,by+h-27,82,20)){closeOverlay();return;}
        if(at(mx,my,bx+w-112,by+h-27,102,20)){applyFilters();return;}
        EditBox focused=null;if(at(mx,my,bx+5,by+30,w-10,h-65))for(var field:List.of(fromDate,untilDate))if(at(mx,my,field.getX()-6,field.getY()-6,half,23))focused=field;
        fromDate.setFocused(focused==fromDate);untilDate.setFocused(focused==untilDate);if(focused!=null){focused.mouseClicked(mx,my,button);return;}
        if(!at(mx,my,bx+5,by+30,w-10,h-65))return;
        int top=by+34-filterScroll;boolean right=mx>=bx+16+half;int which=at(mx,my,bx+10,top,w-20,20)?(right?1:0):at(mx,my,bx+10,top+28,w-20,20)?(right?3:2):at(mx,my,bx+10,top+56,half,20)?4:-1;
        if(which==2&&tab!=1)return;
        if(which>=0){int current=which==0?draftSide:which==1?draftOpponent:which==2?draftCondition:which==4?(draftMinimum==0?0:1):0;var choices=new ArrayList<WorkspaceSelect.Option>();var versions=reports.report()==null?List.<String>of():reports.report().versions();int count=which<2?3:which==2?6:which==4?2:versions.size()+2;for(int i=0;i<count;i++){var title=which<2?text((which==0?"stats.owner.":"stats.opponent.")+i):which==2?text("stats.condition."+i):which==4?text("stats.minimum."+i):i==0?text("stats.current_version"):i==1?text("stats.history"):text("stats.version",versions.get(i-2).substring(0,Math.min(8,versions.get(i-2).length())));choices.add(new WorkspaceSelect.Option(i,title));}
            select.show(choices,current,right?bx+16+half:bx+10,(int)my+12,half,viewportWidth,viewportHeight,v->{if(which==0)draftSide=v;else if(which==1)draftOpponent=v;else if(which==2)draftCondition=v;else if(which==4)draftMinimum=v==0?0:30;else draftVersion=v==0?"current":v==1?"":versions.get(v-2);});}
    }
    private void applyFilters(){
        try{if(customRequested||period==6||!openedFrom.equals(fromDate.getValue())||!openedUntil.equals(untilDate.getValue())){long start=LocalDate.parse(fromDate.getValue()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),end=LocalDate.parse(untilDate.getValue()).plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();if(start<0||start>=end||start>System.currentTimeMillis())throw new IllegalArgumentException();from=start;until=end;period=6;}}catch(RuntimeException invalid){dateError="stats.date.invalid";return;}
        side=draftSide;if(side!=1)player=null;opponent=draftOpponent;condition=draftCondition;minimum=draftMinimum;version=draftVersion;filters=false;fromDate.setFocused(false);untilDate.setFocused(false);request(true);
    }
    private void combo(GuiGraphics g,int bx,int by,int w,Component title){WorkspaceSkin.box(g,bx,by,w,20,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);g.drawString(font,WorkspaceSkin.fit(font,title.getString(),w-22),bx+6,by+6,WorkspaceSkin.MUTED,false);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.DOWN,bx+w-14,by+6,WorkspaceSkin.FAINT);}
    @Override void overlay(GuiGraphics g,int mx,int my){if(!filters&&!select.open()){if(trend)chart.tooltip(g,font,mx,my,viewportWidth,viewportHeight);if(!trend&&tab==3&&at(mx,my,x+width-119,y+113,64,24))WorkspaceSkin.tooltip(g,font,text("stats.matchup.rate_hint"),mx,my,viewportWidth,viewportHeight);if(!trend&&tab==1&&report()!=null&&cardGrid.hit(mx-x-10,my-tableTop())>=0)WorkspaceSkin.tooltip(g,font,text("stats.card.metric_hint",label("stats.condition."+report().query().condition())),mx,my,viewportWidth,viewportHeight);if(at(mx,my,x+width-32,y+27,23,21))WorkspaceSkin.tooltip(g,font,text("stats.trend.toggle"),mx,my,viewportWidth,viewportHeight);return;}try(var pose=GuiRenderScope.pose(g)){g.pose().translate(0,0,500);if(filters)renderFilters(g,mx,my);try(var top=GuiRenderScope.pose(g)){g.pose().translate(0,0,1200);select.render(g,mx,my);}}}
    @Override boolean overlayContains(double mx,double my){return filters&&at(mx,my,fx(),fy(),fw(),fh())||select.contains(mx,my);}
    @Override boolean dismissOverlay(double mx,double my){if((filters||select.open())&&!contains(mx,my)&&!overlayContains(mx,my)){closeOverlay();return true;}return false;}
    @Override boolean closeOverlay(){if(select.open()){select.close();return true;}if(filters){filters=false;fromDate.setFocused(false);untilDate.setFocused(false);return true;}return false;}
    @Override void move(double mx,double my){chart.move(mx);cardGrid.dragBar(my-tableTop());}
    @Override void release(double mx,double my,int button){cardGrid.release();var range=chart.release(mx);if(range!=null&&range[1]>range[0]){from=range[0];until=range[1];period=6;request(true);}}
    @Override void cancelPointer(){chart.cancel();cardGrid.release();}
    @Override void scroll(double mx,double my,double amount){if(select.open())select.scroll(amount);else if(filters)filterScroll=Math.clamp(filterScroll-(int)Math.signum(amount)*20,0,Math.max(0,228-(fh()-65)));else if(!trend&&tab==1&&report()!=null){gridLayout(report());cardGrid.wheel(amount);}else if(!trend&&report()!=null){offset=Math.clamp(offset+(amount<0?pageSize():-pageSize()),0,Math.max(0,report().totalRows()-pageSize()));request(false);}}
    @Override boolean key(int key,int scan,int modifiers){if(filters){if(key==257||key==335){applyFilters();return true;}if(key==258){boolean focus=!fromDate.isFocused();fromDate.setFocused(focus);untilDate.setFocused(!focus);return true;}return fromDate.isFocused()?fromDate.keyPressed(key,scan,modifiers):untilDate.isFocused()&&untilDate.keyPressed(key,scan,modifiers);}return false;}
    @Override boolean character(char c,int modifiers){return filters&&(fromDate.isFocused()?fromDate.charTyped(c,modifiers):untilDate.isFocused()&&untilDate.charTyped(c,modifiers));}
    @Override boolean typing(){return filters&&(fromDate.isFocused()||untilDate.isFocused());}
    @Override void blur(){super.blur();fromDate.setFocused(false);untilDate.setFocused(false);select.close();filters=false;chart.cancel();cardGrid.release();}
}
