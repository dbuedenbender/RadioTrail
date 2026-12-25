package io.github.dbuedenbender.radiotrail.bluetooth;

import java.time.Instant;

/** Smoothed signal strength of a contact at one scan pass. */
public record SignalPoint(Instant time, int rssi) {
}
