package io.github.dbuedenbender.radiotrail.location;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class WinTimeTest {

    private static final long EPOCH_TICKS = 116_444_736_000_000_000L;

    @Test
    void unixEpoch() {
        assertEquals(Instant.EPOCH, WinTime.fromFileTime(EPOCH_TICKS));
    }

    @Test
    void ticksAreHundredNanoseconds() {
        assertEquals(Instant.ofEpochSecond(1, 500), WinTime.fromFileTime(EPOCH_TICKS + 10_000_005));
    }

    @Test
    void realTimestampRoundTrip() {
        Instant expected = Instant.parse("2026-10-28T08:32:42.183Z");
        long ticks = expected.toEpochMilli() * 10_000 + EPOCH_TICKS;
        assertEquals(expected, WinTime.fromFileTime(ticks));
    }

    @Test
    void timesBefore1970AreRoundedCorrectly() {
        assertEquals(Instant.parse("1969-12-31T23:59:59.9999999Z"), WinTime.fromFileTime(EPOCH_TICKS - 1));
    }
}
