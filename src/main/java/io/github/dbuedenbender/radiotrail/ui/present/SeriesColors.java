package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Gives up to eight devices or access points a colour in the signal chart; all others are grey, because more colours
 * cannot be told apart. Each keeps its colour as long as it is shown, regardless of its rank.
 */
public final class SeriesColors {

    /** Order checked for colour vision deficiency on a white background. */
    static final List<String> PALETTE = List.of("#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17",
            "#6a4ce2", "#ec4647");
    public static final String GREY = "#b6c0cd";

    private final Map<Integer, Integer> slots = new HashMap<>();

    /** Assigns free colours: first to followed and named devices, then to the strongest. */
    public void update(List<BleContact> shown) {
        assign(shown.stream().sorted(Comparator.comparing((BleContact c) -> !c.watched())
                .thenComparing(c -> c.customName() == null).thenComparing(c -> -c.device().rssi())
                .thenComparing(BleContact::number)).map(BleContact::number).toList(), 0);
    }

    /**
     * @param shown  numbers of the shown lines, the most important first
     * @param always gets a colour in any case, if necessary that of the least important line; 0 = none
     */
    public void assign(List<Integer> shown, int always) {
        slots.keySet().retainAll(new HashSet<>(shown));
        if (always != 0 && !slots.containsKey(always) && free() < 0) {
            shown.reversed().stream().filter(slots::containsKey).findFirst()
                    .ifPresent(least -> slots.put(always, slots.remove(least)));
        }
        for (Integer number : shown) {
            int free = free();
            if (free < 0) {
                return;
            }
            slots.putIfAbsent(number, free);
        }
    }

    private int free() {
        for (int i = 0; i < PALETTE.size(); i++) {
            if (!slots.containsValue(i)) {
                return i;
            }
        }
        return -1;
    }

    public String color(int number) {
        Integer slot = slots.get(number);
        return slot == null ? GREY : PALETTE.get(slot);
    }
}
