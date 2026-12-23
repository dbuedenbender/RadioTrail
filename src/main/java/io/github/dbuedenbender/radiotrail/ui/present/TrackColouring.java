package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.track.Sample;

import java.util.List;

/** What the colour of the track on the map stands for. The colours themselves are defined in map.html. */
public enum TrackColouring {

    /** Accuracy in m. */
    ACCURACY,
    /** Signal of the Wi-Fi connection in dBm. */
    SIGNAL;

    /** Value of a sample, NaN if unknown. */
    double value(Sample sample) {
        return this == SIGNAL ? sample.wifiRssi() : sample.fix().errorRadiusMeters();
    }

    /** False if none of the samples has a value, e.g. in a file from a program that does not know it. */
    public boolean knownIn(List<Sample> samples) {
        return samples.stream().anyMatch(s -> !Double.isNaN(value(s)));
    }

    /** Approximate position of a value on the colour scale from 0 (red) to 1 (green), -1 if unknown (grey). */
    double scale(double value) {
        if (Double.isNaN(value)) {
            return -1;
        }
        double position = this == SIGNAL ? (value + 80) / 30 : 1 - Math.log(Math.max(2, value) / 2) / Math.log(25);
        return Math.clamp(position, 0.0, 1.0);
    }
}
