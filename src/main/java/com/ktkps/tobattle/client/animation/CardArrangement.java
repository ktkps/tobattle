package com.ktkps.tobattle.client.animation;

import com.ktkps.tobattle.client.ClientBattleState;
import com.ktkps.tobattle.client.table.BattleLayout;
import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BoardGeometry;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Layout targets, independent of animation progress and confirmed gameplay mutations. */
public final class CardArrangement {
    private final ClientBattleState model;
    private final UUID viewer;
    private BattleLayout layout = new BattleLayout(640, 360);
    private int hover = -1;
    private boolean opening;
    public void opening(boolean value){opening=value;}
    public CardArrangement(ClientBattleState model, UUID viewer) { this.model = model; this.viewer = viewer; }
    public void configure(BattleLayout layout, int hover) { this.layout = layout; this.hover = hover; }
    public void resize(BattleLayout layout) {this.layout=layout;}
    public BattleLayout layout() { return layout; }
    public boolean reversed() { return model.displayedView() != null && model.displayedView().reversed(); }
    public List<Battle.CardView> hand(boolean own) {
        return model.cards().values().stream().map(ClientBattleState.CardObject::displayed)
                .filter(card -> card != null && card.zone() == Battle.Zone.HAND && card.controller().equals(viewer) == own)
                .sorted(Comparator.comparingLong(Battle.CardView::zoneOrder)).toList();
    }
    public BattleLayout.Point target(Battle.CardView card) {
        boolean own = card.controller().equals(viewer);
        var hero=com.ktkps.tobattle.client.table.WeaponAttachment.hero(card,model.cards().values().stream()
                .map(ClientBattleState.CardObject::displayed).filter(java.util.Objects::nonNull).toList());
        if(hero!=null&&hero.pose()!=null){
            var point=layout.board(hero.pose(),reversed());
            var anchor=com.ktkps.tobattle.client.table.WeaponAttachment.geometry(new com.ktkps.tobattle.client.table.BattleFrame.Geometry(
                    point.x(),point.y(),point.angle(),layout.cardWidth,layout.cardHeight),!own);
            return new BattleLayout.Point(anchor.x(),anchor.y(),anchor.angle());
        }
        if (card.zone() == Battle.Zone.PLAY_AREA && card.pose() != null) return layout.board(card.pose(), reversed());
        if (card.zone() == Battle.Zone.HAND) {
            var hand = hand(own); int index = 0;
            while (index < hand.size() && hand.get(index).id() != card.id()) index++;
            return own && opening?layout.openingHand(index,hand.size()):layout.hand(Math.min(index, Math.max(0, hand.size() - 1)), hand.size(), own, own ? hover : -1);
        }
        return layout.pile(card.zone(), own);
    }
    public BattleLayout.Point origin(Battle.CardView before) {
        if (before.zone() == Battle.Zone.PLAY_AREA && before.pose() != null) return layout.board(before.pose(), reversed());
        if (before.zone() == Battle.Zone.HAND) {
            boolean own = before.controller().equals(viewer);
            var others = hand(own).stream().filter(card -> card.id() != before.id()).toList(); int index = 0;
            while (index < others.size() && others.get(index).zoneOrder() < before.zoneOrder()) index++;
            return own && opening?layout.openingHand(index,others.size()+1):layout.hand(index, others.size() + 1, own, own ? hover : -1);
        }
        return layout.pile(before.zone(), before.controller().equals(viewer));
    }
    public BoardGeometry.Pose canonical(BattleLayout.Point point) {
        return layout.unproject(point.x(), point.y(), point.angle(), reversed());
    }
}
