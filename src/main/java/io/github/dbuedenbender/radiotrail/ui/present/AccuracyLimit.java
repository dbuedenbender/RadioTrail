package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.events.EventSettings;

/** The accuracy limit for events as whole metres, the way it is entered. */
public final class AccuracyLimit {

    public static final int MIN = (int) EventSettings.MIN_ACCURACY_LIMIT_METERS;
    public static final int MAX = (int) EventSettings.MAX_ACCURACY_LIMIT_METERS;

    private AccuracyLimit() {
    }

    /** Whole metres for a stored limit. */
    public static int of(double meters) {
        return Math.clamp(Math.round(meters), MIN, MAX);
    }

    /** The entered number within the allowed range; the previous value if it is not a number. */
    public static int parse(String input, int previous) {
        try {
            return Math.clamp(Long.parseLong(input.strip()), MIN, MAX);
        } catch (NumberFormatException e) {
            return previous;
        }
    }
}
