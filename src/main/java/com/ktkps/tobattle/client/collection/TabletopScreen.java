package com.ktkps.tobattle.client.collection;

import com.ktkps.tobattle.collection.*;
import com.ktkps.tobattle.network.CollectionProtocol;
import com.ktkps.tobattle.client.render.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Quaternionf;
import java.util.*;

/** Legacy felt, layered piles, ribbon and cascade. Ownership and gestures live outside the screen. */
public final class TabletopScreen extends Screen {
    private record MenuRow(String title, CollectionProtocol.Action action, boolean enabled) {}
    private final ClientCollection model;
    private final TabletopInteraction input;
    private final com.ktkps.tobattle.client.InspectionGesture<UUID> inspection=new com.ktkps.tobattle.client.InspectionGesture<>();
    private final CardInspectionRenderer inspectionRenderer=new CardInspectionRenderer();
    private UUID menuPile, menuCopy, editing;
    private boolean menuOpen, submenuOpen;
    private static final List<MenuRow> CREATE_MENU=List.of(
            new MenuRow("Колоды",CollectionProtocol.Action.CREATE_DECK,true),
            new MenuRow("Карты",CollectionProtocol.Action.CREATE,true));
    private int menuWidth=180;
    private final MobPortraits portraits=new MobPortraits();
    private CollectionProtocol.Action paletteAction;
    private com.ktkps.tobattle.core.BoardGeometry.Pose creationPose;
    private int menuX, menuY, paletteScroll;
    private List<MenuRow> menu = List.of();
    private EditBox title, search;
    private final UUID session;
    private boolean palette;
    private long frame;
    private final StarfieldBackdrop backdrop=new StarfieldBackdrop();
    public StarfieldBackdrop backdrop(){return backdrop;}
    private String feedback = "";
    private UUID expanded;
    private float expansion;
    public TabletopScreen(ClientCollection model) { super(Component.literal("Коллекция")); this.model = model; this.session=model.update().session();input = new TabletopInteraction(model); }
    @Override protected void init() {
        input.resize(width,height);
        title = new EditBox(font,0,0,80,18,Component.literal("Название колоды"));title.setMaxLength(128);title.setVisible(false);addRenderableWidget(title);
        search = new EditBox(font,Math.max(12,width/2-150),42,Math.min(300,width-32),18,Component.literal("Поиск"));search.setMaxLength(128);search.setHint(Component.literal("Имя или ID"));search.setVisible(false);addRenderableWidget(search);
        search.setResponder(value->paletteScroll=0);
    }
    private boolean admin() { return model.update().administrator(); }
    private CardCollection.Pile pile(UUID id) { return input.pile(id); }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial) { /* Painted before contents; never call vanilla blur over the felt. */ }
    private void label(GuiGraphics g,String value,int x,int y,int color) { g.drawString(font,value,x,y,color,false); }
    private void sound(float pitch) { minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN,pitch,.5f)); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        if(model.update()==null)return;
        try(var cardPass=CardRenderPass.begin(g)){
            long now=System.nanoTime();double dt=frame==0?0:Math.min(.1,(now-frame)/1e9);frame=now;
            if(backdrop.entering(now)){mx=-10000;my=-10000;}
            model.tick(dt);
            if(!inspection.active())input.tick(now,mx,my);else input.tick(now);
            var candidate=input.hovered(mx,my);
            inspection.update(!menuOpen&&editing==null&&!palette,this::readableInspection);
            backdrop.render(g,width,height,now);
            if(backdrop.contentOpacity(now)<=0)return;
            try(var entrance=backdrop.content(g,width,height,now)){
            var hovered=input.dragging() || input.awaiting() || menuOpen?null:input.hit(mx,my);
            int layer=50;
            for(var p:input.piles()){
                if(p.id().equals(model.update().collection().inspected()))continue;
                var cards=input.visible(p);if(cards.isEmpty())continue;
                var pose=model.body(cards.getLast()).pose();
                drawPile(g,p,cards,(float)input.x(pose),(float)input.y(pose),(float)pose.angle(),1,layer,p==hovered);layer+=20;
            }
            renderInspector(g,mx,my,dt);
            if(input.dragging() && !input.held().isEmpty()){
                var cards=input.held();var pose=model.body(cards.getLast()).pose();
                drawPile(g,pile(input.selected()),cards,(float)input.x(pose),(float)input.y(pose),(float)pose.angle(),1.03f,800,false);
            }

            if(admin()){
                try(var scope=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,1100);
                int x=width-84;g.fill(x,4,width-4,78,0xB0141C2B);
                portraits.render(g,model.update().entityType(),x+3,6,74,59,mx,my);
                var mob=model.update().mobs().stream().filter(m->m.id().equals(model.update().entityType())).findFirst().orElse(null);
                label(g,font.plainSubstrByWidth(mob==null?model.update().entityType():Component.translatable(mob.translationKey()).getString(),74),x+3,66,0xFFE4E8F0);
                }
            }
            String message=!feedback.isBlank()?feedback:model.update().message();
            if(!message.isBlank())label(g,font.plainSubstrByWidth(message,Math.max(40,width-20)),10,10,0xFFE3B67E);
            if(palette)renderSupply(g);
            if(menuOpen)renderMenu(g,mx,my);
            search.setVisible(palette);
            try(var pose=GuiRenderScope.pose(g)){g.pose().translate(0,0,2000);super.render(g,mx,my,partial);}
            var inspectedCopy=model.copy(inspection.selected());
            if(inspectedCopy!=null){var display=model.update().definitions().get(inspectedCopy.definition());
                if(display!=null)inspectionRenderer.render(g,font,display.face().withFinish(inspectedCopy.finish(),inspectedCopy.foilSeed()),display.stats(),inspectedCopy.id(),width,height,mx,my,partial);
            }
            }
        }
    }
    private void drawCard(GuiGraphics g,CardCollection.Copy copy,float x,float y,float angle,float size,float layer,boolean face,boolean shadow){
        var display=model.update().definitions().get(copy.definition());
        BattleCardRenderer.print(g,font,display==null?null:display.face().withFinish(copy.finish(),copy.foilSeed()),display==null?null:display.stats(),x,y,72*size,100*size,angle,layer,face,shadow);
    }
    private void drawPile(GuiGraphics g,CardCollection.Pile p,List<CardCollection.Copy> cards,float x,float y,float angle,float size,int layer,boolean hovered){
        var printed=cards.stream().map(copy->{var display=model.update().definitions().get(copy.definition());return new CollectionPileRenderer.Card(display==null?null:display.face().withFinish(copy.finish(),copy.foilSeed()),display==null?null:display.stats());}).toList();
        CollectionPileRenderer.render(g,font,printed,p==null||p.name().isBlank()?"Колода":p.name(),p!=null&&p.id().equals(model.update().collection().active()),x,y,angle,size,layer,hovered);
    }
    private void renderInspector(GuiGraphics g,int mx,int my,double dt){
        var tray=input.inspector();var p=input.inspected();var cards=p==null?List.<CardCollection.Copy>of():input.visible(p);
        if(p==null || cards.isEmpty()){
            g.fill((int)tray.x(),(int)tray.y(),(int)(tray.x()+tray.width()),(int)tray.bottom(),0x110B0E1B);
            g.renderOutline((int)tray.x(),(int)tray.y(),(int)tray.width(),(int)(tray.bottom()-tray.y()),input.dragging()&&tray.contains(mx,my)?0x7760A5FA:0x223B4861);return;
        }
        if(!p.id().equals(expanded)){expanded=p.id();expansion=0;}
        expansion=Math.min(1,expansion+(float)dt*2.8f);float ease=1-(float)Math.pow(1-expansion,3);
        g.fill((int)tray.x(),(int)tray.y(),(int)(tray.x()+tray.width()),(int)tray.bottom(),0xDD0B0E1B);
        boolean active=p.id().equals(model.update().collection().active());
        g.fill((int)tray.ribbonX(),(int)tray.ribbonY(),(int)(tray.ribbonX()+tray.ribbonWidth()),(int)(tray.ribbonY()+20),active?0xFF144D29:0xFF181C26);
        g.renderOutline((int)tray.ribbonX(),(int)tray.ribbonY(),(int)tray.ribbonWidth(),20,tray.ribbon(mx,my)?0xFF60A5FA:active?0xFF4ADE80:0xFF3B4861);
        if(editing==null)label(g,font.plainSubstrByWidth((p.name().isBlank()?"Колода":p.name())+" ("+cards.size()+")",(int)tray.ribbonWidth()-6),(int)tray.ribbonX()+3,(int)tray.ribbonY()+6,0xFFFFFFFF);
        int hovered=input.dragging() || input.awaiting() || menuOpen || expansion<1?-1:tray.cardAt(mx,my);
        for(int i=0;i<cards.size();i++)if(i!=hovered){
            float top=tray.cardsTop()+i*tray.step()*ease;
            float exposed=tray.exposedHeight(i,ease,hovered);
            if(exposed<=0||top>height+4||top+100< -4)continue;
            try(var clip=GuiRenderScope.clipLocal(g,(int)Math.floor(tray.cardX())-2,(int)Math.floor(top)-2,76,(int)Math.ceil(exposed)+4)){
                drawCard(g,cards.get(i),tray.cardX()+36,top+50,0,1,100+i*5,true,false);
            }
        }
        if(hovered>=0 && hovered<cards.size()){
            float y=tray.cardY(hovered);drawCard(g,cards.get(hovered),tray.cardX()+36,y+50,0,1,850,true,false);

        }
    }
    private List<String> supply(){
        String q=search.getValue().toLowerCase(Locale.ROOT);
        if(paletteAction==CollectionProtocol.Action.CREATE_DECK)return model.update().decks().keySet().stream().sorted().filter(id->id.contains(q)).toList();
        return model.update().definitions().keySet().stream().sorted().filter(id->id.contains(q)||com.ktkps.tobattle.client.ClientCardTexts.name(model.update().definitions().get(id).face()).toLowerCase(Locale.ROOT).contains(q)).toList();
    }
    private int pickerLeft(){return Math.max(8,width/2-158);}
    private int pickerWidth(){return Math.min(316,width-16);}
    private void renderSupply(GuiGraphics g){
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,1500);g.fill(0,0,width,height,0x99000000);
            int left=pickerLeft(),right=left+pickerWidth();g.fill(left,20,right,height-20,0xFF101726);
            label(g,paletteAction==CollectionProtocol.Action.CREATE_DECK?"Создать колоду":"Создать карту",left+8,26,0xFFE4E8F0);
            var ids=supply();
            for(int i=paletteScroll;i<ids.size()&&68+(i-paletteScroll)*28<height-42;i++){
                String id=ids.get(i);int y=68+(i-paletteScroll)*28;
                String name=paletteAction==CollectionProtocol.Action.CREATE_DECK?id:com.ktkps.tobattle.client.ClientCardTexts.name(model.update().definitions().get(id).face());
                label(g,font.plainSubstrByWidth(name,pickerWidth()-16),left+8,y,0xFFE4E8F0);
                label(g,font.plainSubstrByWidth(paletteAction==CollectionProtocol.Action.CREATE_DECK?model.update().decks().get(id)+" карт":id,pickerWidth()-16),left+8,y+11,0xFF8494AF);
            }
            if(ids.isEmpty())label(g,"Ничего не найдено",left+8,68,0xFF8494AF);
        }
    }
    private void openSupply(CollectionProtocol.Action action){
        paletteAction=action;palette=true;paletteScroll=0;menuOpen=false;
        search.setValue("");search.setVisible(true);setFocused(search);search.setFocused(true);
    }
    private boolean eligible(UUID id){var result=model.update().eligibility().get(id);return result!=null&&result.valid();}
    private void toggle(UUID id){if(id.equals(model.update().collection().active()))send(CollectionProtocol.Action.ACTIVATE,null,"");else if(eligible(id))send(CollectionProtocol.Action.ACTIVATE,id,"");else feedback=reason(id);}
    private String reason(UUID id){var result=model.update().eligibility().get(id);if(result==null)return "Колода изменилась.";return result.violations().stream().map(v->switch(v.problem()){
        case MISSING_STARTING_HERO->"Нужен начальный герой";case TOO_MANY_STARTING_HEROES->"Допускается один начальный герой";case TOO_SMALL->"Нужно минимум 20 карт";case TOO_LARGE->"Максимум 100 карт";case TOO_MANY_COPIES->"Больше 4 копий: "+v.definition();case TOO_MANY_LEGENDARIES->"Больше 1 легендарной: "+v.definition();case NON_COLLECTIBLE->net.minecraft.network.chat.Component.translatable("collection.tobattle.non_collectible",v.definition()).getString();case UNKNOWN_CARD->"Неизвестная карта: "+v.definition();
    }).collect(java.util.stream.Collectors.joining("; "));}
    private void setMenu(List<MenuRow> rows,double x,double y){
        menu=List.copyOf(rows);menuOpen=true;submenuOpen=false;
        menuWidth=Math.min(width-8,Math.max(154,rows.stream().mapToInt(r->font.width(r.title())+14).max().orElse(154)));
        menuX=Math.clamp((int)x,4,Math.max(4,width-menuWidth-4));menuY=Math.clamp((int)y,4,Math.max(4,height-rows.size()*20-8));sound(1.15f);
    }
    private void openMenu(UUID id,UUID copy,double x,double y){
        var p=pile(id);if(p==null)return;menuPile=id;menuCopy=copy;List<MenuRow> rows=new ArrayList<>();
        if(copy==null&&p.cards().size()>1)rows.add(new MenuRow(id.equals(model.update().collection().active())?"Сделать неактивной":"Сделать активной",CollectionProtocol.Action.ACTIVATE,id.equals(model.update().collection().active())||eligible(id)));
        if(admin()){
            if(copy!=null){var selected=p.cards().stream().filter(c->c.id().equals(copy)).findFirst().orElseThrow();
                rows.add(new MenuRow(com.ktkps.tobattle.core.CardFinish.fromId(selected.finish()).holographic()?"Сделать обычной":"Сделать голографической",CollectionProtocol.Action.SET_FINISH,true));
            }
            rows.add(new MenuRow("Создать копию",CollectionProtocol.Action.DUPLICATE,true));rows.add(new MenuRow("Удалить",CollectionProtocol.Action.DELETE,true));
        }
        rows.add(new MenuRow("Переместить в инвентарь",CollectionProtocol.Action.EXPORT,minecraft.player.getInventory().getFreeSlot()!=-1));
        setMenu(rows,x,y);
    }
    private void openEmptyMenu(double x,double y){
        menuPile=menuCopy=null;creationPose=input.bound(input.point(x,y));
        setMenu(List.of(new MenuRow("Создать ›",null,true)),x,y);
    }
    private int submenuWidth(){return Math.max(90,font.width("Колоды")+20);}
    private int submenuX(){return menuX+menuWidth+submenuWidth()<=width-4?menuX+menuWidth-1:menuX-submenuWidth()+1;}
    private int submenuY(){return Math.clamp(menuY,4,Math.max(4,height-CREATE_MENU.size()*20-8));}
    private int menuRowAt(double x,double y,int left,int top,int panelWidth,List<MenuRow> rows){
        if(x<left||x>=left+panelWidth||y<top+4||y>=top+4+rows.size()*20)return -1;
        return (int)(y-top-4)/20;
    }
    private void updateSubmenu(double x,double y){
        int parent=menuRowAt(x,y,menuX,menuY,menuWidth,menu);
        if(parent>=0){submenuOpen=menu.get(parent).action()==null;return;}
        if(submenuOpen&&menuRowAt(x,y,submenuX(),submenuY(),submenuWidth(),CREATE_MENU)<0){
            // Keep the narrow panel borders traversable between the two menus.
            boolean insideChild=x>=submenuX()&&x<submenuX()+submenuWidth()&&y>=submenuY()&&y<submenuY()+CREATE_MENU.size()*20+4;
            boolean insideParent=x>=menuX&&x<menuX+menuWidth&&y>=menuY&&y<menuY+menu.size()*20+4;
            if(!insideChild&&!insideParent)submenuOpen=false;
        }
    }
    private void renderMenuPanel(GuiGraphics g,int mx,int my,int left,int top,int panelWidth,List<MenuRow> rows,boolean parent){
        g.fill(left,top,left+panelWidth,top+rows.size()*20+4,0xF00B1020);
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);int y=top+4+i*20;
            boolean hover=menuRowAt(mx,my,left,top,panelWidth,rows)==i;
            if(hover||parent&&submenuOpen&&row.action()==null)g.fill(left+2,y-2,left+panelWidth-2,y+17,0x553B4861);
            label(g,row.title(),left+5,y+3,row.enabled()?0xFFE5E7EF:0xFF667085);
            if(hover&&!row.enabled()&&row.action()==CollectionProtocol.Action.ACTIVATE)g.renderTooltip(font,Component.literal(reason(menuPile)),mx,my);
        }
    }
    private void renderMenu(GuiGraphics g,int mx,int my){
        if(menuPile!=null&&pile(menuPile)==null){menuOpen=false;return;}
        updateSubmenu(mx,my);
        try(var pose=GuiRenderScope.pose(g)){
            g.pose().translate(0,0,1900);
            renderMenuPanel(g,mx,my,menuX,menuY,menuWidth,menu,true);
            if(submenuOpen){g.pose().translate(0,0,1);renderMenuPanel(g,mx,my,submenuX(),submenuY(),submenuWidth(),CREATE_MENU,false);}
        }
    }
    private void beginTitle(){var p=input.inspected();if(p==null)return;editing=p.id();var tray=input.inspector();title.setX((int)tray.ribbonX()+2);title.setY((int)tray.ribbonY()+1);title.setWidth((int)tray.ribbonWidth()-4);title.setValue(p.name());title.setVisible(true);setFocused(title);title.setFocused(true);}
    private void commitTitle(){if(editing==null)return;String name=title.getValue().trim();send(CollectionProtocol.Action.RENAME,editing,name.isEmpty()?"Колода":name);editing=null;title.setVisible(false);setFocused(null);}
    private void send(CollectionProtocol.Action action,UUID id,String text){model.send(action,id,null,null,null,text,0);}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(backdrop.entering(System.nanoTime()))return true;
        if(inspection.active()){if(button==0&&!CardInspectionLayout.card(width,height).contains(x,y))inspection.dismiss();return true;}
        if(editing!=null&&!title.isMouseOver(x,y))commitTitle();
        if(super.mouseClicked(x,y,button))return true;
        if(model.busy())return true;feedback="";
        if(menuOpen){
            updateSubmenu(x,y);
            if(submenuOpen){
                int child=menuRowAt(x,y,submenuX(),submenuY(),submenuWidth(),CREATE_MENU);
                if(button==0&&child>=0){openSupply(CREATE_MENU.get(child).action());return true;}
            }
            int at=menuRowAt(x,y,menuX,menuY,menuWidth,menu);
            if(button==0&&at>=0){
                var row=menu.get(at);if(!row.enabled())return true;
                if(row.action()==null){submenuOpen=true;return true;}
                menuOpen=false;
                if(row.action()==CollectionProtocol.Action.ACTIVATE)toggle(menuPile);
                else model.send(row.action(),menuPile,null,menuCopy,null,"",0);
                return true;
            }
            menuOpen=false;return true;
        }
        if(palette){
            if(x>=pickerLeft()&&x<pickerLeft()+pickerWidth()&&y>=20&&y<height-20){
                if(button==0&&y>=68){int at=paletteScroll+((int)y-68)/28;var ids=supply();
                    if(at<ids.size()){model.send(paletteAction,null,null,null,creationPose,ids.get(at),0);palette=false;search.setVisible(false);setFocused(null);}}
                return true;
            }
            palette=false;search.setVisible(false);setFocused(null);return true;
        }
        if(admin()&&button==0&&x>=width-84&&y<78&&!input.gesturing()){
            model.send(CollectionProtocol.Action.SELECT_MOB,null,null,null,null,"",0);return true;
        }
        if(button==1&&!input.gesturing()&&input.inspected()!=null&&input.inspector().contains(x,y)){
            var card=input.hovered(x,y);
            if(card!=null){openMenu(input.inspected().id(),card.id(),x,y);return true;}
            if(admin()&&!input.inspector().ribbon(x,y)){openEmptyMenu(x,y);return true;}
        }
        if(button==0){var card=input.hovered(x,y);inspection.press(card==null?null:card.id(),x,y);}
        var result=input.press(x,y,button,System.nanoTime());
        if(result==TabletopInteraction.Press.MENU){var p=pile(input.selected());openMenu(input.selected(),p!=null&&p.cards().size()==1?p.cards().getFirst().id():null,x,y);}
        else if(result==TabletopInteraction.Press.NONE&&admin()&&button==1){openEmptyMenu(x,y);return true;}
        else if(result==TabletopInteraction.Press.TAKEN)sound(1.15f);
        return result!=TabletopInteraction.Press.NONE;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(button==0)inspection.move(x,y);if(inspection.active()||input.gesturing())return true;return super.mouseDragged(x,y,button,dx,dy);}
    private boolean readableInspection(UUID id){var copy=model.copy(id);return copy!=null&&model.update()!=null&&model.update().definitions().containsKey(copy.definition());}
    @Override public boolean mouseReleased(double x,double y,int button){if(inspection.active())return true;if(button==0&&inspection.release(x,y,this::readableInspection)){input.cancel();return true;}var result=input.release(x,y,button,System.nanoTime());if(result==TabletopInteraction.Press.TITLE)beginTitle();else if(result==TabletopInteraction.Press.TAKEN)sound(.95f);return result!=TabletopInteraction.Press.NONE||super.mouseReleased(x,y,button);}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){if(inspection.active())return true;if(palette){paletteScroll=Math.clamp(paletteScroll-(int)Math.signum(vertical)*2,0,Math.max(0,supply().size()-1));return true;}return super.mouseScrolled(x,y,horizontal,vertical);}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(inspection.active()){if(key==256)inspection.dismiss();return true;}
        if(key==256&&menuOpen){if(submenuOpen)submenuOpen=false;else menuOpen=false;return true;}
        if(editing!=null&&(key==257||key==335||key==256)){commitTitle();return true;}
        if(key==256&&palette){palette=false;search.setVisible(false);setFocused(null);return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    @Override public void removed(){backdrop.close();model.close(session);super.removed();}
    @Override public void onClose(){inspection.dismiss();if(editing!=null)commitTitle();if(!input.awaiting())input.cancel();model.close(session);super.onClose();}
    @Override public boolean isPauseScreen(){return false;}
}
