package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.client.BattleHistory;
import com.ktkps.tobattle.client.animation.BattleAnimator;
import com.ktkps.tobattle.core.Battle;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Read-only adapter for existing widgets. Removed when stage 4 switches them to immutable frames.
 * Owns no cards, animation queue, display cursor or transforms; new subsystems never depend on it. */
public final class BattlePresentation {
    private final BattleAnimator animator;
    public BattlePresentation(BattleAnimator animator) { this.animator = animator; }
    public UUID viewer() { return animator.viewer(); }
    public Battle.View view() { return animator.view(); }
    public Collection<BattleAnimator.Card> cards() { return animator.cards(); }
    public BattleAnimator.Card card(long id) { return animator.card(id); }
    public List<BattleHistory.Entry> actionHistory() { return animator.actionHistory(); }
    public boolean busy() { return animator.busy(); }
    public float turnBanner() { return animator.turnBanner(); }
    public List<BattleAnimator.Card> hand(boolean own) { return animator.hand(own); }
    public List<BattleAnimator.Card> visibleCards() { return animator.visibleCards(); }
}
