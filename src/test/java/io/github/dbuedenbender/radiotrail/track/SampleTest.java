package io.github.dbuedenbender.radiotrail.track;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dbuedenbender.radiotrail.location.TestFixes;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SampleTest {

    private static final Instant RECEIVED = Instant.parse("2026-10-28T08:00:05Z");

    @Test
    void timeIsTakenFromTheSensor() {
        Instant measured = Instant.parse("2026-10-28T08:00:02Z");
        Sample sample = new Sample(RECEIVED, TestFixes.at(50, 8, 5, measured), 0, 0, 3, -60);
        assertEquals(measured, sample.time());
    }

    @Test
    void timeFallsBackToReceptionTime() {
        Sample sample = new Sample(RECEIVED, TestFixes.at(50, 8, 5, null), 0, 0, 3, -60);
        assertEquals(RECEIVED, sample.time());
    }
}
