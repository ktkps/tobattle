package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.render.BattleCardRenderer;
import com.ktkps.tobattle.client.render.GuiRenderScope;
import com.ktkps.tobattle.client.render.TurnTransitionRenderer;
import com.ktkps.tobattle.client.render.DamageBurstRenderer;
import com.ktkps.tobattle.client.render.CardBurnRenderer;
import com.ktkps.tobattle.client.render.BattleResultRenderer;
import com.ktkps.tobattle.client.render.CardStateEffectRenderer;
import com.ktkps.tobattle.client.render.CardInspectionRenderer;
import com.ktkps.tobattle.client.render.SlotTokenRenderer;
import com.ktkps.tobattle.client.render.TargetChoiceRenderer;
import com.ktkps.tobattle.client.render.OpeningRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol.Action;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;
import static com.ktkps.tobattle.client.table.BattleUiTheme.GALLERY_SIZE;

/** Input and drawing only. Gestures, confirmed identities and animation each have their own owner. */
public final class BattleScreen extends Screen {
    private final com.ktkps.tobattle.client.ClientBattleSession session;
    private BattleFrame frame;
    private final BattleInteraction input;
    private final ActionHistoryBar history = new ActionHistoryBar();
    private final CardInspection inspection=new CardInspection();
    private BattleLayout layout;
    private BattleFrame.Card hovered;
    private float mouseX, mouseY;
    private int galleryPage;
    private boolean menu;
    private UUID galleryChoice;
    private EndTurnButton endTurn;
    public BattleScreen(com.ktkps.tobattle.client.ClientBattleSession session) {
        super(Component.literal("ToBattle")); this.session = session;
        input = session.interaction();
    }
    public boolean belongsTo(com.ktkps.tobattle.client.ClientBattleSession session) { return this.session == session; }
    @Override protected void init() {
        frame=null;
        layout = new BattleLayout(width, height);
        session.resize(layout);
        var end=BattleUiTheme.endTurn(layout);
        endTurn = new EndTurnButton((int)end.x(),(int)end.y(),(int)end.width(),(int)end.height(),
                () -> input.send(Action.END_TURN, 0, null),session::clickSound);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public void onClose() {
        if(frame!=null && frame.opening()!=null)return;
        if(inspection.active()){inspection.dismiss();return;}
        if(frame!=null && frame.view()!=null && frame.view().stage()==Battle.Stage.FINISHED)return;
        menu = !menu; input.cancelGesture();
    }
    @Override public void removed() { inspection.dismiss();input.cancelGesture(); }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partialTick) {
        g.fillGradient(0, 0, width, height, 0x89141C23, 0xBA101B20);
    }
    private boolean inside(float x, float y, float left, float top, float w, float h) {
        return x >= left && x <= left + w && y >= top && y <= top + h;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partialTick){
        mouseX=mx/layout.scale;mouseY=my/layout.scale;
        frame=session.frame(layout,mouseX,mouseY,!menu);
        if(frame.result()!=null)menu=false;
        hovered=frame.card(frame.hovered());
        inspection.update(frame,hasAltDown(),frame.opening()==null && !menu && !frame.dragging() && frame.result()==null
                && frame.view()!=null && frame.view().stage()!=Battle.Stage.FINISHED && frame.view().stage()!=Battle.Stage.FAULTED
                && (frame.choice()==null || frame.boardChoice()));
        UUID choiceToken=frame.choice()==null?null:frame.choice().token();
        if(!Objects.equals(choiceToken,galleryChoice)){galleryChoice=choiceToken;galleryPage=0;}
        var view=frame.view();
        endTurn.updateState(frame.confirmedOwnTurn(),frame.canEndTurn(),
                frame.secondsRemaining(),frame.timeNanos());
        history.update(frame,!menu && frame.choice()==null && !frame.dragging());
        try(var state=GuiRenderScope.state(g);var root=GuiRenderScope.pose(g)){
            renderBackground(g,mx,my,partialTick);
            g.pose().scale(layout.scale,layout.scale,1);
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);RenderSystem.setShaderColor(1,1,1,1);
            if(view==null){label(g,"Ожидание состояния партии…",layout.width/2,layout.height/2,0xFFE6E1D5);return;}
            piles(g);arrows(g);
            for(long id:frame.drawOrder()){
                if(id<0)SlotTokenRenderer.render(g,font,frame.token(id),frame.viewer(),id==frame.held());
                else {var card=frame.card(id);if(frame.opening()==null || !OpeningRenderer.card(card,frame))drawCard(g,card,card.layer());}
            }
            var held=frame.card(frame.held());
            try(var hud=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,BattleUiTheme.HUD);
                resources(g,view.resources(),true);resources(g,view.opponentResources(),false);
                if(frame.choice()==null)TurnTransitionRenderer.render(g,font,frame);
                endTurn.render(g,(int)mouseX,(int)mouseY,partialTick);
                if(!frame.feedback().isEmpty())label(g,frame.feedback(),layout.width/2,layout.height-112,0xFFFFB99F);
                if(!frame.available())label(g,"Восстановление связи…",layout.width/2,70,0xFFFFCF82);
                if(frame.dragging() && held!=null && held.shown().zone()==Battle.Zone.HAND)dropFeedback(g,held);
            }
            try(var effects=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,BattleUiTheme.EFFECTS);
                CardBurnRenderer.particles(g,frame);DamageBurstRenderer.impacts(g,font,frame);
            }
            history.render(g,font,frame,this::participantName);
            if(!menu && frame.choice()==null && !frame.dragging())pileTooltip(g);
            try(var choiceLayer=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,BattleUiTheme.CHOICE);
                TargetChoiceRenderer.render(g,frame);
                if(!menu)choices(g);
            }
            try(var outcomeLayer=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,BattleUiTheme.OUTCOME);
                if(frame.result()!=null)BattleResultRenderer.render(g,font,frame);
                if(view.stage()==Battle.Stage.FAULTED){
                    label(g,"Бой остановлен из-за ошибки",layout.width/2,layout.height/2,0xFFFFB99F);
                    button(g,"Завершить",layout.width/2-70,layout.height/2+24,140,24,frame.ready());
                }
            }
            if(menu)try(var menuLayer=GuiRenderScope.pose(g)){g.pose().translate(0,0,BattleUiTheme.MENU);settings(g);}
        }
        OpeningRenderer.render(g,font,frame,width,height,partialTick);
        var inspected=inspection.card(frame);
        if(inspected!=null)CardInspectionRenderer.render(g,font,inspected.shown(),participantName(inspected.shown().controller()),
                width,height,inspection.scroll(),partialTick,frame.viewer());
    }
    private String participantName(UUID participant) {return frame.participantName(participant);}
    private void drawCard(GuiGraphics g, BattleFrame.Card card, float layer) {
        String name = participantName(card.shown().controller());
        boolean dimmed=frame.boardChoice() && frame.choice()!=null && !frame.busy() && !frame.candidate(card.id());
        BattleCardRenderer.render(g, font, card, frame.candidate(card.id()), frame.selectedCard(card.id()), layer, name, !card.shown().controller().equals(frame.viewer()),dimmed?.38f:1);
        float detail=BattleUiTheme.OBJECT_SPAN/Math.max(1,frame.drawOrder().size());
        attackMarker(g,card,layer+Math.min(1,detail*.1f));
        try(var guiPose1=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, layer+Math.min(2,detail*.2f));
        CardStateEffectRenderer.render(g,font,card);
        SlotTokenRenderer.buildingOwner(g,card,frame.viewer());
        if(card.selectionOrder()>0)label(g,Integer.toString(card.selectionOrder()),card.x(),card.y(),0xFFFFCF77);
        g.flush(); }
    }
    private boolean markerShown(BattleFrame.Card card) {return card.marker()!=null;}
    private BattleLayout.Point markerPoint(BattleFrame.Card card) {
        var point=card.marker();return new BattleLayout.Point(point.x(),point.y(),point.angle());
    }
    private BattleFrame.Card markerAt(float x,float y) {return frame.markerAt(x,y);}
    private void attackMarker(GuiGraphics g, BattleFrame.Card card, float layer) {
        if (!markerShown(card)) return;
        var point = markerPoint(card); var stats = card.shown().visibleStats();
        try(var guiPose2=GuiRenderScope.pose(g)){ g.pose().translate(point.x(), point.y(), layer);
        g.pose().mulPose(new org.joml.Quaternionf().rotateZ((float)Math.toRadians(point.angle())));
        int w = Math.round(card.width()), left = -w / 2;
        if (stats.attackSkipped()) {
            markerBand(g, left, -1, w, 3, 0xFF92999F);
        } else {
            float half = w / 2f;
            int color=card.shown().controller().equals(frame.viewer())?BattleUiTheme.ALLY_COLOR:BattleUiTheme.ENEMY_COLOR;
            for (int x = left; x < left + w; x++) {
                int y = Math.round(Math.abs(x + .5f) / half * 5 - 3);
                g.fill(x, y, x + 1, y + 2, color);
            }
        }
        g.flush(); }
    }
    private static void markerBand(GuiGraphics g, int x, int y, int width, int height, int color) {
        float radius = height / 2f;
        for (int row = 0; row < height; row++) {
            float dy = row + .5f - radius;
            float inset = radius - (float)Math.sqrt(Math.max(0, radius * radius - dy * dy));
            g.fill(x + (int)Math.floor(inset), y + row, x + width - (int)Math.floor(inset), y + row + 1, color);
        }
    }
    private List<BattleFrame.Card> pileCards(Battle.Zone zone,boolean own) {return frame.pile(zone,own);}
    private void piles(GuiGraphics g) {
        for (boolean own : List.of(true, false)) for (Battle.Zone zone : List.of(Battle.Zone.DRAW)) {
            var point = layout.pile(zone, own); var pile = pileCards(zone, own);
            if (!pile.isEmpty()) drawCard(g,pile.getLast(),BattleUiTheme.PILES);
            else if (zone == Battle.Zone.DRAW) com.ktkps.tobattle.client.render.DrawPileRenderer.empty(g,font,point.x(),point.y(),
                    layout.cardWidth,layout.cardHeight,point.angle()+(own?0:180),
                    (own?frame.view().resources():frame.view().opponentResources()).get("next_fatigue_damage"));
        }
    }
    private void pileTooltip(GuiGraphics g) {
        for (boolean own : List.of(true, false)) for (Battle.Zone zone : List.of(Battle.Zone.DRAW)) {
            var point = layout.pile(zone, own); int count = pileCards(zone, own).size();
            if (!BattleLayout.hit(mouseX, mouseY, point.x(), point.y(), point.angle(), layout.cardWidth, layout.cardHeight)) continue;
            int rem100 = count % 100, rem10 = count % 10;
            String word = rem100 >= 11 && rem100 <= 14 ? "карт" : rem10 == 1 ? "карта" : rem10 >= 2 && rem10 <= 4 ? "карты" : "карт";
            String text = (zone == Battle.Zone.DRAW ? "Добор: " : "Сброс: ") + count + " " + word;
            int w = font.width(text) + 12;
            int x = (int)Math.clamp(mouseX + 12, 4, layout.width - w - 4);
            int y = (int)Math.clamp(mouseY + 10, 4, layout.height - 22);
            try(var guiPose3=GuiRenderScope.pose(g)){ g.pose().translate(0,0,BattleUiTheme.PREVIEW);
            g.fill(x, y, x + w, y + 18, 0xF210141E); g.renderOutline(x, y, w, 18, 0xFF445577);
            g.drawString(font, text, x + 6, y + 5, 0xFFE5E1D7, false); g.flush(); }
            return;
        }
    }
    private void resources(GuiGraphics g, Map<String, Integer> values, boolean own) {
        float x = 8, y = layout.resourceLine(own)-7;
        int energy = Math.max(0, values.getOrDefault("energy", 0)), maximum = Math.max(0, values.getOrDefault("maximum_energy", 0));
        int slots = Math.max(energy, maximum);
        String text = energy + "/" + maximum;
        g.drawString(font, text, (int)x, (int)y + 5, own ? 0xFF44FF88 : 0xFF55DDFF, true);
        int start = (int)x + font.width(text) + 6;
        int columns = Math.max(1, ((int)layout.width / 3 - start) / 14);
        for (int i = 0; i < slots; i++) {
            var texture = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tobattle", "textures/gui/energy/emerald_" + (i < energy ? "full" : "empty") + ".png");
            int row = i / columns;
            g.blit(texture, start + (i % columns) * 14, (int)y + (own ? -row : row) * 16, 14, 14, 0, 0, 16, 16, 16, 16);
        }
        int row = 0;
        for (var entry : new TreeMap<>(values).entrySet()) if (entry.getKey().startsWith("token:") && entry.getValue() != 0) {
            float tx = layout.width - 138, ty = own ? layout.height - 42 + row * 12 : 28 + row * 12;
            g.fill((int)tx, (int)ty, (int)tx + 9, (int)ty + 9, 0xFFC6A46A);
            String token = entry.getKey().substring(6);
            var lines = font.split(Component.literal(entry.getValue() + " " + token), 90);
            if (!lines.isEmpty()) g.drawString(font, lines.getFirst(), (int)tx + 13, (int)ty + 1, 0xFFE1D1B4, false);
            row++;
        }
    }
    private void arrows(GuiGraphics g) {
        for (var card : frame.objects()) if (card == hovered && card.shown().visibleStats() != null && card.shown().visibleStats().attackReady() && card.shown().attackTarget() != null && card.shown().zone() == Battle.Zone.PLAY_AREA) {
            var target = frame.card(card.shown().attackTarget());
            if (target == null) continue;
            float dx = target.x() - card.x(), dy = target.y() - card.y(), length = (float)Math.hypot(dx, dy);
            if (length < 1) continue;
            float start = card.height() / 2 + 3;
            for (float t = start; t < length - target.height() / 2; t += 7) {
                int x = (int)(card.x() + dx / length * t), y = (int)(card.y() + dy / length * t);
                g.fill(x - 1, y - 1, x + 1, y + 1, 0xAAE5C488);
            }
        }
    }
    private BattleFrame.Card pick(float x,float y) {return frame.pick(x,y);}
    private void dropFeedback(GuiGraphics g, BattleFrame.Card card) {
        var drop = layout.drop(card.x(), card.y());
        if (drop == BattleLayout.Drop.SACRIFICE) g.renderOutline(1, 1, (int)layout.width - 2, (int)layout.height - 2, 0xFFDB874C);
        if (drop == BattleLayout.Drop.PLAY) g.renderOutline(85, 38, (int)layout.width - 210, (int)layout.height - 96, 0x4474CDB2);
    }
    private void choices(GuiGraphics g) {
        var choice = frame.choice(); if (choice == null || frame.busy()) return;
        if (!frame.boardChoice()) {
            g.fill(78, 66, (int)layout.width - 78, (int)layout.height - 80, 0xE0141C22);
            int first = galleryPage * GALLERY_SIZE;
            for (int index = first; index < Math.min(first + GALLERY_SIZE, choice.options().size()); index++) {
                var option = choice.options().get(index);
                float x = galleryX(index, choice.options().size());
                try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(x - 36, layout.height / 2 - 76, 200); g.pose().scale(.5f, .5f, 1);
                BattleCardRenderer.face(g, font, option.face(), option.stats());
                if (frame.selected().contains(index)) g.renderOutline(-3, -3, 150, 206, 0xFFFFCC66);
                }
            }
            if (choice.options().size() > GALLERY_SIZE) {
                button(g, "‹", layout.width / 2 - 245, layout.height / 2 - 30, 30, 30, galleryPage > 0);
                button(g, "›", layout.width / 2 + 215, layout.height / 2 - 30, 30, 30, first + GALLERY_SIZE < choice.options().size());
            }
        }
        if(!frame.boardChoice()){
            button(g, "Подтвердить " + frame.selected().size() + "/" + choice.maximum(), layout.width / 2 - 90, layout.height - 122, 180, 24, frame.canConfirm());
            if (choice.cancelable()) button(g, "Отмена · ПКМ", layout.width / 2 - 70, layout.height - 96, 140, 20, frame.ready());
        }else if(choice.minimum()!=1 || choice.maximum()!=1){
            var confirm=boardConfirm();
            button(g,"✓",confirm.x(),confirm.y(),confirm.width(),confirm.height(),frame.canConfirm());
        }
    }
    private BattleFrame.Rect boardConfirm(){return new BattleFrame.Rect(layout.width/2-12,layout.height-50,24,24);}
    private void settings(GuiGraphics g) {
        g.fill(0, 0, (int)layout.width, (int)layout.height, 0x88000000);
        int x = (int)layout.width / 2 - 110, y = (int)layout.height / 2 - 45;
        g.fill(x, y, x + 220, y + 90, 0xF60E121D); g.renderOutline(x, y, 220, 90, 0xFF4A689A);
        g.fill(x + 2, y + 2, x + 218, y + 4, 0xFF658DD8);
        label(g, "Сдаться?", layout.width / 2, y + 12, 0xFFFF5555);
        label(g, "Будет засчитано поражение", layout.width / 2, y + 33, 0xFFCCDDEE);
        g.fill(x + 18, y + 58, x + 102, y + 78, 0xDD400E0E);
        g.renderOutline(x + 18, y + 58, 84, 20, 0xFFCC3333);
        button(g, "Сдаться", x + 18, y + 58, 84, 20, frame.canSurrender());
        g.fill(x + 118, y + 58, x + 202, y + 78, 0xDD182234);
        g.renderOutline(x + 118, y + 58, 84, 20, 0xFF447799);
        button(g, "Отмена", x + 118, y + 58, 84, 20, true);
    }
    private void label(GuiGraphics g, String text, float x, float y, int color) { g.drawCenteredString(font, text, (int)x, (int)y, color); }
    private void button(GuiGraphics g, String text, float x, float y, float w, float h, boolean enabled) {
        boolean hover = enabled && inside(mouseX, mouseY, x, y, w, h);
        label(g, text, x + w / 2, y + h / 2 - 4, !enabled ? 0xFF78827F : hover ? 0xFFFFD392 : 0xFFE4DED1);
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if(inspection.active())return true;
        if(frame==null)return true;
        float mx=(float)x/frame.layout().scale,my=(float)y/frame.layout().scale;
        var view = frame.view(); if (view == null) return true;
        if(frame.opening()!=null && !menu){
            if(button==0 && frame.opening().phase()==com.ktkps.tobattle.client.animation.OpeningPresentation.Phase.WAIT){
                if(OpeningRenderer.replaceButton(layout).hit(mx,my))input.send(Action.MULLIGAN_REPLACE,0,null);
                else if(OpeningRenderer.keepButton(layout).hit(mx,my))input.send(Action.MULLIGAN_KEEP,0,null);
            }
            return true;
        }
        if (menu) {
            float dx = layout.width / 2 - 110, dy = layout.height / 2 - 45;
            if (button == 1 || inside(mx, my, dx + 118, dy + 58, 84, 20)) menu = false;
            else if (button == 0 && inside(mx, my, dx + 18, dy + 58, 84, 20)) { input.send(Action.SURRENDER, 0, null); menu = false; }
            return true;
        }
        if (view.stage() == Battle.Stage.FINISHED || view.stage() == Battle.Stage.FAULTED) {
            if(button==0 && frame.result()==null){session.skipTerminalPresentation();session.clickSound();return true;}
            if(button==0 && frame.result()!=null && !com.ktkps.tobattle.client.BattleRewardClient.animationComplete(view.id(),System.nanoTime())){
                session.skipResultAnimation();session.clickSound();return true;
            }
            if(button==0 && frame.result()!=null && !frame.result().canConfirm()){
                session.skipResultAnimation();session.clickSound();return true;
            }
            if (button==0 && frame.ready() && (view.stage()==Battle.Stage.FAULTED && !frame.busy()
                    || frame.result()!=null && frame.result().canConfirm())) {
                session.clickSound();input.send(Action.ACKNOWLEDGE_RESULT, 0, null);
            }
            return true;
        }
        if (button == 1) {
            if (frame.dragging()) { input.cancelGesture(); return true; }
            if (frame.choice() != null) { input.choose(true); return true; }
            var card = pick(mx, my);
            if(card!=null && card.shown().zone()==Battle.Zone.PLAY_AREA && card.shown().controller().equals(frame.viewer())
                    && card.shown().visibleStats()!=null && card.shown().visibleStats().type()==com.ktkps.tobattle.core.CardDefinition.Type.BUILDING){
                input.send(Action.TOGGLE_DEMOLITION,card.id(),null);return true;
            }
            if (card != null && card.shown().zone() == Battle.Zone.PLAY_AREA && card.shown().controller().equals(frame.viewer())
                    && card.shown().visibleStats() != null && (card.shown().visibleStats().attackReady() || card.shown().visibleStats().attackSkipped()))
                input.send(Action.TOGGLE_ATTACK_SKIP, card.id(), null);
            return true;
        }
        if (button != 0) return true;
        if (endTurn.mouseClicked(mx, my, button)) return true;
        if (frame.choice() == null) {
            var marker = markerAt(mx, my);
            if (marker != null && marker.shown().controller().equals(frame.viewer())) {
                input.send(Action.TOGGLE_ATTACK_SKIP, marker.id(), null); return true;
            }
        }
        var choice = frame.choice();
        if (choice != null && !frame.busy()) {
            if(frame.boardChoice() && (choice.minimum()!=1 || choice.maximum()!=1) && boardConfirm().hit(mx,my)){input.choose(false);return true;}
            if (!frame.boardChoice()) {
                if (inside(mx, my, layout.width / 2 - 90, layout.height - 122, 180, 24)) { input.choose(false); return true; }
                if (choice.cancelable() && inside(mx, my, layout.width / 2 - 70, layout.height - 96, 140, 20)) { input.choose(true); return true; }
                pageClick(mx, my, choice.options().size());
                for (int i = galleryPage * GALLERY_SIZE; i < Math.min(galleryPage * GALLERY_SIZE + GALLERY_SIZE, choice.options().size()); i++)
                    if(BattleUiTheme.galleryCard(layout,i,choice.options().size(),galleryPage).hit(mx,my)) input.select(i);
                return true;
            }
        }
        long object=frame.pickObject(mx,my);
        if (object!=0 && session.press(object, mx, my)) return true;
        return true;
    }
    private void pageClick(float x, float y, int count) {
        if (inside(x, y, layout.width / 2 - 245, layout.height / 2 - 30, 30, 30)) galleryPage = Math.max(0, galleryPage - 1);
        if (inside(x, y, layout.width / 2 + 215, layout.height / 2 - 30, 30, 30)) galleryPage = Math.min(Math.max(0, (count - 1) / GALLERY_SIZE), galleryPage + 1);
    }
    private float galleryX(int index,int count) {return BattleUiTheme.galleryX(layout,index,count,galleryPage);}
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if(inspection.active())return true;
        if (button == 0) input.move((float)x / layout.scale, (float)y / layout.scale); return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if(inspection.active())return true;
        if (button == 0) input.release((float)x/layout.scale,(float)y/layout.scale); return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if(inspection.active()){inspection.scroll(vertical);return true;}
        if (!history.scroll(vertical)) input.rotate(vertical); return true;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if(frame==null)return super.keyPressed(key,scan,modifiers);
        if(inspection.active() && key==GLFW.GLFW_KEY_ESCAPE){inspection.dismiss();return true;}
        if (key == GLFW.GLFW_KEY_T || key == GLFW.GLFW_KEY_SLASH) {
            input.cancelGesture(); minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen(key == GLFW.GLFW_KEY_SLASH ? "/" : "")); return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (frame.dragging()) input.cancelGesture();
            else if (frame.choice() != null && frame.choice().cancelable()) input.choose(true);
            else onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
