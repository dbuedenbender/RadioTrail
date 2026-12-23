package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import org.junit.jupiter.api.Test;

class RecordingStateTest {

    @Test
    void followsSwitchAndFile() {
        assertEquals(RecordingState.OFF, RecordingState.of(false, false, false));
        assertEquals(RecordingState.OFF, RecordingState.of(false, true, false));
        assertEquals(RecordingState.WAITING, RecordingState.of(true, false, false));
        assertEquals(RecordingState.RECORDING, RecordingState.of(true, true, false));
    }

    /** The status bar must not claim that positions are written while they are not. */
    @Test
    void explanationFitsTheState() {
        Text error = Text.of("recorder.error", Text.literal("disk full"));
        assertEquals(Text.of("rec.indicator.tip"), RecordingState.RECORDING.explanation(null));
        assertEquals(Text.of("rec.indicator.tip.waiting"), RecordingState.WAITING.explanation(null));
        assertTrue(I18n.t(RecordingState.INTERRUPTED.explanation(error)).contains("disk full"));
        assertEquals(RecordingState.INTERRUPTED.label(), RecordingState.INTERRUPTED.explanation(null));
    }

    @Test
    void errorIsShownEvenAfterSwitchingOff() {
        assertEquals(RecordingState.INTERRUPTED, RecordingState.of(true, true, true));
        assertEquals(RecordingState.INTERRUPTED, RecordingState.of(false, false, true));
    }
}
