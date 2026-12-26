package io.github.dbuedenbender.radiotrail.ui.present;

import java.util.ArrayList;
import java.util.List;

/**
 * Which frequencies a Wi-Fi channel really occupies. In the 5 and 6 GHz bands wide channels are fixed blocks, so the
 * primary channel and the width are enough; where they are not, the result says so.
 */
public final class ChannelGrid {

    public enum Band {
        GHZ_24, GHZ_5, GHZ_6;

        /** null outside the three bands of home and office networks. */
        static Band of(int frequencyMHz) {
            return frequencyMHz >= 2400 && frequencyMHz < 2500 ? GHZ_24
                    : frequencyMHz >= 5150 && frequencyMHz < 5925 ? GHZ_5
                    : frequencyMHz >= 5925 && frequencyMHz <= 7125 ? GHZ_6
                    : null;
        }
    }

    /** Frequencies in MHz. */
    public record Range(int low, int high) {

        static Range around(int center) {
            return new Range(center - 10, center + 10);
        }

        int overlap(Range other) {
            return Math.max(0, Math.min(high, other.high) - Math.max(low, other.low));
        }

        boolean contains(double frequency) {
            return frequency >= low && frequency <= high;
        }
    }

    /**
     * @param certain  surely occupied
     * @param possible where the rest of the width can lie; equal to {@code certain} if nothing more is known
     * @param widthMHz as reported by the access point
     */
    public record Extent(Range certain, Range possible, int widthMHz) {

        public boolean exact() {
            return certain.high() - certain.low() == widthMHz;
        }

        /** Share of the signal that falls into the range; the possible places are equally likely and count half. */
        double shareIn(Range range) {
            int sure = certain.overlap(range);
            return (sure + (possible.overlap(range) - sure) / 2.0) / widthMHz;
        }
    }

    /** Frequency axis without the unused part of the 5 GHz band. */
    public record Axis(List<Range> parts) {

        private static final double GAP = 0.03;

        public Axis {
            parts = List.copyOf(parts);
        }

        /** Place on the axis from 0 to 1; NaN if the frequency is not shown. */
        public double position(double frequency) {
            int shown = parts.stream().mapToInt(p -> p.high() - p.low()).sum();
            double scale = (1 - GAP * (parts.size() - 1)) / shown;
            double start = 0;
            for (Range part : parts) {
                if (part.contains(frequency)) {
                    return start + (frequency - part.low()) * scale;
                }
                start += (part.high() - part.low()) * scale + GAP;
            }
            return Double.NaN;
        }
    }

    /** First channel of each block in the 5 GHz band. */
    private static final int[] BLOCKS_40 = {36, 44, 52, 60, 100, 108, 116, 124, 132, 140, 149, 157, 165, 173};
    private static final int[] BLOCKS_80 = {36, 52, 100, 116, 132, 149, 165};
    private static final int[] BLOCKS_160 = {36, 100, 149};
    /** Lower edge of channel 1 in the 6 GHz band and number of its 20 MHz channels. */
    private static final int LOW_6 = 5945;
    private static final int COUNT_6 = 59;
    /** Channels that must first be checked for radar, 52 to 144. */
    private static final Range RADAR = new Range(5250, 5730);

    private ChannelGrid() {
    }

    /** @param widthMHz null if unknown; then only the primary channel is certain */
    public static Extent extent(int frequencyMHz, Integer widthMHz) {
        int width = widthMHz == null ? 20 : Math.max(20, widthMHz);
        Range primary = Range.around(frequencyMHz);
        Band band = Band.of(frequencyMHz);
        if (width == 20 || band == null) {
            return new Extent(primary, primary, width);
        }
        return switch (band) {
            case GHZ_24 -> extent24(frequencyMHz, primary, width);
            case GHZ_5 -> {
                Range block = primary;
                for (int w = 40; w <= width; w *= 2) {
                    block = blocks5(w).stream().filter(b -> b.contains(frequencyMHz)).findFirst().orElse(block);
                }
                yield new Extent(block, block, width);
            }
            case GHZ_6 -> extent6(frequencyMHz, primary, width);
        };
    }

    /** The second channel lies four channels above or below; the scan does not say which, the band edge may. */
    private static Extent extent24(int frequency, Range primary, int width) {
        boolean above = frequency + 20 <= 2472;
        boolean below = frequency - 20 >= 2412;
        if (width != 40 || frequency > 2472) {
            return new Extent(primary, primary, width);
        }
        Range possible = new Range(primary.low() - (below ? 20 : 0), primary.high() + (above ? 20 : 0));
        return new Extent(above && below ? primary : possible, possible, width);
    }

