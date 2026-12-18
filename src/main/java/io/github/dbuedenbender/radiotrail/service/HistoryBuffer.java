package io.github.dbuedenbender.radiotrail.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Thread-safe bounded history shared by the polling services and the positioning service. */
public final class HistoryBuffer<T> {

    private final int maxSize;
    private final Deque<T> values = new ArrayDeque<>();

    public HistoryBuffer(int maxSize) {
        if (maxSize <= 0) {
            throw new IllegalArgumentException("maxSize must be positive: " + maxSize);
        }
        this.maxSize = maxSize;
    }

    public synchronized void add(T value) {
        values.addLast(value);
        while (values.size() > maxSize) {
            values.removeFirst();
        }
    }

    /** Copy of the values, oldest first. */
    public synchronized List<T> snapshot() {
        return new ArrayList<>(values);
    }

    public synchronized void clear() {
        values.clear();
    }

    public synchronized int size() {
        return values.size();
    }
}
