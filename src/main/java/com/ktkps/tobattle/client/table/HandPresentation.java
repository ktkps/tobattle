package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.animation.BattleAnimator;
import java.util.List;

/** Stable hand picking. Animated card bounds never feed back into the hover decision. */
public final class HandPresentation {
    private long hovered;
    public void clear() { hovered = 0; }
    public int index(List<BattleAnimator.Card> hand) {
        for (int i = 0; i < hand.size(); i++) if (hand.get(i).id == hovered) return i;
        return -1;
    }
    public BattleAnimator.Card pick(BattleLayout layout, List<BattleAnimator.Card> hand, float x, float y) {
        if (hand.isEmpty()) { clear(); return null; }
        int previous = index(hand);
        // Once raised, the whole reading strip remains interactive while browsing adjacent slots.
        float top = previous < 0 ? layout.height - layout.cardHeight / 2 : layout.height - layout.cardHeight - 16;
        float first = layout.hand(0, hand.size(), true, -1).x();
        float last = layout.hand(hand.size() - 1, hand.size(), true, -1).x();
        if (y < top || y > layout.height + 2 || x < first - layout.cardWidth / 2 || x > last + layout.cardWidth / 2) {
            clear(); return null;
        }
        int chosen = hand.size() - 1;
        for (int i = 0; i < hand.size() - 1; i++) {
            float left = layout.hand(i, hand.size(), true, -1).x();
            float right = layout.hand(i + 1, hand.size(), true, -1).x();
            if (x < (left + right) / 2) { chosen = i; break; }
        }
        // Small hysteresis prevents a stationary pointer on a slot boundary from flickering.
        if (previous >= 0 && chosen != previous && Math.abs(chosen - previous) == 1) {
            float midpoint = (layout.hand(chosen, hand.size(), true, -1).x() + layout.hand(previous, hand.size(), true, -1).x()) / 2;
            if (Math.abs(x - midpoint) < 3) chosen = previous;
        }
        var card = hand.get(chosen); hovered = card.id; return card;
    }
}
