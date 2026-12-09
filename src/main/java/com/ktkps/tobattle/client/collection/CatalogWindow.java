package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.network.CollectionProtocol;
import com.ktkps.tobattle.client.ClientCardTexts;
import com.ktkps.tobattle.client.render.BattleCardRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Virtual card gallery. A drag creates a command only when explicitly dropped on the workspace. */
final class CatalogWindow extends WorkspaceWindow {
    private final ClientCollection model;
    private final TabletopScreen owner;
    private final boolean decks;
    private int row,filter,type,rarity,cost,sort,source;
    private String pressed;
    private double pressX,pressY;
    private int dropdown=-1;
    private final WorkspaceSelect select=new WorkspaceSelect(font);
    private boolean filtersOpen;
    private String hovered;
    CatalogWindow(ClientCollection model,TabletopScreen owner,boolean decks){super(decks?"decks":"catalog");this.model=model;this.owner=owner;this.decks=decks;search=search("search.cards");search.setResponder(v->row=0);width=480;height=340;}
    private List<String> sources(){return model.update().definitions().keySet().stream().map(id->id.split(":")[0]).distinct().sorted().toList();}
    private List<String> matching(){
        String q=search.getValue().toLowerCase(Locale.ROOT);
        if(decks)return model.update().decks().keySet().stream().filter(id->id.contains(q)).sorted().toList();
        var types=com.ktkps.tobattle.core.CardDefinition.Type.values();
        var values=model.update().definitions();var namespaces=sources();
        Comparator<String> comparator=switch(sort){case 1->Comparator.comparingInt(id->values.get(id).face().cost());case 2->Comparator.comparing(id->values.get(id).stats().type().name());default->Comparator.comparing(id->ClientCardTexts.name(values.get(id).face()));};
        return values.keySet().stream().filter(id->{var d=values.get(id);return (filter==0||d.collectible()==(filter==1))
            &&(source==0||source<=namespaces.size()&&id.startsWith(namespaces.get(source-1)+":"))&&(type==0||d.stats().type()==types[type-1])&&(rarity==0||d.face().art().frame().equals(List.of("common","rare","mythic","legendary").get(rarity-1)))
            &&(cost==0||Math.min(7,d.face().cost())==cost-1)
            &&(id.toLowerCase(Locale.ROOT).contains(q)||ClientCardTexts.name(d.face()).toLowerCase(Locale.ROOT).contains(q)||ClientCardTexts.description(d.face()).toLowerCase(Locale.ROOT).contains(q));}).sorted(comparator).toList();
    }
    @Override Component headerBadge(){return text("workspace.result_count",matching().size());}
    private static final int cell=64;
    private int columns(){return decks?1:Math.max(1,(width-24)/(cell+16));}
    private int gridLeft(){return decks?x+10:x+(width-(columns()*cell+(columns()-1)*16))/2;}
    private int stride(){return decks?50:cell*200/144+34;}
    private int firstY(){return y+(decks?64:filtersOpen?132:84);}
    private int visibleRows(){return Math.max(1,(Math.min(y+height-7,viewportHeight)-firstY())/stride());}
    private int maxRow(List<String> ids){return Math.max(0,(ids.size()+columns()-1)/columns()-visibleRows());}
    private List<WorkspaceSelect.Option> options(int which){
        var result=new ArrayList<WorkspaceSelect.Option>();int count=switch(which){case 0->3;case 1->com.ktkps.tobattle.core.CardDefinition.Type.values().length+1;case 2->5;case 3->9;case 4->3;default->sources().size()+1;};
        for(int i=0;i<count;i++){Component title=switch(which){case 0->text("filter.collectible."+i);case 1->text("filter.type."+i);case 2->text("filter.rarity."+i);case 3->text("filter.cost."+i);case 4->text("sort."+i);default->i==0?text("filter.source.all"):Component.literal(sources().get(i-1));};result.add(new WorkspaceSelect.Option(i,title));}return result;
    }
    private int value(int which){return switch(which){case 0->filter;case 1->type;case 2->rarity;case 3->cost;case 4->sort;default->source;};}
    private void choose(int which,int value){switch(which){case 0->filter=value;case 1->type=value;case 2->rarity=value;case 3->cost=value;case 4->sort=value;default->source=value;}row=0;}
    private int filterX(int which){return !filtersOpen&&which==4?x+110:x+10+(which%3)*(width-20)/3;}
    private int filterY(int which){return !filtersOpen&&which==4?y+58:y+84+(which/3)*22;}
    private int filterAt(double mx,double my){if(decks)return -1;if(!filtersOpen)return at(mx,my,filterX(4),filterY(4),Math.max(70,width-124),20)?4:-1;for(int i=0;i<6;i++)if(at(mx,my,filterX(i),filterY(i),(width-26)/3,20))return i;return -1;}
    @Override boolean closeOverlay(){if(!select.open())return false;select.close();return true;}
    @Override boolean overlayContains(double mx,double my){return select.contains(mx,my);}
    @Override boolean dismissOverlay(double mx,double my){if(select.open()&&!contains(mx,my)&&!select.contains(mx,my)){select.close();return true;}return false;}
    @Override void blur(){super.blur();select.close();}
    @Override void overlay(GuiGraphics g,int mx,int my){
        if(select.open()){select.render(g,mx,my);return;}
        if(hovered!=null&&pressed==null){var d=model.update().definitions().get(hovered);if(d!=null)WorkspaceSkin.tooltip(g,font,d.collectible()?Component.literal(ClientCardTexts.name(d.face())):Component.literal(ClientCardTexts.name(d.face())).append(" · ").append(text("non_collectible")),mx,my,viewportWidth,viewportHeight);}
    }
    @Override void content(GuiGraphics g,int mx,int my){
        source=Math.min(source,sources().size());renderSearch(g,mx,my,30);
        WorkspaceSkin.box(g,x+width-34,y+30,24,22,WorkspaceSkin.SURFACE,WorkspaceSkin.BORDER);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.RESET,x+width-26,y+37,WorkspaceSkin.MUTED);
        if(!decks){
            int active=(filter>0?1:0)+(type>0?1:0)+(rarity>0?1:0)+(cost>0?1:0)+(source>0?1:0);
            WorkspaceSkin.button(g,font,x+10,y+58,94,20,text("workspace.filters",active),filtersOpen||at(mx,my,x+10,y+58,94,20),false);
            WorkspaceSkin.icon(g,WorkspaceSkin.Icon.DOWN,x+91,y+64,filtersOpen?WorkspaceSkin.ACCENT:WorkspaceSkin.MUTED);
            if(filtersOpen)for(int i=0;i<6;i++)drawFilter(g,i,filterX(i),filterY(i),(width-26)/3,mx,my);
            else drawFilter(g,4,filterX(4),filterY(4),Math.max(70,width-180),mx,my);
        }
        g.fill(x+8,firstY()-5,x+width-8,firstY()-4,WorkspaceSkin.EDGE);
        var ids=matching();row=Math.clamp(row,0,maxRow(ids));int first=row*columns(),limit=first+(visibleRows()+2)*columns();hovered=null;String under=select.open()?null:cardAt(mx,my);
        for(int i=first;i<Math.min(ids.size(),limit);i++){
            int cx=gridLeft()+(i-first)%columns()*(cell+16),cy=firstY()+(i-first)/columns()*stride();String id=ids.get(i);
            if(cx+cell<0||cx>viewportWidth||cy+stride()<WorkspaceSkin.BAR||cy>viewportHeight)continue;
            boolean over=Objects.equals(id,under);
            if(decks){
                WorkspaceSkin.box(g,cx,cy,width-20,44,over?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,over?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);
                WorkspaceSkin.icon(g,WorkspaceSkin.Icon.DECK,cx+12,cy+15,WorkspaceSkin.ACCENT);
                g.drawString(font,WorkspaceSkin.fit(font,id,width-78),cx+34,cy+9,WorkspaceSkin.INK,false);g.drawString(font,text("cards.count",model.update().decks().get(id)),cx+34,cy+25,WorkspaceSkin.MUTED,false);
                WorkspaceSkin.icon(g,WorkspaceSkin.Icon.RIGHT,x+width-26,cy+16,WorkspaceSkin.FAINT);
            }else{
                var d=model.update().definitions().get(id);int artHeight=cell*200/144;
                WorkspaceSkin.box(g,cx-5,cy-3,cell+10,artHeight+29,over?WorkspaceSkin.SURFACE:WorkspaceSkin.PANEL,over?WorkspaceSkin.ACCENT:0xFF343D2E);
                BattleCardRenderer.print(g,font,d.face(),d.stats(),cx+cell*.5f,cy+artHeight*.5f-(over?2:0),cell,artHeight,0,0,true,false);
                g.drawString(font,WorkspaceSkin.fit(font,ClientCardTexts.name(d.face()),cell),cx,cy+artHeight+5,WorkspaceSkin.INK,false);
                if(!d.collectible())g.drawString(font,WorkspaceSkin.fit(font,label("workspace.unobtainable"),cell),cx,cy+artHeight+17,WorkspaceSkin.ACCENT,false);
                else g.drawString(font,WorkspaceSkin.fit(font,ClientCardTexts.type(d.face(),d.stats().type()),cell),cx,cy+artHeight+17,WorkspaceSkin.FAINT,false);
                if(over)hovered=id;
            }
        }
        if(ids.isEmpty()){WorkspaceSkin.icon(g,WorkspaceSkin.Icon.SEARCH,x+width/2-4,firstY()+16,WorkspaceSkin.FAINT);g.drawCenteredString(font,text("empty.search"),x+width/2,firstY()+36,WorkspaceSkin.MUTED);}
    }
    private void drawFilter(GuiGraphics g,int i,int bx,int by,int bw,int mx,int my){
        var selected=options(i).get(value(i));WorkspaceSkin.box(g,bx,by,bw,20,select.open()&&dropdown==i||at(mx,my,bx,by,bw,20)?WorkspaceSkin.RAISED:WorkspaceSkin.PANEL,select.open()&&dropdown==i?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);
        g.drawString(font,WorkspaceSkin.fit(font,selected.title().getString(),bw-23),bx+6,by+6,WorkspaceSkin.MUTED,false);WorkspaceSkin.icon(g,WorkspaceSkin.Icon.DOWN,bx+bw-15,by+6,WorkspaceSkin.FAINT);
    }
    private String cardAt(double mx,double my){
        if(mx<gridLeft()-5||my<firstY()-3||mx>=x+width-6||my>=y+height-5)return null;
        int col=decks?0:(int)(mx-gridLeft()+5)/(cell+16),localRow=(int)(my-firstY()+3)/stride();if(col>=columns()||!decks&&(mx-gridLeft()+5)%(cell+16)>=cell+10)return null;
        var ids=matching();int i=(row+localRow)*columns()+col;return i<ids.size()?ids.get(i):null;
    }
    @Override void click(double mx,double my,int button){
        if(button!=0)return;
        if(select.contains(mx,my)){select.click(mx,my);return;}
        if(!decks&&at(mx,my,x+10,y+58,94,20)){filtersOpen=!filtersOpen;select.close();row=0;return;}
        int which=filterAt(mx,my);if(which>=0){if(select.open()&&dropdown==which)select.close();else{dropdown=which;select.show(options(which),value(which),filterX(which),filterY(which)+21,filtersOpen?(width-26)/3:Math.max(70,width-124),viewportWidth,viewportHeight,v->choose(which,v));}blurSearch();return;}
        if(select.open()){select.close();return;}
        if(searchClick(mx,my,button))return;
        if(at(mx,my,x+width-34,y+30,24,22)){filter=type=rarity=cost=sort=source=row=0;search.setValue("");return;}
        pressed=cardAt(mx,my);pressX=mx;pressY=my;
    }
    private void blurSearch(){search.setFocused(false);}
    @Override void cancelPointer(){pressed=null;}
    @Override void move(double mx,double my){if(pressed!=null&&Math.hypot(mx-pressX,my-pressY)>4){if(decks||model.update().definitions().get(pressed).collectible())owner.catalogDrag(pressed,decks,mx,my);}}
    @Override void release(double mx,double my,int button){
        if(pressed==null)return;
        if(owner.catalogDragging())owner.catalogDrop(mx,my);else if(!decks&&Objects.equals(pressed,cardAt(mx,my)))owner.inspectDefinition(pressed);
        pressed=null;
    }
    @Override void scroll(double mx,double my,double amount){if(select.open()){select.scroll(amount);return;}row=Math.clamp(row-(int)Math.signum(amount),0,maxRow(matching()));}
}
