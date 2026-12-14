package io.github.dbuedenbender.radiotrail.location;

import java.time.Instant;

/** Conversion of Windows timestamps (FILETIME / Windows.Foundation.DateTime). */
public final class WinTime {

    private static final long TICKS_PER_SECOND = 10_000_000L;
    /** 100 ns ticks between 1601-01-01 and 1970-01-01. */
    private static final long EPOCH_OFFSET = 116_444_736_000_000_000L;

    private WinTime() {
    }

    /** @param ticks 100 ns intervals since 1601-01-01 UTC */
    public static Instant fromFileTime(long ticks) {
        long unixTicks = ticks - EPOCH_OFFSET;
        return Instant.ofEpochSecond(Math.floorDiv(unixTicks, TICKS_PER_SECOND),
                Math.floorMod(unixTicks, TICKS_PER_SECOND) * 100);
    }
}
