package com.ktkps.tobattle.client;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.core.BattleChange;
import java.util.*;

/** Historical knowledge captured from recipient-filtered facts, never reconstructed from the current deck. */
public final class BattleHistory {
    public enum Mark { BURN, DESTROYED, SACRIFICE }
    public record Impact(Battle.CardView card, long healthDelta, List<String> changes, Set<Mark> marks) {}
    public record Entry(long id, long parent, UUID actor, String action, Battle.CardView source, long sourceHealthDelta, Set<Mark> marks, List<Impact> targets) {}
    private static final class Target {
        Battle.CardView card;
        long healthDelta;
        final Set<String> changes = new LinkedHashSet<>();
        final Set<Mark> marks = EnumSet.noneOf(Mark.class);
        Target(Battle.CardView card) { this.card = card; }
        Impact snapshot() { return new Impact(card, healthDelta, List.copyOf(changes), Set.copyOf(marks)); }
    }
    private static final class Record {
        final long action;
        final long parent;
        final UUID actor;
        final String kind;
        final Target source;
        final Map<Long, Target> targets = new LinkedHashMap<>();
        Record(long action, long parent, UUID actor, String kind, Battle.CardView source) { this.action = action; this.parent = parent; this.actor = actor; this.kind = kind; this.source = new Target(source); }
        Entry snapshot() { return new Entry(action, parent, actor, kind, source.card, source.healthDelta, Set.copyOf(source.marks), targets.values().stream().map(Target::snapshot).toList()); }
    }
    private final Deque<Record> records = new ArrayDeque<>();
    private final Map<Long, Record> actions = new HashMap<>();
    private final Map<Long,Record> plays=new HashMap<>();
    public void clear() { records.clear(); actions.clear();plays.clear(); }
    public List<Entry> entries() { return records.stream().map(Record::snapshot).toList(); }
    private Record add(long id, long parent, UUID actor, String kind, Battle.CardView source) {
        var record = new Record(id, parent, actor, kind, source); records.addFirst(record); actions.put(id, record);
        while (records.size() > 64) { var old = records.removeLast(); actions.remove(old.action, old);plays.values().removeIf(play -> play==old); }
        return record;
    }
    public void accept(BattleChange change) {
        var trace = change.action();
        long action = trace == null ? -change.sequence() : trace.id();
        var record = actions.get(action);
        if (change.kind() == BattleChange.Kind.ACTION_STARTED) {
            if (trace.kind() != BattleChange.ActionKind.EFFECT && change.source() != null) {
                var added=add(action, trace.parent(), trace.actor(), trace.kind().name(), change.source());
                if(trace.kind()==BattleChange.ActionKind.PLAY)plays.put(change.source().id(),added);
            }
            return;
        }
        if (change.card() == null) return;
        var delta = change.card(); var card = delta.portrait();
        var before = delta.before(); var after = delta.after();
        // Genuine card changes come from server snapshots, independently of the display cursor.
        boolean stats = before != null && after != null && before.face() != null && after.face() != null
                && (!sameStats(before.visibleStats(), after.visibleStats()) || !sameFace(before.face(),after.face()));
        boolean moved = change.kind() == BattleChange.Kind.CARD_MOVED && before != null && after != null && before.zone() != after.zone();
        boolean health = change.kind() == BattleChange.Kind.DAMAGE_APPLIED || change.kind() == BattleChange.Kind.HEALTH_RESTORED || change.kind() == BattleChange.Kind.CARD_CHANGED;
        Mark mark = moved && after.zone() == Battle.Zone.ASH ? change.cause().equals("SACRIFICE") ? Mark.SACRIFICE : Mark.BURN
                : moved && after.zone() == Battle.Zone.VOID ? Mark.DESTROYED : null;
        if(moved && before.zone()==Battle.Zone.PLAY_AREA && after.zone()!=Battle.Zone.PLAY_AREA){
            var played=plays.remove(card.id());
            // Automatic end-of-life enriches this play's entry; another card's action keeps its own entry.
            if(played!=null && change.cause().equals("TURN_CLEANUP")){
                if(mark!=null)played.source.marks.add(mark);
                if(card.face()!=null)played.source.card=playPortrait(card,played.source.card);
                return;
            }
        }
        if (record != null && record.source.card.id() == card.id() && after != null && after.face() != null) record.source.card = record.kind.equals("PLAY")?playPortrait(after,record.source.card):after;
        if (!stats && !health && !moved && change.kind() != BattleChange.Kind.CARD_CREATED) return;
        if (record == null) {
            if (trace == null && mark == null && !health && !stats) return;
            var source = change.source() == null ? card : change.source();
            record = add(action, trace == null ? 0 : trace.parent(), trace == null ? source.controller() : trace.actor(), trace == null ? "CHANGE" : trace.kind().name(), source);
        }
        var target = record.source.card.id() == card.id() ? record.source : record.targets.computeIfAbsent(card.id(), ignored -> new Target(card));
        target.card = target==record.source && record.kind.equals("PLAY")?playPortrait(card,target.card):card;
        if (mark != null) target.marks.add(mark);
        if (health && card.face() != null) target.healthDelta += change.kind() == BattleChange.Kind.DAMAGE_APPLIED
                ? -change.health().amount() : change.kind() == BattleChange.Kind.HEALTH_RESTORED ? change.health().amount() : change.health().after() - change.health().before();
    }
    /** Preserve the paid portrait price in an immutable historical play, while recording later stats. */
    private static Battle.CardView playPortrait(Battle.CardView current,Battle.CardView original){
        if(current.face()==null || original.face()==null)return current;
        var face=current.face();var baseline=face.printed();
        var printed=new Battle.PrintedNumbers(original.face().printed().cost(),baseline.attack(),baseline.health(),baseline.durability());
        var frozen=new Battle.Face(face.name(),face.description(),face.cost(),face.art(),face.keywords(),printed,original.face().displayCost());
        return new Battle.CardView(current.id(),current.controller(),current.zone(),current.visibleDefinition(),current.visibleStats(),current.pose(),frozen,current.attackTarget(),current.zoneOrder(),current.slot());
    }
    private static boolean sameFace(Battle.Face a,Battle.Face b){
        return a==null?b==null:b!=null && a.name().equals(b.name()) && a.description().equals(b.description())
                && a.displayCost()==b.displayCost() && a.art().equals(b.art()) && a.keywords().equals(b.keywords()) && a.printed().equals(b.printed());
    }
    private static boolean sameStats(Battle.Stats a, Battle.Stats b) {
        return a == null ? b == null : b != null && a.type() == b.type() && a.attack() == b.attack()
                && a.health() == b.health() && a.maximumHealth() == b.maximumHealth() && a.durability() == b.durability()
                && a.attackAllowed() == b.attackAllowed() && a.entryAttackAllowed() == b.entryAttackAllowed() && a.targetPriority() == b.targetPriority()
                && a.level()==b.level() && a.tags().equals(b.tags());
    }
}
