package com.examforge.attempt.shuffle;

import java.util.List;

/** Preserves the teacher's original order when shuffling is disabled (ATT-10). */
public final class NoOpShuffleStrategy implements ShuffleStrategy {

    @Override
    public <T> List<T> order(List<T> items, long seed) {
        return items == null ? List.of() : List.copyOf(items);
    }
}
