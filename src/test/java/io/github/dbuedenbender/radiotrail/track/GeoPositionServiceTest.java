package io.github.dbuedenbender.radiotrail.track;

import io.github.dbuedenbender.radiotrail.location.Fix;
import io.github.dbuedenbender.radiotrail.location.PositionSource;
import io.github.dbuedenbender.radiotrail.location.TestFixes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class GeoPositionServiceTest {

    private static final Instant T1 = Instant.parse("2026-10-28T08:00:00Z");
    private static final Instant T2 = T1.plusSeconds(1);

    @Test
    void firstFixIsNew() {
        assertTrue(GeoPositionService.isNewFix(null, TestFixes.at(50, 8, 5, T1)));
    }

    @Test
    void sameObjectIsNotNew() {
        Fix fix = TestFixes.at(50, 8, 5, T1);
        assertFalse(GeoPositionService.isNewFix(fix, fix));
    }

    @Test
    void sameTimestampIsNotNew() {
        assertFalse(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, T1)));
    }

    @Test
    void newTimestampIsNew() {
        assertTrue(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, T2)));
    }

    @Test
    void missingTimestampCountsAsNew() {
        assertTrue(GeoPositionService.isNewFix(TestFixes.at(50, 8, 5, T1), TestFixes.at(50, 8, 5, null)));
    }
}
