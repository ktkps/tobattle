package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.client.render.BattleCardRenderer;
import com.ktkps.tobattle.core.CardDefinition;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.function.Consumer;

/** Independent desktop selector. Geometry, focus, resize and stacking belong to WorkspaceWindows. */
final class StatisticsPicker extends WorkspaceWindow {
    private final TabletopScreen owner;
    private final int kind;
    private final MobPortraits portraits=new MobPortraits();
    private Consumer<String> selected;
    private int row;
    private List<com.ktkps.tobattle.statistics.BattleStatistics.Player> players=List.of();
    void players(List<com.ktkps.tobattle.statistics.BattleStatistics.Player> values){players=List.copyOf(values);}
    private String title(String id){return kind==3?players.stream().filter(p->p.id().toString().equals(id)).map(p->p.name()).findFirst().orElse(id):kind==2?owner.entityName(id):owner.cardName(id);}
    StatisticsPicker(int kind,TabletopScreen owner){super("statistics_pick_"+kind);this.kind=kind;this.owner=owner;width=510;height=350;search=search(kind==3?"stats.search.players":kind==2?"search.mobs":"search.cards");search.setResponder(v->row=0);}
    @Override boolean persistent(){return false;}
    @Override Component headerTitle(){return text("stats.pick."+kind);}
    @Override Component headerBadge(){return text("workspace.result_count",choices().size());}
    void choose(Consumer<String> selected){this.selected=selected;row=0;search.setValue("");owner.showWindow(id);search.setFocused(true);}
    private List<String> choices(){var q=search.getValue().trim().toLowerCase(Locale.ROOT);
        return (kind==3?players.stream().map(p->p.id().toString()):kind==2?owner.mobTypes().stream().map(m->m.id()):owner.definitionIds().stream().filter(id->kind!=0||owner.display(id).stats().type()==CardDefinition.Type.HERO))
            .filter(id->title(id).toLowerCase(Locale.ROOT).contains(q)).sorted(Comparator.comparing(this::title,String.CASE_INSENSITIVE_ORDER)).toList();}
    private int columns(){return kind>=2?1:Math.max(1,(width-20)/78);}
    private int stride(){return kind>=2?38:101;}
    private int rows(){return Math.max(1,(height-69)/stride());}
    @Override void content(GuiGraphics g,int mx,int my){
        renderSearch(g,mx,my,kind==3?116:66);WorkspaceSkin.button(g,font,x+width-(kind==3?116:66),y+30,kind==3?106:56,22,text(kind==3?"stats.players.all":"stats.any"),at(mx,my,x+width-(kind==3?116:66),y+30,kind==3?106:56,22),false);
        var ids=choices();int first=row*columns(),end=Math.min(ids.size(),first+rows()*columns());
        for(int i=first;i<end;i++){
            int cx=x+10+(i-first)%columns()*78,cy=y+61+(i-first)/columns()*stride();String id=ids.get(i);boolean over=at(mx,my,cx,cy,kind>=2?width-20:72,stride()-4);
            WorkspaceSkin.box(g,cx,cy,kind>=2?width-20:72,stride()-4,over?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,over?WorkspaceSkin.ACCENT:WorkspaceSkin.EDGE);
            if(kind>=2){if(kind==2)portraits.render(g,id,cx+3,cy+2,30,32,0,0);else WorkspaceSkin.icon(g,WorkspaceSkin.Icon.MOB,cx+13,cy+12,WorkspaceSkin.ACCENT);g.drawString(font,WorkspaceSkin.fit(font,title(id),width-65),cx+39,cy+12,WorkspaceSkin.INK,false);}
            else{var d=owner.display(id);BattleCardRenderer.print(g,font,d.face(),d.stats(),cx+36,cy+37,48,67,0,0,true,false);g.drawString(font,WorkspaceSkin.fit(font,owner.cardName(id),66),cx+3,cy+78,WorkspaceSkin.INK,false);}
        }
        if(ids.isEmpty())g.drawCenteredString(font,text("stats.empty"),x+width/2,y+85,WorkspaceSkin.MUTED);
    }
    @Override void click(double mx,double my,int button){
        if(button==0&&searchClick(mx,my,button))return;
        if(button==0&&at(mx,my,x+width-66,y+30,56,22)){commit("");return;}
        if(mx<x+10||mx>=x+width-10||my<y+61)return;
        int col=kind>=2?0:(int)(mx-x-10)/78,r=(int)(my-y-61)/stride();if(col<0||col>=columns()||r<0||r>=rows())return;
        int index=(row+r)*columns()+col;var ids=choices();if(index>=ids.size())return;
        if(button==0)commit(ids.get(index));else if(button==1&&kind<2)owner.inspectDefinition(ids.get(index));
    }
    private void commit(String id){if(selected==null)return;var callback=selected;selected=null;owner.hideWindow(this.id);callback.accept(id);}
    @Override void scroll(double mx,double my,double amount){row=Math.clamp(row-(int)Math.signum(amount),0,Math.max(0,(choices().size()+columns()-1)/columns()-rows()));}
}
