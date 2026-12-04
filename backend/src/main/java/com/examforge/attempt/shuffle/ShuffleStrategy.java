package com.examforge.attempt.shuffle;

import java.util.List;

/** GoF Strategy for ordering exam questions or answer options for a student attempt. */
public interface ShuffleStrategy {

    <T> List<T> order(List<T> items, long seed);
}
