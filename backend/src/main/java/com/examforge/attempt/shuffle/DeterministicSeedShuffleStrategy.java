package com.examforge.attempt.shuffle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Deterministic PRNG shuffle strategy guaranteeing identical order for the same seed (ATT-09). */
public final class DeterministicSeedShuffleStrategy implements ShuffleStrategy {

    @Override
    public <T> List<T> order(List<T> items, long seed) {
        if (items == null || items.size() <= 1) {
            return items == null ? List.of() : List.copyOf(items);
        }
        List<T> copy = new ArrayList<>(items);
        Collections.shuffle(copy, new Random(seed));
        return List.copyOf(copy);
    }
}
