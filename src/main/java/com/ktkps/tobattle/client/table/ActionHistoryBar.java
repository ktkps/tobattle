package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.render.BattleCardArt;
import com.ktkps.tobattle.client.render.GuiRenderScope;
import com.ktkps.tobattle.client.render.BattleCardRenderer;
import com.ktkps.tobattle.client.render.DamageBurstRenderer;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.client.BattleHistory;
import net.minecraft.client.gui.Font;
import java.util.*;
import java.util.function.Function;
import com.ktkps.tobattle.core.CardDefinition;
import com.ktkps.tobattle.core.CardSide;
import net.minecraft.client.gui.GuiGraphics;

/** Actual legacy right-edge glass strip; consumes authorized history portraits, never card definitions. */
public final class ActionHistoryBar {
    private static final int BG = 0xD40A0E14;
    private BattleHistory.Entry hovered;
    private int hoveredY, page;
    public boolean scroll(double amount) {
        if (hovered == null || hovered.targets().isEmpty()) return false;
        page = Math.max(0, page + (amount < 0 ? 1 : -1)); return true;
    }
    public void update(BattleFrame frame,boolean interactive){
        var previous=hovered;hovered=null;
        var strip=BattleUiTheme.historyStrip(frame.layout());int h=(int)strip.height();
        int count=Math.min(frame.history().size(),Math.max(1,(h-12)/28));
        for(int i=0;i<count;i++){
            var icon=BattleUiTheme.historyIcon(frame.layout(),i);
            if(interactive && icon.hit(frame.mouseX(),frame.mouseY())){
                hovered=frame.history().get(i);hoveredY=(int)icon.y();
                if(previous==null || previous.id()!=hovered.id())page=0;
            }
        }
        if(hovered!=null){int capacity=Math.max(1,((int)frame.layout().width-130)/82);page=Math.min(page,Math.max(0,(hovered.targets().size()-1)/capacity));}
    }
    public void render(GuiGraphics g, Font font, BattleFrame scene,Function<UUID,String> names) {
        var history=scene.history();float width=scene.layout().width,height=scene.layout().height;
        var strip=BattleUiTheme.historyStrip(scene.layout());int x=(int)strip.x(),top=(int)strip.y(),h=(int)strip.height();
        g.flush(); try(var state=GuiRenderScope.state(g);var guiPose1=GuiRenderScope.pose(g);var clip=GuiRenderScope.clipLocal(g,x,top,30,h)){ g.pose().translate(0, 0, (int)BattleUiTheme.HISTORY);
        fillRoundedRect(g, x, top, 30, h, 6, BG);
        drawContainerOutline(g, x, top, 30, h, 6, 0xFF24303E);
        int count = Math.min(history.size(), Math.max(1, (h - 12) / 28));
        for (int i = 0; i < count; i++) {
            var record=history.get(i);var source=record.source();var icon=BattleUiTheme.historyIcon(scene.layout(),i);int tx=(int)icon.x(),ty=(int)icon.y();
            fillRoundedRect(g, tx, ty, 24, 24, 4, 0xFF141922);
            g.flush();
            if (source != null && source.face() != null) {
                BattleCardArt.thumbnail(g, source.face().art(), null, tx, ty, 24, 4,
                        source.visibleStats()==null?CardDefinition.Type.SPELL:source.visibleStats().type());
            } else if (source != null) BattleCardRenderer.backThumbnail(g, tx, ty, 24, 4);
            boolean hover=hovered!=null && hovered.id()==record.id();
            int border = hover ? 0xFFFFFFFF : record.actor().equals(scene.viewer()) ? 0xFF2ECC71 : 0xFFE04538;
            g.flush(); try(var guiPose2=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, 2);
            drawContainerOutline(g, tx, ty, 24, 24, 4, border);
            g.flush(); }
            long damage=damage(record.sourceHealthDelta(),record.sourceSideDeltas());
            for(var target:record.targets())damage+=damage(target.healthDelta(),target.sideDeltas());
            if(damage>0)try(var impact=GuiRenderScope.pose(g)){
                g.pose().translate(0,0,3);DamageBurstRenderer.draw(g,font,tx+18,ty+7,damage,.27f,1,false,0);
            }
            if (!record.marks().isEmpty()) {
                try(var guiPose3=GuiRenderScope.pose(g)){ g.pose().translate(tx + 14, ty + 14, 2); g.pose().scale(.55f, .55f, 1);
                badge(g, 0, 0, record.marks()); g.flush(); }
            }
        }
        g.flush(); }
        if (hovered != null) preview(g, font, width, height, names);
    }
    private void preview(GuiGraphics g, Font font, float width, float height, Function<UUID, String> names) {
        int capacity = Math.max(1, ((int)width - 130) / 82);
        int pages = Math.max(1, (hovered.targets().size() + capacity - 1) / capacity);
        int shownPage=Math.min(page,pages-1);
        var targets = hovered.targets().subList(Math.min(shownPage * capacity, hovered.targets().size()), Math.min((shownPage + 1) * capacity, hovered.targets().size()));
        int total = 72 + (targets.isEmpty() ? 0 : 18 + targets.size() * 82 - 10);
        int x = (int)width - 44 - total;
        int y = (int)Math.clamp(hoveredY - 38, 14, height - 114);
        g.flush(); try(var guiPose4=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, (int)BattleUiTheme.PREVIEW);
        portrait(g, font, hovered.source(), x, y, names);
        healthBadge(g, font, hovered.source(), hovered.sourceHealthDelta(), x, y);
        sideBadges(g,font,hovered.sourceSideDeltas(),x,y);
        badge(g, x + 28, y + 92, hovered.marks());
        if (!targets.isEmpty()) {
            g.drawString(font, "→", x + 76, y + 46, 0xFFE6D8BE, false);
            for (int i = 0; i < targets.size(); i++) {
                var target = targets.get(i); int tx = x + 90 + i * 82;
                portrait(g, font, target.card(), tx, y, names);
                healthBadge(g, font, target.card(), target.healthDelta(), tx, y);
                sideBadges(g,font,target.sideDeltas(),tx,y);
                badge(g, tx + 28, y + 92, target.marks());
            }
        }
        g.flush(); }
    }
    private static long damage(long scalar,Map<CardSide,Long> sides) {
        return Math.max(Math.max(0,-scalar),sides.values().stream().mapToLong(v->Math.max(0,-v)).max().orElse(0));
    }
    private static void sideBadges(GuiGraphics g,Font font,Map<CardSide,Long> sides,int x,int y) {
        for(var side:CardSide.values()){
            long amount=sides.getOrDefault(side,0L);if(amount==0)continue;
            float cx=x+switch(side){case FRONT,BACK->36;case LEFT->9;case RIGHT->63;};
            float cy=y+switch(side){case FRONT->6;case BACK->91;case LEFT,RIGHT->38;};
            String text=(amount>0?"+":"")+amount;
            try(var pose=GuiRenderScope.pose(g)){
                g.pose().translate(cx,cy,14);g.pose().scale(.65f,.65f,1);
                int half=font.width(text)/2;g.fill(-half-2,-1,half+3,9,0xE0111923);
                g.drawString(font,text,-half,0,amount<0?0xFFFF847D:0xFF91EBAE,false);
            }
        }
    }
    private static void healthBadge(GuiGraphics g, Font font, Battle.CardView card, long value, int x, int y) {
        if (card==null || card.face() == null || value == 0) return;
        try(var guiPose5=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, 12);
        if(value<0){DamageBurstRenderer.draw(g,font,x+52,y+73,-value,.58f,1,false,0);return;}
        fillRoundedRect(g, x + 49, y + 78, 26, 18, 4, 0xF0236640);
        String text = (value > 0 ? "+" : "") + value;
        g.drawString(font, text, x + 62 - font.width(text) / 2, y + 83, 0xFFFFFFFF, true);
        g.flush(); }
    }
    private static void portrait(GuiGraphics g, Font font, Battle.CardView card, int x, int y, Function<UUID, String> names) {
        g.flush(); try(var guiPose6=GuiRenderScope.pose(g)){ g.pose().translate(x, y, 1); g.pose().scale(.5f, .5f, 1);
        BattleCardRenderer.cardFace(g, font, card, names.apply(card.controller()));
        g.flush(); }
    }
    private static void badge(GuiGraphics g, int x, int y, Set<BattleHistory.Mark> marks) {
        if (marks.isEmpty()) return;
        g.flush(); try(var guiPose7=GuiRenderScope.pose(g)){ g.pose().translate(0, 0, 12);
        var mark = marks.contains(BattleHistory.Mark.SACRIFICE) ? BattleHistory.Mark.SACRIFICE
                : marks.contains(BattleHistory.Mark.BURN) ? BattleHistory.Mark.BURN : BattleHistory.Mark.DESTROYED;
        int background = switch (mark) { case BURN -> 0xF0801808; case SACRIFICE -> 0xF04A154B; case DESTROYED -> 0xF02A0808; };
        int border = switch (mark) { case BURN -> 0xFFFF7A18; case SACRIFICE -> 0xFFD946EF; case DESTROYED -> 0xFFE04538; };
        fillRoundedRect(g, x, y, 16, 16, 4, background);
        drawRoundedOutline(g, x, y, 16, 16, 4, border);
        switch (mark) { case BURN -> drawFlameSymbol(g, x + 3, y + 2); case SACRIFICE -> drawSacrificeSymbol(g, x + 3, y + 2); case DESTROYED -> drawSkullSymbol(g, x + 3, y + 2); }
        g.flush(); }
    }
    private static void drawFlameSymbol(GuiGraphics g, int x, int y) {
        int r = 0xFFEF4444;
        int o = 0xFFF97316;
        int yl = 0xFFFBBF24;
        // Base & Outer flame
        g.fill(x + 4, y, x + 6, y + 2, r);
        g.fill(x + 4, y + 1, x + 6, y + 3, o);
        g.fill(x + 3, y + 3, x + 7, y + 5, o);
        g.fill(x + 2, y + 5, x + 8, y + 9, o);
        g.fill(x + 1, y + 7, x + 9, y + 11, o);
        g.fill(x + 2, y + 11, x + 8, y + 12, o);
        // Inner core
        g.fill(x + 4, y + 6, x + 6, y + 8, yl);
        g.fill(x + 3, y + 8, x + 7, y + 11, yl);
    }

    private static void drawSacrificeSymbol(GuiGraphics g, int x, int y) {
        int gold = 0xFFFBBF24;
        int spark = 0xFFC084FC;
        // Rising spark
        g.fill(x + 4, y + 1, x + 6, y + 3, spark);
        // Chalice / Altar rim
        g.fill(x + 1, y + 4, x + 9, y + 6, gold);
        // Bowl
        g.fill(x + 2, y + 6, x + 8, y + 8, gold);
        // Stem
        g.fill(x + 4, y + 8, x + 6, y + 10, gold);
        // Base
        g.fill(x + 2, y + 10, x + 8, y + 12, gold);
    }

    private static void drawSkullSymbol(GuiGraphics g, int x, int y) {
        int bone = 0xFFF1F5F9;
        int dark = 0xFF0F172A;
        // Cranium
        g.fill(x + 2, y + 1, x + 8, y + 3, bone);
        g.fill(x + 1, y + 3, x + 9, y + 8, bone);
        // Jaw
        g.fill(x + 3, y + 8, x + 7, y + 11, bone);
        // Eyes
        g.fill(x + 2, y + 5, x + 4, y + 7, dark);
        g.fill(x + 6, y + 5, x + 8, y + 7, dark);
        // Nose
        g.fill(x + 4, y + 7, x + 6, y + 9, dark);
    }

    private static void drawRoundedOutline(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        // Top and bottom horizontal lines
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
        // Left and right vertical lines
        g.fill(x, y + 2, x + 1, y + h - 2, color);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
        // Diagonal corner pixels
        g.fill(x + 1, y + 1, x + 2, y + 2, color);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, color);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, color);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color);
    }

    private static void drawContainerOutline(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);
        for (int cy = 0; cy < r; cy++) {
            int cx = (int) Math.round(Math.sqrt(r * r - (r - cy) * (r - cy)));
            int span = r - cx;
            g.fill(x + span, y + cy, x + span + 1, y + cy + 1, color);
            g.fill(x + w - 1 - span, y + cy, x + w - span, y + cy + 1, color);
            g.fill(x + span, y + h - 1 - cy, x + span + 1, y + h - cy, color);
            g.fill(x + w - 1 - span, y + h - 1 - cy, x + w - span, y + h - cy, color);
        }
    }

    private static void fillRoundedRect(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        if ((color >>> 24) == 0) return;
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int cy = 0; cy < r; cy++) {
            int cx = (int) Math.round(Math.sqrt(r * r - (r - cy) * (r - cy)));
            int span = r - cx;
            g.fill(x + span, y + cy, x + r, y + cy + 1, color);
            g.fill(x + w - r, y + cy, x + w - span, y + cy + 1, color);
            g.fill(x + span, y + h - 1 - cy, x + r, y + h - cy, color);
            g.fill(x + w - r, y + h - 1 - cy, x + w - span, y + h - cy, color);
        }
    }
}
