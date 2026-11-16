package com.ktkps.tobattle.core;

import java.util.Objects;
import java.util.UUID;

/** Recipient-specific committed result. Only public facts and inert presentation metadata; no executable content or unfiltered state. */
public record BattleChange(long sequence, long root, Trace action, long group, Kind kind,
                           CardDelta card, Battle.CardView source, Health health, ResourceDelta resource,
                           ChoiceDelta choice, Turn turn, Outcome outcome, String cause) {
    public enum Kind { ACTION_STARTED, ACTION_FINISHED, CARD_CREATED, CARD_MOVED, CARD_UPDATED,
        CARD_REVEALED, CARD_VISIBILITY_CHANGED, CARD_ENTERED_BOARD, CARD_DRAWN, CARD_BURNED, CARD_DEPARTED, CARD_CHANGED,
        CARD_RECALCULATED, WEAPON_WORN, CARD_RETURNED, CARD_POSITIONED,
        HERO_REPLACED, CREATURE_DIED, BUILDING_UPGRADED, DEMOLITION_CHANGED, DAMAGE_APPLIED, HEALTH_RESTORED, RESOURCE_CHANGED,
        FATIGUE, OPENING_READY, STAGE_CHANGED, CHOICE_OPENED, CHOICE_CLOSED, BATTLE_FINISHED, EXECUTION_FAILED }
    public enum ActionKind { PLAY, SACRIFICE, ATTACK, EFFECT }
    public record Trace(long id, long parent, long root, ActionKind kind, UUID actor, long source, long target, long execution,CardSide side,CardSide incoming) {
        public Trace(long id,long parent,long root,ActionKind kind,UUID actor,long source,long target,long execution){this(id,parent,root,kind,actor,source,target,execution,null,null);}
        public Trace { if (id <= 0 || parent < 0 || root < 0 || source <= 0 || target < 0 || execution < 0) throw new IllegalArgumentException("Invalid action trace"); Objects.requireNonNull(kind); Objects.requireNonNull(actor); }
    }
    public record CardDelta(Battle.CardView before, Battle.CardView after) {
        public CardDelta {
            if (before == null && after == null || before != null && after != null && before.id() != after.id()) throw new IllegalArgumentException("Invalid card change");
        }
        public long id() { return after == null ? before.id() : after.id(); }
        public Battle.CardView portrait() { return after != null && after.face() != null ? after : before != null ? before : after; }
    }
    public record Health(int before,int after,int amount,DamageType damageType,EffectVisual visual){
        public Health(int before,int after,int amount,DamageType damageType){this(before,after,amount,damageType,null);}
        public Health(int before,int after,int amount){this(before,after,amount,null);}
        public boolean fatal(){return after<=0;}
    }
    public record ResourceDelta(UUID participant, EffectRuntime.Resource resource, String token, int before, int after) {
        public ResourceDelta { Objects.requireNonNull(participant); Objects.requireNonNull(resource); }
    }
    public record Turn(Battle.Stage before, Battle.Stage after, long number, UUID active) {
        public Turn { Objects.requireNonNull(before); Objects.requireNonNull(after); Objects.requireNonNull(active); }
    }
    public record ChoiceDelta(Battle.ChoiceView before, Battle.ChoiceView after) {
        public ChoiceDelta { if (before == null && after == null) throw new IllegalArgumentException("Missing choice delta"); }
    }
    public record Outcome(UUID winner, boolean draw, String reason) { public Outcome { Objects.requireNonNull(reason); } }
    public BattleChange {
        if (sequence <= 0 || root < 0 || group < 0) throw new IllegalArgumentException("Invalid change order");
        Objects.requireNonNull(kind); Objects.requireNonNull(cause);
        if ((kind == Kind.ACTION_STARTED || kind == Kind.ACTION_FINISHED) && action == null) throw new IllegalArgumentException("Missing action");
        if ((kind == Kind.DAMAGE_APPLIED || kind == Kind.HEALTH_RESTORED || kind == Kind.CARD_CHANGED) && (health == null || card == null)) throw new IllegalArgumentException("Missing health change");
        if (kind == Kind.FATIGUE && (health == null || health.amount() <= 0 || card == null)) throw new IllegalArgumentException("Invalid fatigue");
        if(kind==Kind.DAMAGE_APPLIED&&health.damageType()==null)throw new IllegalArgumentException("Missing damage type");
        if ((kind == Kind.DAMAGE_APPLIED || kind == Kind.HEALTH_RESTORED) && health.amount() < 0) throw new IllegalArgumentException("Invalid health amount");
        if (kind == Kind.RESOURCE_CHANGED && resource == null || kind == Kind.STAGE_CHANGED && turn == null
                || kind == Kind.BATTLE_FINISHED && outcome == null) throw new IllegalArgumentException("Missing change payload");
        if ((kind == Kind.CHOICE_OPENED || kind == Kind.CHOICE_CLOSED) && choice == null) throw new IllegalArgumentException("Missing choice delta");
        if (switch (kind) {
            case CARD_CREATED, CARD_MOVED, CARD_UPDATED, CARD_REVEALED, CARD_VISIBILITY_CHANGED, CARD_ENTERED_BOARD, CARD_DRAWN,
                CARD_BURNED, CARD_DEPARTED, CARD_RECALCULATED, CARD_RETURNED, CARD_POSITIONED,
                HERO_REPLACED, CREATURE_DIED, BUILDING_UPGRADED, DEMOLITION_CHANGED -> card == null;
            default -> false;
        }) throw new IllegalArgumentException("Missing card delta");
    }
}
