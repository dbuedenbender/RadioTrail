package io.github.dbuedenbender.radiotrail.ui.present;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Counts entries per category, split into strong and weak signal, for bar lists. */
public final class Categories {

    private Categories() {
    }

    /**
     * @param category     category per entry (e.g. type or manufacturer)
     * @param signal       signal per entry in dBm
     * @param strongDbm    from this value on the signal counts as strong
     * @param max          at most this many categories; the rest is combined under {@code otherLabel}
     * @return category → {strong, weak}, most frequent first (alphabetical on ties)
     */
    public static <T> Map<String, int[]> count(List<T> items, Function<T, String> category, ToIntFunction<T> signal,
            int strongDbm, int max, String otherLabel) {
        Map<String, int[]> counts = new HashMap<>();
        for (T item : items) {
            counts.computeIfAbsent(category.apply(item), k -> new int[2])[signal.applyAsInt(item) >= strongDbm ? 0 : 1]++;
        }
        List<Map.Entry<String, int[]>> sorted = counts.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[0] + e.getValue()[1])
                        .reversed().thenComparing(Map.Entry::getKey))
                .toList();
        Map<String, int[]> shown = new LinkedHashMap<>();
        for (int i = 0; i < sorted.size(); i++) {
            if (i < max - 1 || sorted.size() == max) {
                shown.put(sorted.get(i).getKey(), sorted.get(i).getValue());
            } else {
                int[] other = shown.computeIfAbsent(otherLabel, k -> new int[2]);
                other[0] += sorted.get(i).getValue()[0];
                other[1] += sorted.get(i).getValue()[1];
            }
        }
        return shown;
    }
}
