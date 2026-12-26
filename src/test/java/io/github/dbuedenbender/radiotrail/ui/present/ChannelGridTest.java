package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Axis;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Band;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Extent;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Range;
import java.util.List;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

class ChannelGridTest {

    private static Extent extent(Band band, int channel, Integer width) {
        return ChannelGrid.extent(ChannelGrid.frequency(band, channel), width);
    }

    /** Center channel of the exactly known block. */
    private static int center(Band band, int channel, int width) {
        Extent e = extent(band, channel, width);
        assertTrue(e.exact(), channel + "/" + width);
        assertEquals(e.certain(), e.possible());
        return ((e.certain().low() + e.certain().high()) / 2 - ChannelGrid.frequency(band, 0)) / 5;
    }

    private static List<Integer> centers(int widthMHz, int base, IntFunction<List<Range>> blocks) {
        return blocks.apply(widthMHz).stream().map(r -> ((r.low() + r.high()) / 2 - base) / 5).toList();
    }

    @Test
    void blocksHaveTheCenterChannelsOfTheStandard() {
        assertEquals(List.of(38, 46, 54, 62, 102, 110, 118, 126, 134, 142, 151, 159, 167, 175),
                centers(40, 5000, ChannelGrid::blocks5));
        assertEquals(List.of(42, 58, 106, 122, 138, 155, 171), centers(80, 5000, ChannelGrid::blocks5));
        assertEquals(List.of(50, 114, 163), centers(160, 5000, ChannelGrid::blocks5));
        assertEquals(28, ChannelGrid.blocks5(20).size());
        assertTrue(ChannelGrid.blocks5(320).isEmpty());
        assertEquals(List.of(7, 23, 39, 55, 71, 87, 103, 119, 135, 151, 167, 183, 199, 215),
                centers(80, 5950, ChannelGrid::blocks6));
        assertEquals(List.of(15, 47, 79, 111, 143, 175, 207), centers(160, 5950, ChannelGrid::blocks6));
        assertEquals(List.of(31, 63, 95, 127, 159, 191), centers(320, 5950, ChannelGrid::blocks6));
        assertEquals(29, ChannelGrid.blocks6(40).size());
    }

    @Test
    void wideChannelsFollowFromThePrimaryChannel() {
        assertEquals(36, center(Band.GHZ_5, 36, 20));
        assertEquals(46, center(Band.GHZ_5, 48, 40));
        assertEquals(42, center(Band.GHZ_5, 44, 80));
        assertEquals(50, center(Band.GHZ_5, 64, 160));
        assertEquals(114, center(Band.GHZ_5, 112, 160));
        assertEquals(138, center(Band.GHZ_5, 140, 80));
        assertEquals(155, center(Band.GHZ_5, 161, 80));
        assertEquals(3, center(Band.GHZ_6, 5, 40));
        assertEquals(39, center(Band.GHZ_6, 37, 80));
        assertEquals(47, center(Band.GHZ_6, 61, 160));
        assertEquals(31, center(Band.GHZ_6, 5, 320));
        assertEquals(191, center(Band.GHZ_6, 213, 320));
    }

    @Test
    void unknownPartsStayUnknown() {
        Extent middle = extent(Band.GHZ_24, 6, 40);
        assertFalse(middle.exact());
        assertEquals(new Range(2427, 2447), middle.certain());
        assertEquals(new Range(2407, 2467), middle.possible());
        assertEquals(0.75, middle.shareIn(new Range(2407, 2447)));
        assertEquals(1, middle.shareIn(middle.possible()));
        // at the edge of the band there is only one direction
        assertEquals(new Range(2402, 2442), extent(Band.GHZ_24, 1, 40).certain());
        assertEquals(new Range(2442, 2482), extent(Band.GHZ_24, 13, 40).certain());
        assertTrue(extent(Band.GHZ_24, 13, 40).exact());

        Extent wide = extent(Band.GHZ_6, 37, 320);
        assertFalse(wide.exact());
        assertEquals("33–61", ChannelGrid.channelSpan(Band.GHZ_6, wide.certain()));
        assertEquals("1–93", ChannelGrid.channelSpan(Band.GHZ_6, wide.possible()));
        assertEquals(1, wide.shareIn(wide.possible()));

        // 160 MHz made of two separate parts
        Extent split = extent(Band.GHZ_5, 132, 160);
        assertFalse(split.exact());
        assertEquals("132–144", ChannelGrid.channelSpan(Band.GHZ_5, split.certain()));
        assertEquals(new Range(5170, 5190), extent(Band.GHZ_5, 36, null).certain());
        assertEquals(new Range(5925, 5945), ChannelGrid.extent(5935, 20).certain());
    }

    @Test
    void bandsAndRadarChannels() {
        assertEquals(Band.GHZ_24, Band.of(2484));
        assertEquals(Band.GHZ_5, Band.of(5180));
        assertEquals(Band.GHZ_6, Band.of(5935));
        assertNull(Band.of(60_480));
        assertFalse(ChannelGrid.needsRadarCheck(extent(Band.GHZ_5, 48, 80).certain()));
        assertTrue(ChannelGrid.needsRadarCheck(extent(Band.GHZ_5, 48, 160).certain()));
        assertTrue(ChannelGrid.needsRadarCheck(extent(Band.GHZ_5, 144, 20).certain()));
        assertFalse(ChannelGrid.needsRadarCheck(extent(Band.GHZ_5, 149, 80).certain()));
        assertFalse(ChannelGrid.needsRadarCheck(extent(Band.GHZ_6, 37, 80).certain()));
        assertEquals(2, ChannelGrid.radarParts(Band.GHZ_5).size());
        assertTrue(ChannelGrid.radarParts(Band.GHZ_6).isEmpty());
        assertEquals(List.of(5, 21, 37, 53, 69, 85), ChannelGrid.ticks(Band.GHZ_6).subList(0, 6));
    }

    @Test
    void axisLeavesOutTheGapAndGrowsWhenNeeded() {
        Axis axis = ChannelGrid.axis(Band.GHZ_5, List.of());
        assertEquals(0, axis.position(5165));
        assertEquals(1, axis.position(5735), 1e-9);
        assertTrue(axis.position(5320) < axis.position(5500));
        assertTrue(Double.isNaN(axis.position(5400)));
        assertTrue(Double.isNaN(axis.position(5745)));
        assertFalse(Double.isNaN(ChannelGrid.axis(Band.GHZ_5, List.of(new Range(5735, 5815))).position(5745)));
        assertFalse(Double.isNaN(ChannelGrid.axis(Band.GHZ_5, List.of(new Range(5815, 5895))).position(5885)));
        assertTrue(Double.isNaN(ChannelGrid.axis(Band.GHZ_6, List.of()).position(7000)));
        assertFalse(Double.isNaN(ChannelGrid.axis(Band.GHZ_6, List.of(new Range(6985, 7005))).position(7000)));
        assertFalse(Double.isNaN(ChannelGrid.axis(Band.GHZ_24, List.of(new Range(2474, 2494))).position(2494)));
    }

    @Test
    void outlineIsFlatWithRoundedEdges() {
        assertEquals(0, ChannelGrid.outline(0, 20));
        assertEquals(0, ChannelGrid.outline(1, 20));
        assertEquals(1, ChannelGrid.outline(0.5, 20));
        assertEquals(0.5, ChannelGrid.outline(0.2, 20), 1e-9);
        assertEquals(1, ChannelGrid.outline(0.1, 80));
    }
}
