package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.statistics.BattleStatistics;
import com.ktkps.tobattle.client.render.*;
import net.minecraft.client.gui.GuiGraphics;
import java.util.*;

/** One paired result and the two exact starting compositions captured by the server. */
final class StatisticsMatchupWindow extends WorkspaceWindow {
    private final TabletopScreen owner;
    private BattleStatistics.Matchup matchup;
    private BattleStatistics.Row result;
    private int scroll;
    private String hovered="";
    StatisticsMatchupWindow(TabletopScreen owner){super("statistics_matchup");this.owner=owner;width=620;height=420;}
    @Override boolean persistent(){return false;}
    @Override int minimumWidth(){return 400;}
    void show(BattleStatistics.Matchup matchup,BattleStatistics.Row result){this.matchup=matchup;this.result=result;scroll=0;}
    private int panelWidth(){return (width-30)/2;}
    private int columns(){return Math.max(1,(panelWidth()-12)/58);}
    private int rows(BattleStatistics.Endpoint endpoint){return (endpoint.deck().size()+1+columns()-1)/columns();}
    private int maximum(){return matchup==null?0:Math.max(0,190+Math.max(rows(matchup.left()),rows(matchup.right()))*84-height);}
    private String sideName(BattleStatistics.Endpoint endpoint){return endpoint.player()?label("stats.players.side"):owner.entityName(endpoint.entity());}
    @Override void content(GuiGraphics g,int mx,int my){if(matchup==null)return;scroll=Math.clamp(scroll,0,maximum());hovered="";
        g.drawString(font,WorkspaceSkin.fit(font,label(matchup.mirror()?"stats.matchup.mirror_results":"stats.matchup.results",result.games(),result.wins(),result.losses(),result.draws()),width-24),x+12,y+34,WorkspaceSkin.INK,false);
        g.drawString(font,WorkspaceSkin.fit(font,label(matchup.mirror()?"stats.matchup.mirror":"stats.matchup.perspective"),width-24),x+12,y+51,WorkspaceSkin.MUTED,false);
        int bar=x+12,available=width-24;g.fill(bar,y+69,bar+available,y+74,WorkspaceSkin.EDGE);
        if(result.games()>0&&!matchup.mirror()){int wins=(int)(available*result.wins()/result.games()),losses=(int)(available*result.losses()/result.games());g.fill(bar,y+69,bar+wins,y+74,WorkspaceSkin.GOOD);g.fill(bar+wins,y+69,bar+wins+losses,y+74,WorkspaceSkin.DANGER);}
        for(int side=0;side<2;side++){
            var endpoint=side==0?matchup.left():matchup.right();int bx=x+10+side*(panelWidth()+10),w=panelWidth();
            WorkspaceSkin.box(g,bx,y+84,w,height-96,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
            g.drawString(font,WorkspaceSkin.fit(font,(side==0?"A · ":"B · ")+sideName(endpoint),w-12),bx+6,y+93,WorkspaceSkin.ACCENT,false);
            g.drawString(font,WorkspaceSkin.fit(font,owner.cardName(endpoint.hero()),w-12),bx+6,y+109,WorkspaceSkin.INK,false);
            button(g,bx+6,y+125,w-12,"stats.matchup.inspect",at(mx,my,bx+6,y+125,w-12,20));
            var cards=new ArrayList<String>();cards.add(endpoint.hero());cards.addAll(new TreeMap<>(endpoint.deck()).keySet());
            try(var clip=GuiRenderScope.clipLocal(g,bx+4,y+153,w-8,Math.max(1,height-169))){
                for(int i=0;i<cards.size();i++){String id=cards.get(i);int cx=bx+7+i%columns()*58,cy=y+155+i/columns()*84-scroll;if(cy+80<y+153||cy>y+height-16)continue;var d=owner.display(id);if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),cx+24,cy+34,46,64,0,0,true,false);
                    g.drawString(font,"×"+(i==0?1:endpoint.deck().get(id)),cx+15,cy+69,WorkspaceSkin.MUTED,false);if(at(mx,my,cx,cy,50,80)&&my>=y+153&&my<y+height-16)hovered=id;
                }
            }
        }
    }
    @Override void overlay(GuiGraphics g,int mx,int my){if(!hovered.isEmpty())WorkspaceSkin.tooltip(g,font,net.minecraft.network.chat.Component.literal(owner.cardName(hovered)),mx,my,viewportWidth,viewportHeight);}
    @Override void click(double mx,double my,int button){if(button!=0||matchup==null)return;for(int side=0;side<2;side++)if(at(mx,my,x+16+side*(panelWidth()+10),y+125,panelWidth()-12,20)){var endpoint=side==0?matchup.left():matchup.right();owner.hideWindow(id);owner.hideWindow("statistics");owner.inspectComposition(endpoint.hero(),endpoint.deck());return;}}
    @Override void scroll(double mx,double my,double amount){scroll=(int)Math.clamp(scroll-amount*30,0,maximum());}
}
