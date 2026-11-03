package com.ktkps.tobattle.collection;

import java.util.*;

/** Assignment policy independent of Minecraft entities and persistence. Values and strength share 1..100. */
public final class MobDeckSelection {
    public enum Temperament { PEACEFUL, NEUTRAL, HOSTILE }
    public record Candidate(String id, int value) {
        public Candidate {
            com.ktkps.tobattle.core.CardDefinition.requireId(id);
            if (value < 1 || value > 100) throw new IllegalArgumentException("Deck value must be 1..100");
        }
    }
    private MobDeckSelection() {}

    public static double strength(Temperament temperament, double health, double damage) {
        if (!Double.isFinite(health) || health <= 0 || !Double.isFinite(damage) || damage < 0)
            throw new IllegalArgumentException("Invalid base mob attributes");
        double disposition = switch (temperament) { case PEACEFUL -> 5; case NEUTRAL -> 25; case HOSTILE -> 45; };
        return Math.clamp(disposition + 20 * Math.log1p(health / 20) + 15 * Math.log1p(damage / 4), 1, 100);
    }

    /** A Gaussian around the species' strength: nearby values dominate, all legal values remain possible. */
    public static double weight(double strength, int value) {
        if (!Double.isFinite(strength) || strength < 1 || strength > 100 || value < 1 || value > 100)
            throw new IllegalArgumentException("Strength and value must be 1..100");
        double distance = (value - strength) / 20;
        return Math.exp(-.5 * distance * distance);
    }

    public static Optional<String> choose(double strength, Collection<Candidate> candidates, double draw) {
        if (!Double.isFinite(draw) || draw < 0 || draw >= 1) throw new IllegalArgumentException("Invalid random sample");
        var ordered = candidates.stream().sorted(Comparator.comparing(Candidate::id)).toList();
        double total = ordered.stream().mapToDouble(candidate -> weight(strength, candidate.value())).sum();
        double remaining = draw * total;
        for (var candidate : ordered) {
            remaining -= weight(strength, candidate.value());
            if (remaining < 0) return Optional.of(candidate.id());
        }
        return ordered.isEmpty() ? Optional.empty() : Optional.of(ordered.getLast().id());
    }
}
