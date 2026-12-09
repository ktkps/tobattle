package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.network.CollectionProtocol;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Searchable species list and responsive preview; each row describes the collection's actual readiness. */
final class MobSelectionWindow extends WorkspaceWindow {
    private final ClientCollection model;
    private final MobPortraits portraits=new MobPortraits();
    private int filter,row;
    private String selected="";
    MobSelectionWindow(ClientCollection model){super("mobs");this.model=model;width=480;height=340;search=search("search.mobs");search.setResponder(v->row=0);}
    private List<CollectionProtocol.MobType> matching(){String q=search.getValue().toLowerCase(Locale.ROOT);return model.update().mobs().stream().filter(m->(filter==0||filter==1&&m.configured()||filter==2&&!m.configured()||filter==3&&m.invalid()>0)&&(m.id().contains(q)||Component.translatable(m.translationKey()).getString().toLowerCase(Locale.ROOT).contains(q))).sorted(Comparator.comparing(m->Component.translatable(m.translationKey()).getString())).toList();}
    private boolean dual(){return width>=380;}
    private int listWidth(){return dual()?(width-30)*54/100:width-20;}
    private int rowHeight(){return height<260?32:38;}
    private int visibleRows(){return Math.max(1,(Math.min(y+height-(dual()?12:42),viewportHeight)-y-84)/rowHeight());}
    private int right(){return x+20+listWidth();}
    private int detailWidth(){return width-listWidth()-30;}
    @Override Component headerBadge(){return text("workspace.result_count",matching().size());}
    @Override void content(GuiGraphics g,int mx,int my){
        renderSearch(g,mx,my,0);int tabWidth=(width-20)/4;
        for(int i=0;i<4;i++)WorkspaceSkin.tab(g,font,x+10+i*tabWidth,y+58,tabWidth,text("workspace.mobs.tab."+i),filter==i,at(mx,my,x+10+i*tabWidth,y+58,tabWidth,21));
        var mobs=matching();row=Math.clamp(row,0,Math.max(0,mobs.size()-visibleRows()));
        if(mobs.stream().noneMatch(m->m.id().equals(selected)))selected=mobs.stream().filter(m->m.id().equals(model.update().entityType())).findFirst().map(CollectionProtocol.MobType::id).orElse(mobs.isEmpty()?"":mobs.getFirst().id());
        int step=rowHeight();
        for(int i=row;i<Math.min(mobs.size(),row+visibleRows());i++){
            var m=mobs.get(i);int cy=y+86+(i-row)*step;boolean over=at(mx,my,x+10,cy,listWidth(),step-3),chosen=m.id().equals(selected);
            WorkspaceSkin.box(g,x+10,cy,listWidth(),step-3,chosen?WorkspaceSkin.SURFACE:over?0xFF2B3327:WorkspaceSkin.PANEL,chosen?WorkspaceSkin.BORDER:WorkspaceSkin.PANEL);
            if(chosen)g.fill(x+11,cy+5,x+13,cy+step-8,WorkspaceSkin.ACCENT);
            portraits.render(g,m.id(),x+15,cy+1,28,step-5,mx,my);
            g.drawString(font,WorkspaceSkin.fit(font,Component.translatable(m.translationKey()).getString(),listWidth()-62),x+48,cy+5,WorkspaceSkin.INK,false);
            g.drawString(font,text("mobs.decks",m.decks()),x+48,cy+step-15,WorkspaceSkin.MUTED,false);
            if(m.invalid()>0)g.drawString(font,"!",x+listWidth()+2,cy+step/2-5,WorkspaceSkin.ACCENT,false);
            else if(m.decks()>0)WorkspaceSkin.icon(g,WorkspaceSkin.Icon.CHECK,x+listWidth()-2,cy+step/2-5,WorkspaceSkin.GOOD);
        }
        var mob=model.update().mobs().stream().filter(m->m.id().equals(selected)).findFirst().orElse(null);
        if(dual()){
            int dx=right(),dw=detailWidth();g.fill(dx-6,y+86,dx-5,y+height-10,WorkspaceSkin.BORDER);
            if(mob!=null){
                int previewHeight=Math.max(30,height-180);WorkspaceSkin.box(g,dx,y+86,dw,previewHeight,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
                g.fill(dx+dw/4,y+86+previewHeight-8,dx+dw*3/4,y+86+previewHeight-7,WorkspaceSkin.SURFACE);
                portraits.render(g,selected,dx+5,y+89,dw-10,Math.max(22,previewHeight-6),mx,my);
                g.drawString(font,WorkspaceSkin.fit(font,Component.translatable(mob.translationKey()).getString(),dw),dx,y+height-80,WorkspaceSkin.INK,false);
                g.drawString(font,WorkspaceSkin.fit(font,selected.split(":")[0],dw),dx,y+height-65,WorkspaceSkin.FAINT,false);
                g.drawString(font,text(mob.invalid()>0?"mobs.invalid":"workspace.mobs.ready",mob.invalid()>0?mob.invalid():mob.decks()),dx,y+height-50,mob.invalid()>0?WorkspaceSkin.ACCENT:WorkspaceSkin.GOOD,false);
            }
        }
        int bx=dual()?right():x+10,bw=dual()?detailWidth():width-20;
        WorkspaceSkin.button(g,font,bx,y+height-30,bw,22,text("mobs.select"),at(mx,my,bx,y+height-30,bw,22),mob!=null&&!model.busy());
        if(mobs.isEmpty()){WorkspaceSkin.icon(g,WorkspaceSkin.Icon.SEARCH,x+10+listWidth()/2-4,y+103,WorkspaceSkin.FAINT);g.drawCenteredString(font,text("empty.search"),x+10+listWidth()/2,y+123,WorkspaceSkin.MUTED);}
    }
    @Override void click(double mx,double my,int button){
        if(searchClick(mx,my,button)||button!=0)return;
        if(at(mx,my,x+10,y+58,width-20,21)){filter=Math.clamp((int)(mx-x-10)/Math.max(1,(width-20)/4),0,3);row=0;return;}
        if(at(mx,my,x+10,y+86,listWidth(),visibleRows()*rowHeight())){int i=row+(int)(my-y-86)/rowHeight();var mobs=matching();if(i<mobs.size())selected=mobs.get(i).id();return;}
        int bx=dual()?right():x+10,bw=dual()?detailWidth():width-20;
        if(!selected.isEmpty()&&at(mx,my,bx,y+height-30,bw,22)&&!model.busy())model.send(CollectionProtocol.Action.SELECT_MOB,null,null,null,null,selected,0);
    }
    @Override void scroll(double mx,double my,double amount){row=Math.clamp(row-(int)Math.signum(amount)*2,0,Math.max(0,matching().size()-visibleRows()));}
}
