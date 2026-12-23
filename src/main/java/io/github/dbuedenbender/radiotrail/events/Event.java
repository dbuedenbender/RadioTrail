package io.github.dbuedenbender.radiotrail.events;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import java.time.Instant;

/** Something the user wants to notice while measuring. {@code problem} is false for the all-clear. */
public record Event(Instant time, Kind kind, boolean problem, Text message) {

    public enum Kind { FIX, ACCURACY, WIFI }
}