    private static Extent extent6(int frequency, Range primary, int width) {
        List<Range> matches = List.of(primary);
        for (int w = 40; w <= width; w *= 2) {
            List<Range> wider = blocks6(w).stream().filter(b -> b.contains(frequency)).toList();
            matches = wider.isEmpty() ? matches : wider;
        }
        // 320 MHz blocks exist in two overlapping rows
        Range first = matches.getFirst();
        Range last = matches.getLast();
        return new Extent(new Range(Math.max(first.low(), last.low()), Math.min(first.high(), last.high())),
                new Range(Math.min(first.low(), last.low()), Math.max(first.high(), last.high())), width);
    }

    /** Blocks of the given width in the 5 GHz band, ascending. */
    static List<Range> blocks5(int widthMHz) {
        List<Range> blocks = new ArrayList<>();
        if (widthMHz == 20) {
            channels(Band.GHZ_5).forEach(ch -> blocks.add(Range.around(frequency(Band.GHZ_5, ch))));
            return blocks;
        }
        int[] firsts = switch (widthMHz) {
            case 40 -> BLOCKS_40;
            case 80 -> BLOCKS_80;
            case 160 -> BLOCKS_160;
            default -> new int[0];
        };
        for (int first : firsts) {
            int low = frequency(Band.GHZ_5, first) - 10;
            blocks.add(new Range(low, low + widthMHz));
        }
        return blocks;
    }

    /** Blocks of the given width in the 6 GHz band, ascending. */
    static List<Range> blocks6(int widthMHz) {
        int size = widthMHz / 20;
        // the second row of 320 MHz blocks begins in the middle of the first block
        int step = widthMHz == 320 ? size / 2 : size;
        List<Range> blocks = new ArrayList<>();
        for (int start = 0; start + size <= COUNT_6; start += step) {
            int low = LOW_6 + 20 * start;
            blocks.add(new Range(low, low + widthMHz));
        }
        return blocks;
    }

    /** 20 MHz channels of the band, ascending. */
    static List<Integer> channels(Band band) {
        List<Integer> channels = new ArrayList<>();
        switch (band) {
            case GHZ_24 -> addChannels(channels, 1, 13, 1);
            case GHZ_5 -> {
                addChannels(channels, 36, 64, 4);
                addChannels(channels, 100, 144, 4);
                addChannels(channels, 149, 177, 4);
            }
            case GHZ_6 -> addChannels(channels, 1, 1 + 4 * (COUNT_6 - 1), 4);
        }
        return channels;
    }

    private static void addChannels(List<Integer> channels, int first, int last, int step) {
        for (int ch = first; ch <= last; ch += step) {
            channels.add(ch);
        }
    }

    /** Channels to label on the axis; in the 6 GHz band those on which devices search for networks. */
    public static List<Integer> ticks(Band band) {
        return band == Band.GHZ_6 ? channels(band).stream().filter(ch -> ch % 16 == 5).toList() : channels(band);
    }

    /** Center frequency in MHz. */
    public static int frequency(Band band, int channel) {
        return switch (band) {
            case GHZ_24 -> channel == 14 ? 2484 : 2407 + 5 * channel;
            case GHZ_5 -> 5000 + 5 * channel;
            case GHZ_6 -> 5950 + 5 * channel;
        };
    }

    /** First and last 20 MHz channel in the range, e.g. "36–48". */
    static String channelSpan(Band band, Range range) {
        int offset = switch (band) {
            case GHZ_24 -> 2407;
            case GHZ_5 -> 5000;
            case GHZ_6 -> 5950;
        };
        int first = (range.low() + 10 - offset) / 5;
        int last = (range.high() - 10 - offset) / 5;
        return first == last ? Integer.toString(first) : first + "–" + last;
    }

    static boolean needsRadarCheck(Range range) {
        return range.overlap(RADAR) > 0;
    }

    /** Parts of the band with radar check that the axis shows. */
    public static List<Range> radarParts(Band band) {
        return band == Band.GHZ_5 ? List.of(new Range(5250, 5330), new Range(5490, 5730)) : List.of();
    }

    /** Axis for the band; parts that are rarely used only appear if one of the ranges needs them. */
    static Axis axis(Band band, List<Range> used) {
        int highest = used.stream().mapToInt(Range::high).max().orElse(0);
        return new Axis(switch (band) {
            case GHZ_24 -> List.of(new Range(2397, highest > 2487 ? 2499 : 2487));
            case GHZ_5 -> List.of(new Range(5165, 5335),
                    new Range(5485, highest > 5840 ? 5900 : highest > 5735 ? 5840 : 5735));
            case GHZ_6 -> List.of(new Range(5920, highest > 6430 ? 7130 : 6430));
        });
    }

    /**
     * Outline of a channel in a picture, 0 to 1: flat with rounded edges.
     *
     * @param place 0 = lower edge, 1 = upper edge of the channel
     */
    public static double outline(double place, double widthMHz) {
        double fromEdge = Math.min(place, 1 - place) * widthMHz / 8;
        double t = Math.clamp(fromEdge, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
