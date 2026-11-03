package com.ktkps.tobattle.core;

import java.util.*;
import java.util.stream.IntStream;

/** Test-only input arrangement using the production shuffle, so scenario hands remain explicit. */
public final class OpeningTestDecks {
    public record Pair(List<String> first, List<String> second) {}
    public static Pair prepare(List<String> first, List<String> second, long seed) {
        BattleState state = new BattleState(); state.randomSeed = state.randomState = seed;
        BattleRandom random = new BattleRandom(state, new EffectRuntime.Work());
        return new Pair(arrange(first, random), arrange(second, random));
    }
    private static List<String> arrange(List<String> expected, BattleRandom random) {
        var permutation = random.shuffled(IntStream.range(0, expected.size()).boxed().toList());
        List<String> input = new ArrayList<>(Collections.nCopies(expected.size(), ""));
        for (int index = 0; index < expected.size(); index++) input.set(permutation.get(index), expected.get(index));
        return List.copyOf(input);
    }
}
