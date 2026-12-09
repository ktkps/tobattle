package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CollectionProtocol;
import com.ktkps.tobattle.client.cards.CardFanScene;
import com.ktkps.tobattle.client.inspection.WorldCardInspector;
import com.ktkps.tobattle.client.render.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import java.util.*;
import static com.ktkps.tobattle.client.collection.WorkspaceWindow.*;

/** Free table, local inspection and desktop input routing over one confirmed collection. */
public final class TabletopScreen extends Screen {
    private final ClientCollection model;
    private final TabletopInteraction input;
    private final WorkspaceWindows windows;
    private final WorkspaceScale ui;
    private final WorkspaceZoom zoom=new WorkspaceZoom();
    private int guiWidth,guiHeight;
    private final WorkspaceBackdrop backdrop=new WorkspaceBackdrop();
    private CardFanScene fan;
    private UUID fanPile,fanPressed;
    private WorldCardInspector inspected;
    private boolean fanClosing;
    private long fanStarted,fanClosed,frame;
    private Object fanPublication;
    private String catalogDrag;
    private boolean draggingDeck;
    private double dragX,dragY;
    private WorkspaceMenu menu;
    private WorkspaceToolbar toolbar;
    private UUID contextPile,contextCopy;
    private EditBox name;
    private UUID renaming;
    private String feedback="";
    private Object noticePublication;
    private String notice="",seenFeedback="";
    private long noticeAt;
    public TabletopScreen(ClientCollection model){
        super(text("title"));this.model=model;input=new TabletopInteraction(model);
        var statistics=new StatisticsWindow(this);
        windows=new WorkspaceWindows(new CatalogWindow(model,this,false),new CatalogWindow(model,this,true),new MobSelectionWindow(model),statistics,statistics.picker(0),statistics.picker(1),statistics.picker(2),statistics.picker(3),statistics.cardWindow(),statistics.matchupWindow());
        ui=new WorkspaceScale(windows.scale());
        if(model.update().entityType().isEmpty())windows.show("mobs");else windows.hide("mobs");
    }
    public void sessionChanged(){input.cancel();input.hidePile(null);fan=null;fanPile=null;inspected=null;clearMenu();catalogDrag=null;renaming=null;if(model.update().entityType().isEmpty())windows.show("mobs");else windows.hide("mobs");}
    void showWindow(String id){windows.show(id);}
    void hideWindow(String id){windows.hide(id);}
    List<String> definitionIds(){return model.update().definitions().keySet().stream().sorted().toList();}
    List<CollectionProtocol.MobType> mobTypes(){return model.update().mobs();}
    public String cardName(String id){var d=display(id);return d==null?id:com.ktkps.tobattle.client.ClientCardTexts.name(d.face());}
    public String entityName(String id){if(id.equals("player"))return label("stats.owner.1");var mob=model.update().mobs().stream().filter(m->m.id().equals(id)).findFirst().orElse(null);return mob==null?id:Component.translatable(mob.translationKey()).getString();}
    public void inspectComposition(String hero,Map<String,Integer> deck){
        var prints=new ArrayList<CardFanScene.Print>();var definitions=new ArrayList<String>();definitions.add(hero);new TreeMap<>(deck).forEach((id,count)->{for(int i=0;i<count;i++)definitions.add(id);});
        for(int i=0;i<definitions.size();i++){var d=display(definitions.get(i));if(d!=null)prints.add(new CardFanScene.Print(UUID.nameUUIDFromBytes((definitions.toString()+"/"+i).getBytes(java.nio.charset.StandardCharsets.UTF_8)),d.face(),d.stats()));}
        if(prints.isEmpty()){feedback="stats.no_data";return;}fan=new CardFanScene(prints,true,System.nanoTime());fanPile=null;input.hidePile(null);fanStarted=System.nanoTime();fanClosing=false;fanPublication=model.update();
    }
    public CollectionProtocol.Display display(String id){return model.update().definitions().get(id);}
    @Override protected void init(){
        guiWidth=width;guiHeight=height;ui.resize(guiWidth,guiHeight);zoom.resize(guiWidth,guiHeight);layoutWorkspace();
        String entered=name==null?"":name.getValue();name=new EditBox(font,width/2-90,height/2-9,180,18,text("rename"));name.setMaxLength(128);name.setBordered(false);name.setTextColor(WorkspaceSkin.INK);if(renaming!=null){name.setValue(entered);name.setFocused(true);}
    }
    private void layoutWorkspace(){
        width=ui.width();height=ui.height();input.resize(width,height);windows.resize(width,height);
        if(menu==null)menu=new WorkspaceMenu(font);else menu.close();if(toolbar==null)toolbar=new WorkspaceToolbar(font);toolbar.resize(width);
    }
    private void scale(float value){
        float before=ui.value();ui.value(value);if(before==ui.value())return;
        if(input.gesturing()&&!input.awaiting())input.cancel();windows.cancelPointer();catalogDrag=null;
        windows.scale(ui.value());layoutWorkspace();
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private CardCollection.Pile pile(UUID id){return input.pile(id);}
    private CardFanScene.Print print(CardCollection.Copy copy){var d=model.update().definitions().get(copy.definition());return new CardFanScene.Print(copy.id(),d.face().withFinish(copy.finish(),copy.foilSeed()),d.stats());}
    private void openFan(UUID id){var p=pile(id);if(p==null||p.cards().isEmpty())return;fanPile=id;input.hidePile(id);fanPublication=model.update();fan=new CardFanScene(p.cards().stream().map(this::print).toList(),true,System.nanoTime());fanStarted=System.nanoTime();fanClosing=false;}
    private void closeFan(){if(fan==null||fanClosing)return;fanClosing=true;fanClosed=System.nanoTime();input.cancel();}
    private void syncFan(){
        if(fan==null||fanPile==null)return;var p=pile(fanPile);if(p==null){fan=null;fanPile=null;input.hidePile(null);return;}
        if(fanPublication!=model.update()){fan.reconcile(p.cards().stream().map(this::print).toList());fanPublication=model.update();}
    }
    private boolean obscured(double x,double y){return menuOpen()||windows.at(x,y)!=null||inspected!=null||renaming!=null;}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(model.update()==null)return;
        long now=System.nanoTime();
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().scale(ui.value(),ui.value(),1);backdrop.render(g,width,height,now);
            try(var entrance=backdrop.content(g,width,height,now)){
                boolean entering=backdrop.entering(now);renderWorkspace(g,entering?-10000:(int)Math.floor(ui.local(mx)),entering?-10000:(int)Math.floor(ui.local(my)),partial);
                try(var nativeUi=GuiRenderScope.pose(g)){g.pose().scale(1/ui.value(),1/ui.value(),1);zoom.render(g,font,ui.value(),com.ktkps.tobattle.client.ClientCardTexts.language(),mx,my);}
            }
            if(inspected!=null)inspected.renderGui(g,width,height,ui.local(mx),ui.local(my),partial,now);
        }
    }
    private void renderWorkspace(GuiGraphics g,int mx,int my,float partial){
        if(model.update()==null)return;
        long now=System.nanoTime();double dt=frame==0?0:Math.min(.1,(now-frame)/1e9);frame=now;
        model.tick(dt);windows.move(mx,my);boolean blocked=obscured(mx,my);if(input.gesturing())input.tick(now,mx,my);else input.tick(now);
        syncFan();
        try(var pass=CardRenderPass.begin(g)){
            for(var p:input.piles()){
                if(fan!=null&&p.id().equals(fanPile))continue;var cards=input.visible(p);if(cards.isEmpty())continue;
                var pose=model.body(cards.getLast()).pose();var prints=cards.stream().map(c->{var d=print(c);return new CollectionPileRenderer.Card(d.face(),d.stats());}).toList();
                CollectionPileRenderer.render(g,font,prints,p.name().isBlank()?label("deck"):p.name(),Objects.equals(p.id(),model.update().collection().active()),(float)input.x(pose),(float)input.y(pose),(float)pose.angle(),1f,50,!blocked&&!input.dragging()&&(fan==null||fan.cardAt(mx,my)==null)&&input.hit(mx,my)==p);
                var result=model.update().eligibility().get(p.id());if(cards.size()>1&&result!=null&&!result.valid())g.drawString(font,"!",(int)input.x(pose)+27,(int)input.y(pose)-43,0xFFE3B571,false);
            }
            if(fan!=null)renderFan(g,mx,my,now,blocked);
            if(input.dragging()&&!input.held().isEmpty()){
                var held=input.held();var pose=model.body(held.getLast()).pose();var source=pile(input.selected());
                var prints=held.stream().map(c->{var d=print(c);return new CollectionPileRenderer.Card(d.face(),d.stats());}).toList();
                CollectionPileRenderer.render(g,font,prints,source==null||source.name().isBlank()?label("deck"):source.name(),source!=null&&source.id().equals(model.update().collection().active()),(float)input.x(pose),(float)input.y(pose),(float)pose.angle(),1f,2400,false);
            }
            renderBar(g,mx,my);windows.render(g,menuOpen()||renaming!=null||inspected!=null?-10000:mx,menuOpen()||renaming!=null||inspected!=null?-10000:my);renderMenu(g,mx,my);renderNotice(g,now);
            if(catalogDrag!=null){var d=model.update().definitions().get(catalogDrag);if(d!=null)BattleCardRenderer.print(g,font,d.face(),d.stats(),(float)dragX,(float)dragY,72,100,0,8000,true,false);else g.drawString(font,text("drag.deck"),(int)dragX,(int)dragY,0xFFFFFFFF,false);}
            if(renaming!=null)renderRename(g,mx,my,partial);
        }
    }
    private int renameWidth(){return Math.min(300,width-24);}
    private int renameX(){return (width-renameWidth())/2;}
    private int renameY(){return (height-108)/2;}
    private void cancelRename(){renaming=null;name.setFocused(false);}
    private void renderRename(GuiGraphics g,int mx,int my,float partial){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,8500);g.fill(0,0,width,height,0xA0000000);int x=renameX(),y=renameY(),w=renameWidth();
            WorkspaceSkin.shadow(g,x,y,w,108);WorkspaceSkin.box(g,x,y,w,108,WorkspaceSkin.PANEL,WorkspaceSkin.BORDER);
            WorkspaceSkin.icon(g,WorkspaceSkin.Icon.RENAME,x+13,y+13,WorkspaceSkin.ACCENT);g.drawString(font,text("rename"),x+31,y+13,WorkspaceSkin.INK,false);
            g.drawString(font,text("workspace.rename_help"),x+13,y+29,WorkspaceSkin.MUTED,false);
            WorkspaceSkin.box(g,x+12,y+44,w-24,24,WorkspaceSkin.BACK,name.isFocused()?WorkspaceSkin.ACCENT:WorkspaceSkin.BORDER);
            name.setX(x+20);name.setY(y+52);name.setWidth(w-40);name.render(g,mx,my,partial);
            WorkspaceSkin.button(g,font,x+12,y+78,82,20,text("workspace.cancel"),at(mx,my,x+12,y+78,82,20),false);
            WorkspaceSkin.button(g,font,x+w-106,y+78,94,20,text("workspace.save"),at(mx,my,x+w-106,y+78,94,20),true);
        }
    }
    private void renderNotice(GuiGraphics g,long now){
        if(noticePublication!=model.update()){noticePublication=model.update();if(!model.update().message().isEmpty()){notice=model.update().message();noticeAt=now;}}
        if(!feedback.equals(seenFeedback)){seenFeedback=feedback;if(!feedback.isEmpty()){notice=feedback;noticeAt=now;}}
        if(notice.isEmpty()||now-noticeAt>4_000_000_000L)return;
        var message=notice.startsWith("admin.tobattle.")?Component.translatable(notice):text(notice);var lines=font.split(message,Math.max(70,Math.min(300,width-24)));int w=lines.stream().mapToInt(font::width).max().orElse(0)+20,h=lines.size()*11+12;
        try(var pose=GuiRenderScope.pose(g)){g.pose().translate(0,0,7800);WorkspaceSkin.box(g,(width-w)/2,WorkspaceSkin.BAR+8,w,h,WorkspaceSkin.PANEL,WorkspaceSkin.ACCENT);for(int i=0;i<lines.size();i++)g.drawString(font,lines.get(i),(width-w)/2+10,WorkspaceSkin.BAR+14+i*11,WorkspaceSkin.INK,false);}
    }
    private void renderFan(GuiGraphics g,int mx,int my,long now,boolean blocked){
        fan.interactive(!blocked&&!fanClosing&&!input.dragging());fan.update(width,height,blocked?-10000:mx,blocked?-10000:my,now);fan.resolveDepths(1f/height);fan.takeEvents();
        float t=fanClosing?1-Math.clamp((now-fanClosed)/220_000_000f,0,1):Math.clamp((now-fanStarted)/260_000_000f,0,1);t=t*t*(3-2*t);
        var p=pile(fanPile);float sx=p==null?width*.5f:(float)input.x(p.pose()),sy=p==null?height*.5f:(float)input.y(p.pose());
        g.fill(0,WorkspaceSkin.BAR,width,height,0x44000000);
        Set<UUID> held=input.held().stream().map(CardCollection.Copy::id).collect(java.util.stream.Collectors.toSet());
        int layer=0;for(var c:fan.drawable())if(!held.contains(c.id())&&(inspected==null||!c.id().equals(inspected.copy()))){
            var pose=c.pose();float x=sx+(pose.x()-sx)*t,y=sy+(pose.y()-sy)*t,w=72+(pose.width()-72)*t;
            try(var scope=GuiRenderScope.pose(g)){g.pose().translate(x,y,800+layer++*5);g.pose().mulPose(new Quaternionf().rotateZ((float)Math.toRadians(pose.angle()*t)).rotateX((float)Math.toRadians(pose.tiltX()*t)).rotateY((float)Math.toRadians(pose.tiltY()*t)));BattleCardRenderer.print(g,font,c.face(),c.stats(),0,0,w,w*200/144,0,0,true,false);}
        }
        if(fanClosing&&t<=0){fan=null;fanPile=null;input.hidePile(null);}
    }
    private List<WorkspaceMenu.Item> groups(int group){
        var selected=pile(target());boolean valid=selected!=null&&!model.busy();
        if(group==0)return List.of(
            WorkspaceMenu.Item.action("window.catalog",WorkspaceSkin.Icon.CARDS,()->windows.show("catalog"),true).detail("workspace.catalog_detail"),
            WorkspaceMenu.Item.action("window.decks",WorkspaceSkin.Icon.DECK,()->windows.show("decks"),true).detail("workspace.templates_detail"));
        if(group==1){
            boolean active=selected!=null&&selected.id().equals(model.update().collection().active());
            var eligibility=selected==null?null:model.update().eligibility().get(selected.id());
            return List.of(
                WorkspaceMenu.Item.action("workspace.inspect",WorkspaceSkin.Icon.SEARCH,()->{if(contextCopy!=null)inspectCopy(contextCopy);else openFan(target());},valid),
                WorkspaceMenu.Item.action("rename",WorkspaceSkin.Icon.RENAME,this::rename,valid&&selected.cards().size()>1),
                WorkspaceMenu.Item.separator(),
                WorkspaceMenu.Item.action("duplicate",WorkspaceSkin.Icon.COPY,()->action(CollectionProtocol.Action.DUPLICATE),valid),
                WorkspaceMenu.Item.action("finish",WorkspaceSkin.Icon.CARDS,()->action(CollectionProtocol.Action.SET_FINISH),valid&&contextCopy!=null),
                WorkspaceMenu.Item.action(active?"workspace.deactivate":"workspace.activate",WorkspaceSkin.Icon.CHECK,()->action(CollectionProtocol.Action.ACTIVATE),valid&&(active||eligibility!=null&&eligibility.valid())),
                WorkspaceMenu.Item.action("export",WorkspaceSkin.Icon.EXPORT,()->action(CollectionProtocol.Action.EXPORT),valid&&minecraft.player.getInventory().getFreeSlot()!=-1),
                WorkspaceMenu.Item.separator(),
                WorkspaceMenu.Item.action("delete",WorkspaceSkin.Icon.DELETE,()->action(CollectionProtocol.Action.DELETE),valid).destructive());
        }
        return List.of();
    }
    private void renderBar(GuiGraphics g,int mx,int my){try(var scope=GuiRenderScope.pose(g)){
        g.pose().translate(0,0,2000);var mob=model.update().mobs().stream().filter(m->m.id().equals(model.update().entityType())).findFirst().orElse(null);
        toolbar.render(g,width,height,renaming!=null||inspected!=null?-10000:mx,renaming!=null||inspected!=null?-10000:my,mob);
    }}
    private boolean menuOpen(){return menu!=null&&menu.open();}
    private void openMenu(List<WorkspaceMenu.Item> items,int x,int y){menu.show(items,x,y,width,height);}
    private void clearMenu(){if(menu!=null)menu.close();}
    private void renderMenu(GuiGraphics g,int mx,int my){if(!menuOpen())return;try(var pose=GuiRenderScope.pose(g)){g.pose().translate(0,0,7500);menu.render(g,mx,my);}}
    private UUID target(){return contextPile!=null?contextPile:fanPile!=null?fanPile:input.selected();}
    private void action(CollectionProtocol.Action action){UUID id=target();if(action!=CollectionProtocol.Action.ARRANGE&&(id==null||pile(id)==null)){feedback="choose_deck";return;}UUID copy=contextCopy;if(action==CollectionProtocol.Action.SET_FINISH&&copy==null){feedback="choose_card";return;}if(action==CollectionProtocol.Action.ACTIVATE&&Objects.equals(id,model.update().collection().active()))id=null;model.send(action,id,null,copy,null,"",0);}
    private void rename(){UUID id=target();var p=pile(id);if(p==null){feedback="choose_deck";return;}renaming=id;name.setValue(p.name());name.setFocused(true);}
    private void commitName(){if(renaming!=null)model.send(CollectionProtocol.Action.RENAME,renaming,null,null,null,name.getValue().trim(),0);renaming=null;name.setFocused(false);}
    void catalogDrag(String id,boolean deck,double x,double y){catalogDrag=id;draggingDeck=deck;dragX=x;dragY=y;}
    boolean catalogDragging(){return catalogDrag!=null;}
    private boolean fanTarget(double x,double y){return fan!=null&&fanPile!=null&&!fanClosing&&fan.containsSurface(x,y);}
    void catalogDrop(double x,double y){if(catalogDrag==null)return;if(windows.at(x,y)==null&&y>=WorkspaceSkin.BAR&&!model.update().entityType().isEmpty()){
        UUID destination=fanTarget(x,y)?fanPile:Optional.ofNullable(input.hit(x,y)).map(CardCollection.Pile::id).orElse(null);
        model.send(draggingDeck?CollectionProtocol.Action.CREATE_DECK:CollectionProtocol.Action.CREATE,null,destination,null,input.bound(input.point(x,y)),catalogDrag,fanTarget(x,y)?fan.insertionIndex(x,y,Set.of()):-1);
    }catalogDrag=null;}
    public void inspectDefinition(String id){
        var d=display(id);if(d!=null)inspect(UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)),d.face(),d.stats());
    }
    private void inspectCopy(UUID id){var copy=model.copy(id);if(copy==null)return;var d=print(copy);inspect(id,d.face(),d.stats());}
    private void inspect(UUID id,com.ktkps.tobattle.core.Battle.Face face,com.ktkps.tobattle.core.Battle.Stats stats){
        inspected=new WorldCardInspector(id,face,stats,System.nanoTime());
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(backdrop.entering(System.nanoTime()))return true;
        if(inspected==null&&zoom.contains(x,y))return true;
        return clickWorkspace(ui.local(x),ui.local(y),button);
    }
    private boolean clickWorkspace(double x,double y,int button){
        if(inspected!=null){
            if(button==0&&inspected.contains(width,height,x,y))inspected.grab(System.nanoTime());
            else if(button==0||button==1)inspected=null;
            return true;
        }
        if(renaming!=null){if(button==0&&at(x,y,renameX()+12,renameY()+78,82,20))cancelRename();else if(button==0&&at(x,y,renameX()+renameWidth()-106,renameY()+78,94,20))commitName();else{boolean focus=at(x,y,renameX()+12,renameY()+44,renameWidth()-24,24);name.setFocused(focus);if(focus)name.mouseClicked(x,y,button);}return true;}
        if(y<WorkspaceSkin.BAR&&button==0&&windows.at(x,y)==null){
            clearMenu();var control=toolbar.hit(x,y);
            switch(control){
                case MOB->windows.show("mobs");
                case ADD->{contextPile=contextCopy=null;openMenu(groups(0),toolbar.anchorX(control),WorkspaceSkin.BAR+4);}
                case STATISTICS->windows.show("statistics");
                case ARRANGE->action(CollectionProtocol.Action.ARRANGE);
                default->{}
            }return true;
        }
        if(menuOpen()){menu.click(x,y,button);return true;}
        if(windows.press(x,y,button))return true;if(model.busy())return true;feedback="";
        if(fan!=null){if(fanClosing)return true;var card=fan.cardAt(x,y);if(card==null){if(fanPile!=null&&input.hit(x,y)!=null){var result=input.press(x,y,button,System.nanoTime());if(result==TabletopInteraction.Press.MENU){contextPile=input.selected();var p=pile(contextPile);contextCopy=p.cards().size()==1?p.cards().getFirst().id():null;openMenu(groups(1),(int)x,(int)y);}return true;}closeFan();return true;}if(button==1){contextPile=fanPile;contextCopy=card.id();openMenu(groups(1),(int)x,(int)y);return true;}if(button==0){if(fanPile==null){inspect(card.id(),card.face(),card.stats());return true;}fanPressed=card.id();input.pressCard(fanPile,card.id(),x,y,System.nanoTime());}return true;}
        var result=input.press(x,y,button,System.nanoTime());if(result==TabletopInteraction.Press.MENU){contextPile=input.selected();var p=pile(contextPile);contextCopy=p.cards().size()==1?p.cards().getFirst().id():null;openMenu(groups(1),(int)x,(int)y);}else if(button==1&&result==TabletopInteraction.Press.NONE){contextPile=contextCopy=null;openMenu(groups(0),(int)x,(int)y);}return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        x=ui.local(x);y=ui.local(y);
        if(inspected!=null){if(button==0)inspected.drag(ui.local(dx),ui.local(dy),height,System.nanoTime());return true;}
        if(renaming!=null)return true;if(windows.move(x,y))return true;input.move(x,y,System.nanoTime());return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        x=ui.local(x);y=ui.local(y);
        if(inspected!=null){if(button==0)inspected.release(System.nanoTime());windows.cancelPointer();return true;}
        if(renaming!=null){windows.cancelPointer();return true;}if(windows.release(x,y,button))return true;
        if(input.dragging()&&windows.at(x,y)!=null){input.cancel();fanPressed=null;return true;}
        UUID destination=fanTarget(x,y)?fanPile:null;
        int index=destination==null?-1:fan.insertionIndex(x,y,input.held().stream().map(CardCollection.Copy::id).collect(java.util.stream.Collectors.toSet()));
        var result=input.release(x,y,button,System.nanoTime(),destination,index);
        if(result==TabletopInteraction.Press.OPEN){if(fanPressed!=null)inspectCopy(fanPressed);else{var p=pile(input.selected());if(p!=null){if(p.cards().size()>1)openFan(p.id());else inspectCopy(p.cards().getFirst().id());}}}if(button==0)fanPressed=null;return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double h,double v){
        if(inspected!=null||backdrop.entering(System.nanoTime()))return true;
        if(v!=0&&(hasControlDown()||zoom.contains(x,y))){scale(ui.value()+(v>0?.05f:-.05f));return true;}
        x=ui.local(x);y=ui.local(y);if(renaming!=null||menuOpen())return true;
        if(windows.scroll(x,y,v))return true;if(fan!=null)fan.browse(v>0?-1:1,System.nanoTime());return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==256){if(inspected!=null)inspected=null;else if(renaming!=null)cancelRename();else if(menuOpen())clearMenu();else if(windows.closeOverlay())return true;else if(input.gesturing())input.cancel();else if(windows.closeTop())return true;else if(fan!=null)closeFan();else onClose();return true;}
        if(inspected!=null)return true;if(renaming!=null){if(key==257||key==335)commitName();else name.keyPressed(key,scan,modifiers);return true;}if(windows.key(key,scan,modifiers)||windows.typing())return true;return super.keyPressed(key,scan,modifiers);
    }
    @Override public boolean charTyped(char c,int modifiers){if(renaming!=null)return name.charTyped(c,modifiers);return windows.character(c,modifiers);}
    @Override public void removed(){windows.cancelPointer();windows.scale(ui.value());windows.save();backdrop.close();if(model.update()!=null){if(minecraft.getConnection()!=null)model.close();else model.clear();}super.removed();}
    @Override public void onClose(){input.cancel();model.close();super.onClose();}
    @Override public boolean isPauseScreen(){return false;}
}
