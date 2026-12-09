package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.CardCollection;
import com.ktkps.tobattle.core.BoardGeometry.Pose;
import com.ktkps.tobattle.scene.SceneMotion;
import java.util.*;

/** Table gestures have one confirmed DROP; inspection is local, never a server docking zone. */
public final class TabletopInteraction {
    public enum Press { NONE,TAKEN,OPEN,MENU }
    private final ClientCollection model;
    private final Map<UUID,Long> depth=new HashMap<>();
    private UUID source,copy,selected,request,hiddenPile;
    private List<CardCollection.Pick> picks=List.of();
    private boolean dragging;
    private double pressX,pressY,gripX,gripY;
    private long pressed,previous,order;
    private int width=640,height=360;
    public TabletopInteraction(ClientCollection model){this.model=model;}
    public UUID selected(){return selected;}
    public void hidePile(UUID id){hiddenPile=id;}
    public boolean dragging(){return dragging;}
    public boolean gesturing(){return source!=null;}
    public boolean awaiting(){return request!=null;}
    public void resize(int width,int height){this.width=width;this.height=height;}
    public double x(Pose pose){return width*.5+pose.x()*3.6;}
    public double y(Pose pose){return (height+WorkspaceSkin.BAR)*.5+pose.y()*3.6;}
    public Pose point(double x,double y){return new Pose(Math.clamp((x-width*.5)/(3.6),-500,500),Math.clamp((y-(height+WorkspaceSkin.BAR)*.5)/(3.6),-500,500),0);}
    public SceneMotion.Bounds bounds(){return new SceneMotion.Bounds(Math.clamp((width-20)/(7.2),16,500),Math.clamp((height-WorkspaceSkin.BAR-22)/(7.2),16,500));}
    public Pose bound(Pose pose){return SceneMotion.bound(pose,SceneMotion.Shape.CARD,bounds());}
    public CardCollection.Pile pile(UUID id){return model.update().collection().piles().stream().filter(p->p.id().equals(id)).findFirst().orElse(null);}
    public List<CardCollection.Copy> held(){
        var result=new ArrayList<CardCollection.Copy>();for(var pick:picks){var p=pile(pick.pile());if(p==null)return List.of();result.addAll(pick.copy()==null?p.cards():p.cards().stream().filter(c->c.id().equals(pick.copy())).toList());}return result;
    }
    public List<CardCollection.Copy> visible(CardCollection.Pile pile){var hidden=held().stream().map(CardCollection.Copy::id).collect(java.util.stream.Collectors.toSet());return pile.cards().stream().filter(c->!hidden.contains(c.id())).toList();}
    public List<CardCollection.Pile> piles(){return model.update().collection().piles().stream().sorted(Comparator.comparingLong(p->depth.getOrDefault(p.id(),0L))).toList();}
    public CardCollection.Pile hit(double x,double y){
        var candidates=piles();for(int i=candidates.size()-1;i>=0;i--){var p=candidates.get(i);if(p.id().equals(hiddenPile))continue;var cards=visible(p);if(cards.isEmpty())continue;var pose=model.body(cards.getLast()).pose();double angle=Math.toRadians(pose.angle()),dx=x-x(pose),dy=y-y(pose);
            if(Math.abs(dx*Math.cos(angle)+dy*Math.sin(angle))<=36&&Math.abs(-dx*Math.sin(angle)+dy*Math.cos(angle))<=50)return p;
        }return null;
    }
    public void tick(long now){
        if(request!=null&&request.equals(model.update().request()))reset();else if(source!=null&&pile(source)==null)cancel();
        for(var p:piles())for(var c:p.cards()){var body=model.body(c);body.bounds(bounds());if(!body.captured&&!body.flying)body.place(bound(body.pose()));}
        if(source!=null&&!dragging&&!awaiting()&&now-pressed>=300_000_000L)begin(copy==null,now);
    }
    public void tick(long now,double x,double y){move(x,y,now);tick(now);}
    public Press press(double x,double y,int button,long now){
        if(button==1&&dragging){var target=hit(x,y);if(target!=null&&picks.size()<CardCollection.MAX_GESTURE_PICKS){var next=new ArrayList<CardCollection.Pick>();next.add(new CardCollection.Pick(target.id(),visible(target).getLast().id()));next.addAll(picks);picks=List.copyOf(next);}return Press.TAKEN;}
        if(model.busy()||gesturing())return Press.TAKEN;var pile=hit(x,y);if(pile==null)return Press.NONE;selected=pile.id();if(button==1)return Press.MENU;if(button!=0)return Press.NONE;prepare(pile,null,x,y,now);return Press.TAKEN;
    }
    public void pressCard(UUID pile,UUID card,double x,double y,long now){if(model.busy()||gesturing())return;var p=pile(pile);if(p!=null)prepare(p,card,x,y,now);}
    private void prepare(CardCollection.Pile pile,UUID card,double x,double y,long now){source=selected=pile.id();copy=card;pressX=x;pressY=y;pressed=previous=now;depth.put(source,++order);}
    private void begin(boolean whole,long now){
        var pile=pile(source);if(pile==null)return;if(!whole&&copy==null)copy=pile.cards().getLast().id();
        picks=List.of(new CardCollection.Pick(source,whole?null:copy));if(whole)copy=null;dragging=true;var body=model.body(held().getLast());gripX=copy==null?pressX-x(body.pose()):0;gripY=copy==null?pressY-y(body.pose()):0;body.grab();previous=now;
    }
    public void move(double x,double y,long now){
        if(source==null||awaiting())return;if(!dragging&&Math.hypot(x-pressX,y-pressY)>=4)begin(copy==null,now);
        if(dragging&&!held().isEmpty()){model.body(held().getLast()).drag(point(x-gripX,y-gripY),Math.max(.001,(now-previous)/1e9));previous=now;}
    }
    public Press release(double x,double y,int button,long now){return release(x,y,button,now,null);}
    public Press release(double x,double y,int button,long now,UUID explicitTarget){return release(x,y,button,now,explicitTarget,-1);}
    public Press release(double x,double y,int button,long now,UUID explicitTarget,int index){
        if(button!=0||source==null||awaiting())return Press.NONE;if(!dragging){reset();return Press.OPEN;}move(x,y,now);var held=held();if(held.isEmpty()){cancel();return Press.TAKEN;}
        var original=pile(source);var body=model.body(held.getLast());UUID target=original.cards().stream().allMatch(c->held.stream().anyMatch(h->h.id().equals(c.id())))?source:UUID.randomUUID();var hit=explicitTarget==null?hit(x,y):pile(explicitTarget);Pose pose;
        if(hit!=null){target=hit.id();pose=hit.pose();body.place(pose);}else pose=bound(body.release());request=model.drop(picks,target,explicitTarget==null?-1:index,pose);if(request==null)cancel();return Press.TAKEN;
    }
    public void cancel(){for(var pick:picks){var p=pile(pick.pile());if(p!=null)for(var c:p.cards())model.body(c).place(bound(p.pose()));}reset();}
    private void reset(){source=copy=request=null;picks=List.of();dragging=false;}
}
