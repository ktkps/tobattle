package com.ktkps.tobattle.client.table;

import com.ktkps.tobattle.core.Battle;
import com.ktkps.tobattle.network.BattleProtocol.Fact;
import java.util.*;
import java.util.function.LongFunction;

/** Historical knowledge captured from recipient-filtered facts, never reconstructed from the current deck. */
public final class BattleHistory {
    public enum Mark { BURN, DESTROYED, SACRIFICE }
    public record Impact(Battle.CardView card, int healthDelta, List<String> changes, Set<Mark> marks) {}
    public record Entry(String action, Battle.CardView source, int sourceHealthDelta, Set<Mark> marks, List<Impact> targets) {}
    private record Key(long root, long source) {}
    private static final class Target {
        Battle.CardView card;
        int healthDelta;
        final Set<String> changes = new LinkedHashSet<>();
        final Set<Mark> marks = EnumSet.noneOf(Mark.class);
        Target(Battle.CardView card) { this.card = card; }
        Impact snapshot() { return new Impact(card, healthDelta, List.copyOf(changes), Set.copyOf(marks)); }
    }
    private static final class Record {
        final Key key;
        final String action;
        Battle.CardView source;
        int sourceHealthDelta;
        final Set<Mark> marks = EnumSet.noneOf(Mark.class);
        final Map<Long, Target> targets = new LinkedHashMap<>();
        long defender;
        Record(Key key, String action, Battle.CardView source) { this.key = key; this.action = action; this.source = source; }
        Entry snapshot() { return new Entry(action, source, sourceHealthDelta, Set.copyOf(marks), targets.values().stream().map(Target::snapshot).toList()); }
    }
    private final Deque<Record> records = new ArrayDeque<>();
    private final Map<Key, Record> causes = new HashMap<>();
    private final Deque<Record> attacks = new ArrayDeque<>();
    public void clear() { records.clear(); causes.clear(); attacks.clear(); }
    public List<Entry> entries() { return records.stream().map(Record::snapshot).toList(); }
    private Record add(Key key, String action, Battle.CardView source) {
        var record = new Record(key, action, source); records.addFirst(record); causes.put(key, record);
        while (records.size() > 64) { var old = records.removeLast(); causes.remove(old.key, old); attacks.remove(old); }
        return record;
    }
    private Record cause(Fact fact, Battle.CardView target, String action) {
        var source = fact.source();
        // Retaliation belongs to the attack exchange; independently triggered effects keep their own source.
        var attack = attacks.peekFirst();
        if (attack != null && attack.key.root == fact.root() && source != null
                && (source.id() == attack.key.source || source.id() == attack.defender)) return attack;
        if (source == null) source = target;
        var key = new Key(fact.root(), source.id());
        var existing = causes.get(key);
        return existing == null ? add(key, action, source) : existing;
    }
    public void accept(Fact fact, LongFunction<Battle.CardView> previous) {
        String name = fact.name();
        if (name.equals("attack_finished")) {
            long id = number(fact, "attacker");
            attacks.removeIf(record -> record.key.root == fact.root() && record.key.source == id);
            return;
        }
        if (name.equals("attack_started")) {
            if (fact.source() == null) return;
            var record = add(new Key(fact.root(), fact.source().id()), "ATTACK", fact.source());
            record.defender = number(fact, "target");
            var target = previous.apply(record.defender);
            if (target != null) record.targets.put(target.id(), new Target(target));
            attacks.addFirst(record); return;
        }
        if (name.equals("card_played")) {
            if (fact.source() != null) add(new Key(fact.root(), fact.source().id()), "PLAY", fact.source());
            return;
        }
        var card = fact.card(); if (card == null) return;
        // The play announcement precedes board entry. Only an actual authorized reveal may fill its portrait.
        if (card.face() != null && (name.equals("card_entered_board") || name.equals("card_revealed"))) {
            var record = causes.get(new Key(fact.root(), card.id()));
            if (record != null && record.source.face() == null) record.source = card;
        }
        Mark mark = name.equals("card_burned") ? fact.values().getOrDefault("cause", "").equals("SACRIFICE") ? Mark.SACRIFICE : Mark.BURN
                : name.equals("card_departed") && "VOID".equals(fact.values().get("to")) ? Mark.DESTROYED
                : name.equals("card_departed") && "ASH".equals(fact.values().get("to")) ? Mark.BURN : null;
        int delta = name.equals("damage_applied") ? -(int)number(fact, "amount")
                : name.equals("health_restored") ? (int)number(fact, "amount") : 0;
        boolean health = name.equals("damage_applied") || name.equals("health_restored");
        var changes = new ArrayList<String>();
        if (card.face() != null && (name.equals("card_recalculated") || name.equals("card_changed") || name.equals("weapon_worn"))) {
            var before = previous.apply(card.id());
            if (before != null && before.face() != null) {
                diff(changes, "Стоимость", before.face().cost(), card.face().cost());
                var a = before.visibleStats(); var b = card.visibleStats();
                if (a != null && b != null) {
                    diff(changes, "Атака", a.attack(), b.attack());
                    diff(changes, "Здоровье", a.health(), b.health());
                    diff(changes, "Макс. здоровье", a.maximumHealth(), b.maximumHealth());
                    diff(changes, "Прочность", a.durability(), b.durability());
                    if (a.attackAllowed() != b.attackAllowed()) changes.add(b.attackAllowed() ? "Атака разрешена" : "Атака запрещена");
                    if (a.entryAttackAllowed() != b.entryAttackAllowed()) changes.add(b.entryAttackAllowed() ? "Атака в ход призыва разрешена" : "Атака в ход призыва запрещена");
                    diff(changes, "Приоритет цели", a.targetPriority(), b.targetPriority());
                    if (a.type() != b.type()) changes.add("Тип карты изменён");
                }
                if (!before.face().name().equals(card.face().name())) changes.add("Карта изменена");
                if (!before.face().description().equals(card.face().description())) changes.add("Текст карты изменён");
            }
        }
        if (mark == null && !health && changes.isEmpty()) return;
        var record = cause(fact, card, mark == null ? "CHANGE" : mark.name());
        if (record.source.id() == card.id()) {
            // A card changing itself is still one historical object, including entry abilities and retaliation.
            if (card.face() != null) { record.source = card; record.sourceHealthDelta += delta; }
            if (mark != null) record.marks.add(mark);
        } else {
            var target = record.targets.computeIfAbsent(card.id(), ignored -> new Target(card));
            target.card = card;
            if (card.face() != null) { target.healthDelta += delta; target.changes.addAll(changes); }
            if (mark != null) target.marks.add(mark);
        }
    }
    private static void diff(List<String> changes, String label, int before, int after) {
        if (before != after) changes.add(label + ": " + before + " → " + after);
    }
    private static long number(Fact fact, String key) {
        try { return Long.parseLong(fact.values().getOrDefault(key, "0")); } catch (NumberFormatException ignored) { return 0; }
    }
}
