package com.ktkps.tobattle.core;

import java.util.ArrayList;
import java.util.List;

/** Copyable SplitMix64 stream. Only accepted rule operations consume it; previews never do. */
final class BattleRandom {
    record Decision(long sequence, String operation, List<ProgramData.Reference> selected, List<Object> values) {
        Decision { selected = List.copyOf(selected); values = List.copyOf(values); }
    }
    private final BattleState state;
    private final EffectRuntime.Work work;
    BattleRandom(BattleState state, EffectRuntime.Work work) { this.state = state; this.work = work; }
    private long next() {
        work.step(); long z = state.randomState += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
    int index(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("Random bound must be positive");
        long bits, value;
        do { bits = next() >>> 1; value = bits % bound; } while (bits - value + bound - 1 < 0);
        return (int) value;
    }
    /** Fisher–Yates on a private copy; preserves duplicate entries and never changes content lists. */
    <T> List<T> shuffled(List<T> input){
        List<T> result=new ArrayList<>(input);
        for(int i=result.size()-1;i>0;i--)java.util.Collections.swap(result,i,index(i+1));
        return result;
    }
    List<ProgramData.Reference> sample(List<ProgramData.Reference> choices, int count, boolean replacement) {
        var selected = samplePool(choices,count,replacement);
        remember("sample",selected); return selected;
    }
    List<Object> sampleValues(List<Object> choices,int count,boolean replacement) {
        for(var value:choices) {
            work.step(); if (!(value instanceof Integer || value instanceof Boolean || value instanceof String text && text.length()<=128))
                throw new IllegalArgumentException("Random values require integers, booleans or short strings");
        }
        var selected = samplePool(choices,count,replacement);
        remember(new Decision(++state.randomSequence,"sample_values",List.of(),selected)); return selected;
    }
    private <T> List<T> samplePool(List<T> choices,int count,boolean replacement) {
        if (count < 0 || count > 2048 || choices.size() > 2048 || new java.util.HashSet<>(choices).size()!=choices.size()) throw new IllegalArgumentException("Invalid random sample");
        List<T> pool = new ArrayList<>(choices), selected = new ArrayList<>();
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            int at = index(pool.size()); selected.add(pool.get(at)); if (!replacement) pool.remove(at);
        }
        return List.copyOf(selected);
    }
    void remember(String operation, List<ProgramData.Reference> selected) {
        remember(new Decision(++state.randomSequence,operation,selected,List.of()));
    }
    private void remember(Decision decision) {
        state.randomHistory.add(decision);
        state.randomHistoryWeight += ProgramData.weight(decision.selected()) + ProgramData.weight(decision.values());
        while (state.randomHistory.size() > 256 || state.randomHistoryWeight > 2_097_152)
        { var expired=state.randomHistory.removeFirst(); state.randomHistoryWeight -= ProgramData.weight(expired.selected())+ProgramData.weight(expired.values()); }
    }
}
