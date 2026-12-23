package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.Text;

/** What the continuous recording to disk is doing, for the overview and the status bar. */
public enum RecordingState {

    OFF(Text.of("rec.state.off")),
    /** Switched on, but nothing has been measured since then, so there is no file yet. */
    WAITING(Text.of("rec.state.waiting")),
    RECORDING(Text.of("rec.state.recording")),
    /** Entries are waiting for the disk, possibly even after switching off. */
    INTERRUPTED(Text.of("rec.state.interrupted"));

    private final Text label;

    RecordingState(Text label) {
        this.label = label;
    }

    public static RecordingState of(boolean enabled, boolean hasFile, boolean hasError) {
        if (hasError) {
            return INTERRUPTED;
        }
        if (!enabled) {
            return OFF;
        }
        return hasFile ? RECORDING : WAITING;
    }

    public Text label() {
        return label;
    }

    /** @param error see {@link io.github.dbuedenbender.radiotrail.track.TrackRecorder#error()}, may be null */
    public Text explanation(Text error) {
        return switch (this) {
            case OFF -> label;
            case WAITING -> Text.of("rec.indicator.tip.waiting");
            case RECORDING -> Text.of("rec.indicator.tip");
            case INTERRUPTED -> error == null ? label : Text.of("rec.indicator.tip.interrupted", error);
        };
    }
}
